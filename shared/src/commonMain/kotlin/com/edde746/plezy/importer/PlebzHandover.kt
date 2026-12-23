package com.edde746.plezy.importer

import com.edde746.plezy.crypto.cryptoProvider
import com.edde746.plezy.importer.EarlierReleasePrefValue.BoolValue
import com.edde746.plezy.importer.EarlierReleasePrefValue.DoubleValue
import com.edde746.plezy.importer.EarlierReleasePrefValue.LongValue
import com.edde746.plezy.importer.EarlierReleasePrefValue.StringListValue
import com.edde746.plezy.importer.EarlierReleasePrefValue.StringValue
import com.edde746.plezy.log.Log
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// Plebz: the move from Plebz 2.x (Flutter). Two ways in, tried in this order:
//
// 1. The copy of its setup 2.x writes at every start since 1.48.0 (`files/plebz_handover.json`): [readPlebzRelease].
// 2. Its own stores, when that copy is missing: Plezy's import reads them once the vault's key is open
//    ([openPlebzVault]) and the database's own numbering is known ([readEarlierReleaseDatabase]).
//
// Either way ends in the shape Plezy's import takes, every credential in the clear; [translatedFromPlebz] and
// [plebzExtras] then bring over what only Plebz has.

/** Plebz: what opening a key with 2.x's Android Keystore key came to ([PlebzKeystore]). */
sealed interface PlebzUnwrapped {
    class Key(val bytes: ByteArray) : PlebzUnwrapped

    /** The Keystore key is gone, or the wrapped bytes aren't its own: what was sealed can't be opened any more. */
    data object Lost : PlebzUnwrapped

    /** The Keystore failed for now (some boxes refuse it shortly after they start). */
    class Later(val cause: Throwable?) : PlebzUnwrapped
}

/** Plebz: opens the keys Plebz 2.x wrapped with its Android Keystore key (`plebz_vault_wrap_v1`). */
fun interface PlebzKeystore {
    suspend fun unwrap(wrapped: ByteArray): PlebzUnwrapped
}

/** Plebz: the Keystore doesn't answer yet. Nothing is imported, so that no sign-in is lost; the next start tries again. */
class PlebzKeystoreBusyException(cause: Throwable?) : IllegalStateException("The Android Keystore doesn't answer yet", cause)

/**
 * Plebz: opens wrapped keys with [keystore] (null: this device has none), asking again after each of [pauses] while it
 * fails. A Keystore that still fails throws [PlebzKeystoreBusyException], or with [giveUp] counts as lost.
 */
internal class PlebzKeyOpener(
    private val keystore: PlebzKeystore?,
    private val giveUp: Boolean = false,
    private val pauses: List<Duration> = KEYSTORE_PAUSES,
) {
    /** The key in [wrapped], or null when it's lost. */
    suspend fun open(wrapped: ByteArray): ByteArray? {
        val keystore = keystore ?: return null
        for (pause in pauses + null) {
            when (val unwrapped = keystore.unwrap(wrapped)) {
                is PlebzUnwrapped.Key -> return unwrapped.bytes
                PlebzUnwrapped.Lost -> return null
                is PlebzUnwrapped.Later -> when {
                    pause != null -> delay(pause)
                    giveUp -> return null
                    else -> throw PlebzKeystoreBusyException(unwrapped.cause)
                }
            }
        }
        return null
    }

    companion object {
        val KEYSTORE_PAUSES: List<Duration> = listOf(300.milliseconds, 1.seconds, 2.seconds, 3.seconds)
    }
}

/** Plebz: 2.x's setup as its copy holds it; without [hasCredentials] every sign-in in it is blank. */
internal class PlebzHandover(
    val prefs: Map<String, EarlierReleasePrefValue>,
    val connections: List<EarlierReleaseConnectionRow>,
    val profiles: List<EarlierReleaseProfileRow>,
    val profileConnections: List<EarlierReleaseProfileConnectionRow>,
    val hasCredentials: Boolean,
)

/**
 * Plebz: the setup in the copy at [locations]' [EarlierReleaseLocations.plebzHandover], with the downloads from 2.x's
 * database; null when there is no copy, or none that reads. A copy whose credentials can't be opened (its device had no
 * Keystore, or lost the key) stands back for 2.x's own stores when those still give them up.
 */
