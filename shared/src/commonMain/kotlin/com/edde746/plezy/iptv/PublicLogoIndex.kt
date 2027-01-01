package com.edde746.plezy.iptv

import com.edde746.plezy.image.PlebzTextFile
import com.edde746.plezy.log.Log
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Plebz: Public TV-logo fallback index ported from Plebz 2.x's `PublicLogoIndex` (`github.com/tv-logo/tv-logos`).
 * Opt-in only (`AppSettings.iptvPublicLogoFallback`): loads the collection's file tree at most once per 7 days and
 * resolves exact station names (Germany > Austria > Switzerland > International) when a channel's playlist and XMLTV
 * logos are missing.
 */
class PublicLogoIndex(
    private val http: HttpClient? = null,
    private val clock: Clock = Clock.System,
    private val stored: PlebzTextFile? = null,
    private val scope: CoroutineScope? = null,
) {
    private data class LogoEntry(
        val path: String,
        val country: Int,
        val hd: Boolean,
        val alt: Boolean,
        val old: Boolean,
    )

    private val lock = Mutex()
    private var byName: Map<String, List<LogoEntry>> = emptyMap()
    private var fetchedAt: Instant? = null
    private var restored = false
    private var refreshing: Job? = null

    /** The file list as it stands: another object each time it was read again. */
    val contents: Any get() = byName

    /** Populates the index directly from a path list (for unit tests without network). */
    fun loadPaths(paths: List<String>) {
        byName = indexPaths(paths)
        fetchedAt = clock.now()
    }

    /**
     * Ensures the index is populated, read from GitHub at most once per [MAX_AGE], the app's restarts included ([stored]): it
     * is 2.7 MB that every start fetched again, the channels waiting for it. A list past its age is used while [scope] reads
     * the new one. Best-effort: swallows network failures.
     */
    suspend fun ensureLoaded() {
        lock.withLock {
            if (!restored) {
                restored = true
                if (byName.isEmpty()) restore()
            }
            val at = fetchedAt
            if (byName.isNotEmpty() && at != null) {
                if (clock.now() - at < MAX_AGE) return
                if (scope != null) {
                    if (refreshing?.isActive != true) refreshing = scope.launch { fetch() }
                    return
                }
            }
            fetch()
        }
    }

    private suspend fun fetch() {
        val client = http ?: return
        val paths = fetchTreePaths(client)?.filter { path -> COUNTRIES.any { path.startsWith("countries/$it/") } }
        if (paths.isNullOrEmpty()) return
        val now = clock.now()
        byName = indexPaths(paths)
        fetchedAt = now
        stored?.write("${now.epochSeconds}\n${paths.joinToString("\n")}")
    }

    private suspend fun restore() {
        val lines = stored?.read()?.lines() ?: return
        val at = lines.first().toLongOrNull() ?: return
        byName = withContext(Dispatchers.Default) { indexPaths(lines.drop(1)) }
        fetchedAt = Instant.fromEpochSeconds(at)
    }

    /** Returns the raw GitHub logo URL for [name], or null when no exact station match exists. */
    fun logoFor(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val (key, wantHd) = channelKey(name)
        val candidates = byName[aliased(key)] ?: return null
        if (candidates.isEmpty()) return null
        val best = candidates.minWith(
            compareBy<LogoEntry>(
                { it.country },
                { if (it.old) 1 else 0 },
                { if (it.hd == wantHd) 0 else 1 },
                { if (it.alt) 1 else 0 },
            ),
        )
        return "$RAW_BASE${best.path}"
    }

    private suspend fun fetchTreePaths(client: HttpClient): List<String>? = withContext(Dispatchers.Default) {
        try {
            val response = client.get(TREE_URL) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
            }
            if (!response.status.isSuccess()) {
                Log.w(TAG) { "tv-logos tree returned HTTP ${response.status.value}" }
                return@withContext null
            }
            val body = response.bodyAsText()
            val root = Json.parseToJsonElement(body) as? JsonObject ?: return@withContext null
            val tree = root["tree"] as? JsonArray ?: return@withContext null
            buildList {
                for (entry in tree) {
                    val obj = entry as? JsonObject ?: continue
                    val path = (obj["path"] as? JsonPrimitive)?.contentOrNull ?: continue
                    if (path.startsWith("countries/") && path.endsWith(".png")) add(path)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "Could not read tv-logos index" }
            null
        }
    }

    companion object {
        private const val TAG = "PublicLogoIndex"
        private const val TREE_URL = "https://api.github.com/repos/tv-logo/tv-logos/git/trees/main?recursive=1"
        const val RAW_BASE = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/"
        private val MAX_AGE = 7.days
        private val COUNTRIES = listOf("germany", "austria", "switzerland", "international")
        private val ALIASES = mapOf("natgeo" to "nationalgeographic", "discovery" to "discoverychannel")
        private val COUNTRY_PREFIX = Regex("^\\s*[A-Za-z]{2,3}\\s*[:|•·-]\\s*")
        private val QUALITY_WORD = Regex("^(?:fullhd|hevc|h26[45]|fhd|uhd|shd|hd|sd|4k|raw)+$")
        private val NON_ALNUM = Regex("[^a-z0-9]+")
        private val FOLDED = mapOf('ä' to "a", 'ö' to "o", 'ü' to "u", 'ß' to "ss", 'é' to "e", 'è' to "e", 'à' to "a")

        private fun aliased(key: String): String {
            ALIASES[key]?.let { return it }
            if (key.startsWith("skybundesliga")) return "skysport${key.removePrefix("sky")}"
            return key
        }

        /** Normalizes a provider channel name into `(key, wantsHd)` matching the tv-logos repository naming. */
        internal fun channelKey(name: String): Pair<String, Boolean> {
            val stripped = name.replaceFirst(COUNTRY_PREFIX, "").lowercase()
            val folded = buildString(stripped.length) {
                for (ch in stripped) {
                    val mapped = FOLDED[ch]
                    if (mapped != null) append(mapped) else append(ch)
                }
            }
            val words = folded.split(NON_ALNUM).filter { it.isNotEmpty() }.toMutableList()
            var hd = false
            while (words.size > 1 && QUALITY_WORD.matches(words.last())) {
                val dropped = words.removeAt(words.lastIndex)
                if ("hd" in dropped || dropped == "4k") hd = true
            }
            return words.joinToString("") to hd
        }

        private fun indexPaths(paths: List<String>): Map<String, List<LogoEntry>> {
            val result = HashMap<String, MutableList<LogoEntry>>()
            for (path in paths) {
                val parts = path.split('/')
                if (parts.size < 3 || parts.first() != "countries" || !path.endsWith(".png")) continue
                val country = COUNTRIES.indexOf(parts[1])
                if (country < 0) continue
                val tokens = parts.last().removeSuffix(".png").split('-').toMutableList()
                if (tokens.size > 1) tokens.removeAt(tokens.lastIndex) // trailing country code e.g. "-de"
                var hd = false
                var alt = false
                while (tokens.size > 1 && (tokens.last() == "hd" || tokens.last() == "alt")) {
                    if (tokens.removeAt(tokens.lastIndex) == "hd") hd = true else alt = true
                }
                val key = tokens.joinToString("")
                if (key.isEmpty()) continue
                result.getOrPut(key) { ArrayList() }.add(
                    LogoEntry(path = path, country = country, hd = hd, alt = alt, old = "old" in parts),
                )
            }
            return result
        }
    }
}
