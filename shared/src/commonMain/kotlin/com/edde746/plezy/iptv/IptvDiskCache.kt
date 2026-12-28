package com.edde746.plezy.iptv

// Plebz: Persistent IPTV disk cache — split into a compact channels file (<1 MB JSON) and a streaming line-by-line
// guide file (TSV), with credential redaction ([IptvCacheSecrets]) so cold starts open Live TV immediately without
// loading a multi-megabyte JSON string into RAM on low-memory Android TV devices.

import com.edde746.plezy.log.Log
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readLine
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

/** Persisted channels + XMLTV logo index for one IPTV source (compact, read first for instant Live TV startup). */
@Serializable
data class IptvCachedChannels(
    val savedAtEpochMillis: Long,
    val channels: List<IptvChannel>,
    val logos: Map<String, String> = emptyMap(),
    val fallbackLogos: Map<String, String> = emptyMap(),
)

/** Persisted EPG programmes for one IPTV source (streamed line-by-line to keep peak memory tiny on TV devices). */
data class IptvCachedGuide(
    val savedAtEpochMillis: Long,
    val from: Long,
    val to: Long,
    val guide: IptvGuide,
)

/** Where [IptvLiveTvSupport] persists its downloaded channels and guide across app restarts. */
interface IptvCacheStore {
    suspend fun readChannels(source: IptvSource): IptvCachedChannels?

    suspend fun writeChannels(source: IptvSource, entry: IptvCachedChannels)

    /** Reads the cached guide, skipping programmes that already ended at or before [minStopEpochSeconds]. */
    suspend fun readGuide(source: IptvSource, minStopEpochSeconds: Long = Long.MIN_VALUE): IptvCachedGuide?

    suspend fun writeGuide(source: IptvSource, entry: IptvCachedGuide)

    /** Drops what is stored for [source] as configured ([iptvCacheKey]); the same source set up differently keeps its own. */
    suspend fun clear(source: IptvSource)
}

/**
 * Plebz: what [source]'s stored copy is kept under: its id and a short mark of the settings its channels and guide depend
 * on. Two profiles with the same source set up differently (other groups) keep a copy each, so changing the profile loads
 * nothing again. The name and the catch-up settings are left out: they change nothing that is stored.
 */
internal fun iptvCacheKey(source: IptvSource): String {
    val parts = listOf(source.kind.name, source.playlistUrl, source.baseUrl, source.username, source.password, source.streamFormat.name) +
        listOf(source.epgUrls.size.toString()) + source.epgUrls + listOf(source.groups?.size?.toString()) + source.groups.orEmpty()
    // FNV-1a, 32 bits: tells configurations apart and gives nothing of the credentials away.
    var hash = 0x811c9dc5u
    for (part in parts) {
        for (byte in (part ?: "\u0000").encodeToByteArray()) hash = (hash xor byte.toUByte().toUInt()) * 16777619u
        hash = (hash xor 0x1Fu) * 16777619u
    }
    return "${source.id}-${hash.toString(16).padStart(8, '0')}"
}

/**
 * File-backed [IptvCacheStore] under `<filesDirectory>/iptv_cache/`:
 * - `<key>.channels.json`: channels + XMLTV logos (small, credentials concealed via [IptvCacheSecrets]).
 * - `<key>.guide.tsv`: streaming line-by-line TSV of programmes (zero whole-file string allocation on read or write).
 *
 * Both are sealed whole ([IptvFileSeal]).
 *
 * Best-effort: unreadable or unwriteable cache files are logged and never throw. Writes are serialized per source and
 * committed via unique `.tmp` files + atomic move.
 */