internal suspend fun readPlebzRelease(locations: EarlierReleaseLocations, keys: PlebzKeyOpener): EarlierRelease? {
    val bytes = locations.plebzHandover?.let(::readFileOrNull) ?: return null
    val handover = readPlebzHandover(bytes, keys) ?: return null
    if (!handover.hasCredentials) {
        val own = readable("the earlier release's own stores") { readOwnStores(locations, keys) }
        if (own?.prefs?.string(EarlierReleasePrefs.VAULT_KEY) != null) return own
    }
    // Only the downloads and what goes with them: a database that doesn't read costs their list, not the setup.
    val database = locations.existingDatabase()?.let { path -> readable("the earlier release's downloads") { readEarlierReleaseDatabase(path) } }
    Log.i(TAG) { "Plebz's setup is read from its copy (credentials: ${handover.hasCredentials}, downloads: ${database != null})" }
    return EarlierRelease(
        prefs = EarlierReleasePrefs(handover.prefs),
        database = (database ?: EMPTY_EARLIER_RELEASE_SNAPSHOT).copy(
            connections = handover.connections,
            profiles = handover.profiles,
            profileConnections = handover.profileConnections,
        ),
        outcome = EarlierReleaseOutcome.IMPORTED,
    )
}

private suspend fun <T : Any> readable(what: String, read: suspend () -> T?): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: PlebzKeystoreBusyException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG, e) { "$what don't read" }
    null
}

/** Plebz: the copy in [bytes]: its readable half with the entries of the sealed one in place of the blank ones. */
internal suspend fun readPlebzHandover(bytes: ByteArray, keys: PlebzKeyOpener): PlebzHandover? {
    val envelope = jsonObject(bytes.decodeToString())
    val data = envelope?.get("data") as? JsonObject
    if (data == null || envelope.text("format") != FORMAT || (envelope["version"] as? JsonPrimitive)?.intOrNull != VERSION) {
        Log.w(TAG) { "Plebz's copy of its setup doesn't read" }
        return null
    }
    val secret = (envelope["sealed"] as? JsonObject)?.let { openSealed(it, keys) }
    fun <T, K> rows(name: String, map: (SqlRow) -> T, key: (T) -> K): List<T> {
        val merged = LinkedHashMap<K, T>()
        for (half in listOfNotNull(data, secret)) {
            for (row in (half[name] as? JsonArray).orEmpty()) {
                val mapped = try {
                    map(SqlRow((row as JsonObject).mapValues { sqlValue(it.value) }))
                } catch (e: Exception) {
                    // A missing column or another type: that row alone is left out. Its message could quote a value.
                    Log.w(TAG) { "a row of $name in Plebz's copy doesn't read (${e::class.simpleName})" }
                    continue
                }
                merged[key(mapped)] = mapped
            }
        }
        return merged.values.toList()
    }
    val prefs = LinkedHashMap<String, EarlierReleasePrefValue>()
    for (half in listOfNotNull(data, secret)) {
        for ((key, entry) in (half["prefs"] as? JsonObject).orEmpty()) prefValue(entry)?.let { prefs[key] = it }
    }
    return PlebzHandover(
        prefs = prefs,
        connections = rows("connections", ::connectionRow) { it.id },
        profiles = rows("profiles", ::profileRow) { it.id },
        profileConnections = rows("profileConnections", ::profileConnectionRow) { it.profileId to it.connectionId },
        hasCredentials = secret != null,
    )
}

/** The sealed half in the clear, or null when its key is lost or it doesn't open. */
@OptIn(DelicateCryptographyApi::class)
private suspend fun openSealed(sealed: JsonObject, keys: PlebzKeyOpener): JsonObject? {
    fun field(name: String): ByteArray? = sealed.text(name)?.let(::base64OrNull)
    val key = keys.open(field("key") ?: return null) ?: return null
    val nonce = field("nonce") ?: return null
    val data = field("data") ?: return null
    val mac = field("mac") ?: return null
    return try {
        val aes = cryptoProvider.get(AES.GCM).keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, key)
        jsonObject(aes.cipher().decryptWithIv(nonce, data + mac).decodeToString())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG) { "the sealed half of Plebz's copy doesn't open (${e::class.simpleName})" }
        null
    }
}

