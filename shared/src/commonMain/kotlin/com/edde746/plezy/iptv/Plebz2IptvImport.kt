package com.edde746.plezy.iptv

import com.edde746.plezy.crypto.cryptoProvider
import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.io.encoding.Base64

/** Plebz: what reading a Plebz 2.x backup for its IPTV sources came to ([Plebz2IptvImport.read]). */
sealed interface Plebz2IptvRead {
    /** The file is no password-protected Plebz 2.x backup (a Neu settings file, something else). */
    data object NotABackup : Plebz2IptvRead

    /** The password doesn't open it (or the file was changed: AES-GCM can't tell the two apart). */
    data object WrongPassword : Plebz2IptvRead

    /** The backup's IPTV sources, every profile's, each once. */
    data class Sources(val sources: List<IptvSource>) : Plebz2IptvRead
}

/**
 * Plebz: takes the IPTV sources over from a Plebz 2.x full backup (its `plebz-backup-YYYYMMDD.json`): the envelope
 * names AES-256-GCM over the payload, the key stretched from the password with PBKDF2-HMAC-SHA256 at the file's own
 * round count (2.x's `BackupCrypto`); inside, the sources are the `iptv_sources` preference of the active profile
 * (`prefs`) and of every profile (`profileSettings`), a JSON list in 2.x's own shape with its secrets in the clear.
 */
object Plebz2IptvImport {
    /** Whether [bytes] look like a Plebz 2.x backup (its readable envelope), before any password. */
    fun isBackup(bytes: ByteArray): Boolean = envelope(bytes) != null