class FileIptvCache(
    private val directory: String,
    private val seal: IptvFileSeal,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : IptvCacheStore {
    private val lockMapMutex = Mutex()
    private val perSourceLocks = HashMap<String, Mutex>()
    private var writeSerial = 0L

    private var swept = false

    private suspend fun lockFor(sourceId: String): Mutex = lockMapMutex.withLock {
        if (!swept) {
            swept = true
            withContext(dispatcher) { deleteUnsealed() }
        }
        perSourceLocks.getOrPut(sourceId) { Mutex() }
    }

    override suspend fun readChannels(source: IptvSource): IptvCachedChannels? = lockFor(source.id).withLock {
        withContext(dispatcher) {
            val file = channelsFileFor(source)
            if (!SystemFileSystem.exists(file)) return@withContext null
            val started = TimeSource.Monotonic.markNow()
            try {
                val stored = seal.source(file).use { it.readString() }
                if (stored.isBlank()) return@withContext null
                val restored = IptvCacheSecrets.of(source).restore(stored)
                if (restored == null) {
                    Log.i(TAG) { "IPTV cache ${source.name}: stored channels belong to different credentials; ignoring" }
                    return@withContext null
                }
                val entry = CACHE_JSON.decodeFromString(IptvCachedChannels.serializer(), restored)
                Log.i(TAG) {
                    "IPTV cache ${source.name}: read ${entry.channels.size} channels " +
                        "(${stored.length / 1024} KB) in ${started.elapsedNow().inWholeMilliseconds} ms"
                }
                entry
            } catch (e: Exception) {
                Log.w(TAG, e) { "IPTV cache ${source.name}: could not read stored channels" }
                null
            }
        }
    }

    override suspend fun writeChannels(source: IptvSource, entry: IptvCachedChannels) {
        if (entry.channels.isEmpty()) return
        lockFor(source.id).withLock {
            withContext(dispatcher) {
                val started = TimeSource.Monotonic.markNow()
                val target = channelsFileFor(source)
                val temp = Path(cacheDir(), "${safeId(iptvCacheKey(source))}.channels.${++writeSerial}.tmp")
                try {
                    SystemFileSystem.createDirectories(cacheDir())
                    val encoded = CACHE_JSON.encodeToString(IptvCachedChannels.serializer(), entry)
                    val concealed = IptvCacheSecrets.of(source).conceal(encoded)
                    seal.sink(temp).use { it.writeString(concealed) }
                    moveAtomically(temp, target)
                    deleteEarlierFiles(source.id)
                    Log.i(TAG) {
                        "IPTV cache ${source.name}: stored ${entry.channels.size} channels " +
                            "(${concealed.length / 1024} KB) in ${started.elapsedNow().inWholeMilliseconds} ms"
                    }
                } catch (e: Exception) {
                    Log.w(TAG, e) { "IPTV cache ${source.name}: could not write channels" }
                } finally {
                    deleteQuietly(temp)
                }
            }
        }
    }

    override suspend fun readGuide(source: IptvSource, minStopEpochSeconds: Long): IptvCachedGuide? =
        lockFor(source.id).withLock {
            withContext(dispatcher) {
                val file = guideFileFor(source)
                if (!SystemFileSystem.exists(file)) return@withContext null
                val started = TimeSource.Monotonic.markNow()
                val secrets = IptvCacheSecrets.of(source)
                try {
                    seal.source(file).use { reader ->
                        val header = reader.readLine() ?: return@withContext null
                        val meta = header.split('\t')
                        if (meta.size < 4 || meta[0] != GUIDE_FORMAT_V1) return@withContext null
                        val savedAt = meta[1].toLongOrNull() ?: return@withContext null
                        val from = meta[2].toLongOrNull() ?: return@withContext null
                        val to = meta[3].toLongOrNull() ?: return@withContext null

                        val programmes = LinkedHashMap<String, MutableList<IptvProgramme>>()
                        val logos = LinkedHashMap<String, String>()
                        val fallbackLogos = LinkedHashMap<String, String>()
                        var count = 0
                        var skipped = 0

                        while (true) {
                            val rawLine = reader.readLine() ?: break
                            if (rawLine.isEmpty()) continue
                            val line = if (rawLine.contains('\u0001')) {
                                secrets.restore(rawLine) ?: run {
                                    Log.i(TAG) { "IPTV cache ${source.name}: stored guide belongs to different credentials; ignoring" }
                                    return@withContext null
                                }
                            } else {
                                rawLine
                            }
                            when {
                                line.startsWith("P\t") -> {
                                    val cols = splitTabs(line, 10) ?: continue
                                    val stop = cols[3].toLongOrNull() ?: continue
                                    if (stop <= minStopEpochSeconds) {
                                        skipped++
                                        continue
                                    }
                                    val start = cols[2].toLongOrNull() ?: continue
                                    // One copy of the channel's key for all its programmes: a guide holds a hundred
                                    // thousand of them for as long as the app is open.
                                    val read = unescape(cols[1])
                                    val timeline = programmes.getOrPut(read) { ArrayList() }
                                    val channelKey = timeline.firstOrNull()?.channelKey ?: read
                                    val programme = IptvProgramme(
                                        channelKey = channelKey,
                                        start = start,
                                        stop = stop,
                                        title = unescape(cols[4]),
                                        subTitle = unescapeOrNull(cols[5]),
                                        description = unescapeOrNull(cols[6]),
                                        category = unescapeOrNull(cols[7]),
                                        icon = unescapeOrNull(cols[8]),
                                        episode = unescapeOrNull(cols[9]),
                                    )
                                    timeline.add(programme)
                                    count++
                                }
                                line.startsWith("L\t") -> {
                                    val cols = splitTabs(line, 3) ?: continue
                                    logos[unescape(cols[1])] = unescape(cols[2])
                                }
                                line.startsWith("F\t") -> {
                                    val cols = splitTabs(line, 3) ?: continue
                                    fallbackLogos[unescape(cols[1])] = unescape(cols[2])
                                }
                            }
                        }

                        Log.i(TAG) {
                            "IPTV cache ${source.name}: streamed $count programmes ($skipped past skipped) " +
                                "in ${started.elapsedNow().inWholeMilliseconds} ms"
                        }
                        IptvCachedGuide(
                            savedAtEpochMillis = savedAt,
                            from = from,
                            to = to,
                            guide = IptvGuide(programmes = programmes, logos = logos, fallbackLogos = fallbackLogos),
                        )
                    }
                } catch (e: Exception) {
                    Log.w(TAG, e) { "IPTV cache ${source.name}: could not read stored guide" }
                    null
                }
            }
        }

    override suspend fun writeGuide(source: IptvSource, entry: IptvCachedGuide) {
        // An empty guide is stored too: that a source has none is known after a restart, and not asked for at every start.
        lockFor(source.id).withLock {
            withContext(dispatcher) {
                val started = TimeSource.Monotonic.markNow()
                val target = guideFileFor(source)
                val temp = Path(cacheDir(), "${safeId(iptvCacheKey(source))}.guide.${++writeSerial}.tmp")
                val secrets = IptvCacheSecrets.of(source)
                var count = 0
                try {
                    SystemFileSystem.createDirectories(cacheDir())
                    seal.sink(temp).use { writer ->
                        writer.writeString("$GUIDE_FORMAT_V1\t${entry.savedAtEpochMillis}\t${entry.from}\t${entry.to}\n")
                        for ((key, url) in entry.guide.logos) {
                            val line = "L\t${escape(key)}\t${escape(url)}\n"
                            writer.writeString(if (secrets.hasSecrets) secrets.conceal(line) else line)
                        }
                        for ((key, url) in entry.guide.fallbackLogos) {
                            val line = "F\t${escape(key)}\t${escape(url)}\n"
                            writer.writeString(if (secrets.hasSecrets) secrets.conceal(line) else line)
                        }
                        val sb = StringBuilder(256)
                        for (list in entry.guide.programmes.values) {
                            for (p in list) {
                                sb.setLength(0)
                                sb.append("P\t")
                                appendEscaped(sb, p.channelKey); sb.append('\t')
                                sb.append(p.start); sb.append('\t')
                                sb.append(p.stop); sb.append('\t')
                                appendEscaped(sb, p.title); sb.append('\t')
                                appendEscaped(sb, p.subTitle); sb.append('\t')
                                appendEscaped(sb, p.description); sb.append('\t')
                                appendEscaped(sb, p.category); sb.append('\t')
                                appendEscaped(sb, p.icon); sb.append('\t')
                                appendEscaped(sb, p.episode); sb.append('\n')
                                val line = sb.toString()
                                writer.writeString(if (secrets.hasSecrets) secrets.conceal(line) else line)
                                count++
                            }
                        }
                    }
                    moveAtomically(temp, target)
                    deleteEarlierFiles(source.id)
                    Log.i(TAG) {
                        "IPTV cache ${source.name}: stored $count programmes in ${started.elapsedNow().inWholeMilliseconds} ms"
                    }
                } catch (e: Exception) {
                    Log.w(TAG, e) { "IPTV cache ${source.name}: could not write guide" }
                } finally {
                    deleteQuietly(temp)
                }
            }
        }
    }

    override suspend fun clear(source: IptvSource) {
        lockFor(source.id).withLock {
            withContext(dispatcher) {
                deleteQuietly(channelsFileFor(source))
                deleteQuietly(guideFileFor(source))
                deleteEarlierFiles(source.id)
            }
        }
    }

    /** The files of up to 2.1.1 were not sealed: gone before the first look at the cache, and loaded once more. */
    private fun deleteUnsealed() {
        try {
            if (!SystemFileSystem.exists(cacheDir())) return
            for (file in SystemFileSystem.list(cacheDir())) if (!seal.isSealed(file)) deleteQuietly(file)
        } catch (e: Exception) {
            Log.w(TAG, e) { "IPTV cache: could not look for files that are not sealed" }
        }
    }

    /** The files of up to 2.1.1, one set per source id whatever its settings, and of earlier dev builds. */
    private fun deleteEarlierFiles(sourceId: String) {
        for (suffix in listOf("channels.json", "guide.tsv", "json")) deleteQuietly(Path(cacheDir(), "${safeId(sourceId)}.$suffix"))
    }

    private fun moveAtomically(temp: Path, target: Path) {
        try {
            SystemFileSystem.atomicMove(temp, target)
        } catch (_: Exception) {
            SystemFileSystem.delete(target, mustExist = false)
            SystemFileSystem.atomicMove(temp, target)
        }
    }

    private fun deleteQuietly(path: Path) {
        try {
            if (SystemFileSystem.exists(path)) SystemFileSystem.delete(path, mustExist = false)
        } catch (e: Exception) {
            Log.d(TAG, e) { "IPTV cache: could not delete $path" }
        }
    }

    private fun cacheDir(): Path = Path(directory, CACHE_DIR_NAME)

    internal fun channelsFileFor(source: IptvSource): Path = Path(cacheDir(), "${safeId(iptvCacheKey(source))}.channels.json")

    internal fun guideFileFor(source: IptvSource): Path = Path(cacheDir(), "${safeId(iptvCacheKey(source))}.guide.tsv")

    companion object {
        private const val TAG = "iptv.cache"
        private const val GUIDE_FORMAT_V1 = "v1"
        internal const val CACHE_DIR_NAME = "iptv_cache"

        private val CACHE_JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

        internal fun safeId(sourceId: String): String =
            sourceId.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "default" }

        private fun escape(value: String): String {
            val sb = StringBuilder(value.length)
            appendEscaped(sb, value)
            return sb.toString()
        }

        private fun appendEscaped(sb: StringBuilder, value: String?) {
            if (value == null) return
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '\t' -> sb.append("\\t")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    else -> sb.append(ch)
                }
            }
        }

        private fun unescape(value: String): String {
            if (!value.contains('\\')) return value
            val sb = StringBuilder(value.length)
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                if (ch == '\\' && i + 1 < value.length) {
                    when (value[i + 1]) {
                        '\\' -> sb.append('\\')
                        't' -> sb.append('\t')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        else -> sb.append(value[i + 1])
                    }
                    i += 2
                } else {
                    sb.append(ch)
                    i++
                }
            }
            return sb.toString()
        }

        private fun unescapeOrNull(value: String): String? =
            if (value.isEmpty()) null else unescape(value)

        private fun splitTabs(line: String, expected: Int): Array<String>? {
            val out = Array(expected) { "" }
            var col = 0
            var start = 0
            for (i in line.indices) {
                if (line[i] == '\t') {
                    if (col >= expected - 1) break
                    out[col++] = line.substring(start, i)
                    start = i + 1
                }
            }
            if (col != expected - 1) return null
            out[col] = line.substring(start)
            return out
        }
    }
}