/** A preference in the copy: `{"type": "bool" | "int" | "double" | "string" | "stringList", "value": …}`. */
private fun prefValue(entry: JsonElement): EarlierReleasePrefValue? {
    val value = (entry as? JsonObject)?.get("value")
    val single = value as? JsonPrimitive
    return when (entry.let { it as? JsonObject }?.text("type")) {
        "bool" -> single?.booleanOrNull?.let(::BoolValue)
        "int" -> single?.longOrNull?.let(::LongValue)
        "double" -> single?.doubleOrNull?.let(::DoubleValue)
        "string" -> single?.takeIf { it.isString }?.let { StringValue(it.content) }
        "stringList" -> (value as? JsonArray)?.let { list -> StringListValue(list.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }) }
        else -> null
    }
}

/** A value as SQLite would return it. */
private fun sqlValue(value: JsonElement): Any? = when {
    value is JsonNull -> null
    value !is JsonPrimitive -> value.toString()
    value.isString -> value.content
    else -> value.booleanOrNull?.let { if (it) 1L else 0L } ?: value.longOrNull ?: value.doubleOrNull
}

/**
 * Plebz: these preferences with the credential vault open: 2.x keeps the vault's key wrapped by the Keystore (`ks1:`),
 * and seals more than Plezy did (IPTV sources, tracker and Seerr sessions, the TMDB key), so every sealed string is
 * opened here, those inside JSON too. One that can't be is blank, "sign in again". The key itself is left out when it's
 * lost. Preferences without a wrapped key are returned with what their plain key opens.
 */
internal suspend fun EarlierReleasePrefs.openPlebzVault(keys: PlebzKeyOpener): EarlierReleasePrefs {
    val opened = LinkedHashMap(values)
    val stored = string(EarlierReleasePrefs.VAULT_KEY)
    if (stored != null && stored.startsWith(WRAPPED_KEY)) {
        val key = base64OrNull(stored.removePrefix(WRAPPED_KEY))?.let { keys.open(it) }
        if (key == null) opened.remove(EarlierReleasePrefs.VAULT_KEY) else opened[EarlierReleasePrefs.VAULT_KEY] = StringValue(Base64.encode(key))
    }
    val vault = EarlierReleaseCredentialVault.from(EarlierReleasePrefs(opened))
    for ((key, value) in opened.toMap()) {
        when (value) {
            is StringValue -> if (SEALED in value.value) opened[key] = StringValue(vault.openText(value.value))
            is StringListValue -> if (value.value.any { SEALED in it }) opened[key] = StringListValue(value.value.map { vault.openText(it) })
            else -> Unit
        }
    }
    return EarlierReleasePrefs(opened, legacyStore)
}

/** [text] with what is sealed in it opened: the whole of it, or strings in the JSON it holds. */
private suspend fun EarlierReleaseCredentialVault.openText(text: String): String = when {
    text.startsWith(SEALED) -> reveal(text).orEmpty()
    SEALED !in text -> text
    else -> jsonTree(text)?.let { openTree(it).toString() }.orEmpty()
}

private suspend fun EarlierReleaseCredentialVault.openTree(value: JsonElement): JsonElement = when {
    value is JsonObject -> JsonObject(value.mapValues { openTree(it.value) })
    value is JsonArray -> JsonArray(value.map { openTree(it) })
    value is JsonPrimitive && value.isString && SEALED in value.content -> JsonPrimitive(openText(value.content))
    else -> value
}

internal fun jsonTree(text: String): JsonElement? = try {
    parseStrictJson(text).takeIf { it is JsonObject || it is JsonArray }
} catch (_: IllegalArgumentException) {
    null
}

private fun jsonObject(text: String): JsonObject? = jsonTree(text) as? JsonObject

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun base64OrNull(text: String): ByteArray? = try {
    decodeDartBase64(text)
} catch (_: IllegalArgumentException) {
    null
}

private const val TAG = "import"
private const val FORMAT = "plebz-handover"
private const val VERSION = 1

/** The mark of 2.x's vault key wrapped by the Keystore, before its base64. */
private const val WRAPPED_KEY = "ks1:"
private const val SEALED = EarlierReleaseCredentialVault.PREFIX