    /** The backup's IPTV sources under [password]; the key stretching runs off the caller's thread. */
    suspend fun read(bytes: ByteArray, password: String): Plebz2IptvRead {
        val envelope = envelope(bytes) ?: return Plebz2IptvRead.NotABackup
        val payload = withContext(Dispatchers.IO) { decrypt(envelope, password) } ?: return Plebz2IptvRead.WrongPassword
        val json = runCatching { JSON.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return Plebz2IptvRead.NotABackup
        return Plebz2IptvRead.Sources(sourcesOf(json))
    }

    /** The sources in a decrypted payload: the active profile's first, then the other profiles', each id once. */
    internal fun sourcesOf(payload: JsonObject): List<IptvSource> {
        val sections = buildList {
            (payload["prefs"] as? JsonObject)?.let(::add)
            (payload["profileSettings"] as? JsonObject)?.values?.forEach { (it as? JsonObject)?.let(::add) }
        }
        val seen = HashSet<String>()
        return sections.flatMap { section -> listOf(section[SOURCES_KEY]).mapNotNull { it }.flatMap(::sourceList) }
            .filter { seen.add(it.id) }
    }

    /** The sources in 2.x's `iptv_sources` preference [stored], its JSON text. */
    internal fun sourcesOf(stored: String): List<IptvSource> = sourceList(JsonPrimitive(stored))

    /** A preference entry (`{"type": "string", "value": "[…]"}`, or the list itself) as sources. */
    private fun sourceList(entry: JsonElement): List<IptvSource> {
        val raw = ((entry as? JsonObject)?.get("value") ?: entry)
        val list = when (raw) {
            is JsonArray -> raw
            is JsonPrimitive -> raw.contentOrNull?.let { runCatching { JSON.parseToJsonElement(it) as? JsonArray }.getOrNull() }
            else -> null
        } ?: return emptyList()
        return list.mapNotNull { (it as? JsonObject)?.let(::source) }
    }

    /** One source in 2.x's shape ([IptvSource] has the same fields; the stream format's names differ). */
    internal fun source(json: JsonObject): IptvSource? {
        fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        fun texts(key: String) = (json[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        val id = text("id") ?: return null
        val name = (json["name"] as? JsonPrimitive)?.contentOrNull ?: return null
        val kind = when (text("kind")) {
            "m3u" -> IptvSourceKind.M3U
            "xtream" -> IptvSourceKind.XTREAM
            else -> return null
        }
        return IptvSource(
            id = id,
            name = name,
            kind = kind,
            playlistUrl = text("playlistUrl"),
            baseUrl = text("baseUrl"),
            username = text("username"),
            password = (json["password"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() },
            // `epgUrl` is the single-guide shape 2.x stored first.
            epgUrls = texts("epgUrls") ?: listOfNotNull(text("epgUrl")),
            streamFormat = if (text("streamFormat") == "hls") IptvStreamFormat.HLS else IptvStreamFormat.MPEG_TS,
            groups = texts("groups"),
            catchupMode = IptvCatchupMode.entries.firstOrNull { it.name.equals(text("catchupMode"), ignoreCase = true) } ?: IptvCatchupMode.AUTOMATIC,
            catchupDays = (json["catchupDays"] as? JsonPrimitive)?.intOrNull,
        )
    }

    /**
     * [incoming] without the sources [existing] has already: the same id, or the same account (the playlist's address,
     * or the panel's address and user name).
     */
    fun newSources(existing: List<IptvSource>, incoming: List<IptvSource>): List<IptvSource> {
        fun account(source: IptvSource) = when (source.kind) {
            IptvSourceKind.M3U -> "m3u|${source.playlistUrl.orEmpty().trimEnd('/')}"
            IptvSourceKind.XTREAM -> "xtream|${source.baseUrl.orEmpty().trimEnd('/')}|${source.username.orEmpty()}"
        }
        val ids = existing.mapTo(HashSet()) { it.id }
        val accounts = existing.mapTo(HashSet(), ::account)
        return incoming.filter { ids.add(it.id) && accounts.add(account(it)) }
    }

    private class Envelope(val rounds: Int, val salt: ByteArray, val nonce: ByteArray, val mac: ByteArray, val payload: ByteArray)

    private fun envelope(bytes: ByteArray): Envelope? = try {
        val json = JSON.parseToJsonElement(bytes.decodeToString()) as? JsonObject
        val header = json?.get("encryption") as? JsonObject
        fun field(key: String) = (header?.get(key) as? JsonPrimitive)?.contentOrNull
        val rounds = (header?.get("iterations") as? JsonPrimitive)?.intOrNull
        val payload = (json?.get("payload") as? JsonPrimitive)?.contentOrNull
        if (header == null || payload == null || rounds == null || field("algorithm") != ALGORITHM || field("kdf") != KDF) {
            null
        } else if (rounds !in MIN_ROUNDS..MAX_ROUNDS) {
            null
        } else {
            Envelope(
                rounds,
                Base64.decode(field("salt") ?: return null),
                Base64.decode(field("nonce") ?: return null),
                Base64.decode(field("mac") ?: return null),
                Base64.decode(payload),
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // The nonce is the file's own (2.x drew it at random when it wrote the backup), so it has to be passed in.
    @OptIn(DelicateCryptographyApi::class)
    private suspend fun decrypt(envelope: Envelope, password: String): String? {
        val key = cryptoProvider.get(PBKDF2)
            .secretDerivation(SHA256, envelope.rounds, 256.bits, envelope.salt)
            .deriveSecretToByteArray(password.encodeToByteArray())
        val cipher = cryptoProvider.get(AES.GCM).keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, key).cipher()
        return try {
            cipher.decryptWithIv(envelope.nonce, envelope.payload + envelope.mac).decodeToString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private val JSON = Json { ignoreUnknownKeys = true }
    private const val SOURCES_KEY = "iptv_sources"
    private const val ALGORITHM = "aes-256-gcm"
    private const val KDF = "pbkdf2-hmac-sha256"

    // 2.x's bounds on a file's own round count: a crafted file can neither hold the import for hours nor pass a trivial
    // count off as protection.
    private const val MIN_ROUNDS = 10_000
    private const val MAX_ROUNDS = 5_000_000
}