/**
 * The credentials an IPTV source's stored copy must never hold in plaintext on disk (Plebz).
 *
 * Xtream stream URLs (`/live/<user>/<pass>/1.ts`) and M3U query strings embed logins; [conceal] replaces every
 * credential (plain and URL-encoded forms) with a control-character slot placeholder before writing, and [restore]
 * fills them back from [IptvSource] on read — returning null if a placeholder references a slot this source no longer
 * fills (e.g. credentials were changed).
 */
class IptvCacheSecrets private constructor(private val values: Map<String, String>) {
    val hasSecrets: Boolean get() = values.isNotEmpty()

    private val replacements: List<Pair<String, String>> by lazy {
        val seen = HashSet<String>()
        val out = ArrayList<Pair<String, String>>()
        for ((slot, name) in SLOT_NAMES.withIndex()) {
            val value = values[name] ?: continue
            val forms = listOf(value, value.encodeURLPathPart(), value.encodeURLParameter())
            for ((form, text) in forms.withIndex()) {
                val escaped = Json.encodeToString(String.serializer(), text)
                val inner = escaped.substring(1, escaped.length - 1)
                if (inner.length >= MIN_LENGTH && seen.add(inner)) {
                    out += inner to placeholder(slot * 3 + form)
                }
            }
        }
        out.sortByDescending { it.first.length }
        out
    }

    private val byPlaceholder: Map<String, String> by lazy {
        replacements.associate { (text, placeholder) -> placeholder to text }
    }

    /** [text] with every secret replaced by its slot placeholder. */
    fun conceal(text: String): String {
        if (!hasSecrets) return text
        var out = text
        for ((secret, placeholder) in replacements) {
            if (out.contains(secret)) out = out.replace(secret, placeholder)
        }
        return out
    }

    /** Whether [text] still holds any of this source's secrets as-is. */
    fun occurIn(text: String): Boolean = replacements.any { (secret, _) -> text.contains(secret) }

    /** [stored] with its placeholders filled; null when any placeholder names a slot this source does not fill. */
    fun restore(stored: String): String? {
        val first = stored.indexOf('\u0001')
        if (first < 0) return stored
        // Single-pass scanner instead of Regex.replace: avoids allocating thousands of MatchResult objects over
        // multi-thousand-channel caches on Android TV (cuts 685 KB restore from ~2 s down to a few milliseconds).
        val out = StringBuilder(stored.length)
        var i = 0
        val len = stored.length
        while (i < len) {
            val start = if (i == 0) first else stored.indexOf('\u0001', i)
            if (start < 0) {
                out.append(stored, i, len)
                break
            }
            out.append(stored, i, start)
            val end = stored.indexOf('\u0001', start + 1)
            if (end < 0) {
                out.append(stored, start, len)
                break
            }
            var validSlot = end > start + 1
            if (validSlot) {
                for (k in start + 1 until end) {
                    val ch = stored[k]
                    if (ch != '\u0002' && ch != '\u0003') {
                        validSlot = false
                        break
                    }
                }
            }
            if (validSlot) {
                val replacement = byPlaceholder[stored.substring(start, end + 1)] ?: return null
                out.append(replacement)
                i = end + 1
            } else {
                out.append('\u0001')
                i = start + 1
            }
        }
        return out.toString()
    }

    companion object {
        val NONE: IptvCacheSecrets = IptvCacheSecrets(emptyMap())

        private const val MIN_LENGTH = 3
        private val QUERY_NAMES = listOf("username", "password", "user", "pass", "token")
        private val SLOT_NAMES = listOf(
            "username",
            "password",
            "query.username",
            "query.password",
            "query.user",
            "query.pass",
            "query.token",
        )

        fun of(source: IptvSource): IptvCacheSecrets {
            val values = LinkedHashMap<String, String>()
            source.username?.let { values["username"] = it }
            source.password?.let { values["password"] = it }
            val urls = buildList {
                source.playlistUrl?.let(::add)
                source.baseUrl?.let(::add)
                addAll(source.epgUrls)
            }
            for (address in urls) {
                val params = try {
                    Url(address).parameters
                } catch (_: Exception) {
                    continue
                }
                for (name in QUERY_NAMES) {
                    val v = params[name]
                    if (v != null && !values.containsKey("query.$name")) {
                        values["query.$name"] = v
                    }
                }
            }
            values.entries.removeAll { it.value.length < MIN_LENGTH }
            return IptvCacheSecrets(values)
        }

        private fun placeholder(index: Int): String =
            "\u0001${index.toString(2).replace('0', '\u0002').replace('1', '\u0003')}\u0001"
    }
}
