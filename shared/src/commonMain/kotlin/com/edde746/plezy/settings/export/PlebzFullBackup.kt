package com.edde746.plezy.settings.export

import com.edde746.plezy.crypto.cryptoProvider
import com.edde746.plezy.data.Db
import com.edde746.plezy.data.connections.ConnectionStore
import com.edde746.plezy.data.connections.StoredConnection
import com.edde746.plezy.data.db.Profile_setting
import com.edde746.plezy.iptv.IptvSource
import com.edde746.plezy.iptv.IptvSources
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.BackendKind
import com.edde746.plezy.profiles.LocalProfile
import com.edde746.plezy.profiles.ProfileConnection
import com.edde746.plezy.profiles.ProfileConnectionRegistry
import com.edde746.plezy.profiles.ProfileRegistry
import com.edde746.plezy.profiles.profileUserScope
import com.edde746.plezy.secrets.SecretStore
import com.edde746.plezy.seerr.SEERR_SESSION_SECRET_PREFIX
import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.time.Instant

/** Plebz: what restoring a full backup came to ([PlebzFullBackup.restore]). */
sealed interface PlebzBackupRestore {
    /** The file is no Plebz full backup (a settings file, a Plebz 2.x backup, something else). */
    data object NotABackup : PlebzBackupRestore

    /** The password doesn't open it (or the file was changed: AES-GCM can't tell the two apart). */
    data object WrongPassword : PlebzBackupRestore

    /** It was restored: so many servers' connections, profiles and IPTV sources came back. */
    data class Restored(val connections: Int, val profiles: Int, val iptvSources: Int) : PlebzBackupRestore
}

/**
 * Plebz: the full backup (Plebz 2.x's): settings, every profile with its own settings, the server connections with
 * their tokens, the profiles' bindings to them, the IPTV sources and the Seerr sessions, in one file sealed with a
 * password. The envelope is 2.x's and stays readable (`formatVersion`, `app`, `contains`, the crypto header), so the
 * import can tell a backup from a settings file and say "wrong password" rather than "broken file"; the payload is
 * AES-256-GCM, the key stretched from the password with PBKDF2-HMAC-SHA256 over [ROUNDS] rounds (written in the file,
 * so a later count still reads older backups).
 *
 * Tracker sessions stay out, as in 2.x: they're connected again per profile. Restoring adds and replaces, never
 * deletes: a connection, profile or source this device has and the backup hasn't stays.
 */
class PlebzFullBackup internal constructor(
    private val db: Db,
    private val settings: SettingsBackup,
    private val connections: ConnectionStore,
    private val profiles: ProfileRegistry,
    private val bindings: ProfileConnectionRegistry,
    private val iptv: IptvSources,
    private val secrets: SecretStore,
    private val rounds: Int = ROUNDS,
) {
    /** The sealed backup under [password]; [profileScope] is the active profile's, whose library settings the settings part carries. */
    suspend fun create(password: String, activeProfileId: String?, profileScope: String?, appVersion: String, platform: String, now: Instant): ByteArray {
        val settingsFile = JSON.parseToJsonElement(settings.export(profileScope, appVersion, platform, now).decodeToString())
        val profileRows = db.read { deviceSettingQueries.selectAllProfileSettings().executeAsList() }
        val localProfiles = profiles.list()
        iptv.load()
        val scopes = (profileRows.map { it.profile_scope } + localProfiles.map { profileUserScope(it.id) }).toSortedSet()
        val seerr = buildMap {
            for (scope in scopes) secrets.get(SEERR_SESSION_SECRET_PREFIX + scope)?.let { put(scope, it.decodeToString()) }
        }
        val payload = Payload(
            settings = settingsFile,
            profileSettings = profileRows.groupBy({ it.profile_scope }) { BackupSetting(it.setting_key, it.value_json) },
            profiles = localProfiles.map { BackupProfile(it.id, it.displayName, it.avatarThumbUrl, it.pinHash, it.sortOrder, it.createdAt) },
            activeProfileId = activeProfileId,
            connections = connections.list().map { BackupConnection(it.id, it.kind.id, it.config, it.createdAt, it.lastAuthenticatedAt) },
            bindings = bindings.listAll().map { BackupBinding(it.profileId, it.connectionId, it.userIdentifier, it.userToken, it.isDefault, it.tokenAcquiredAt) },
            iptvSources = iptv.sources.value,
            // Plebz: every profile's own sources (per profile since 2026-12-20).
            iptvSourcesByProfile = localProfiles.associate { it.id to iptv.storedFor(it.id) }.filterValues { it.isNotEmpty() },
            seerrSessions = seerr,
        )
        val sealed = withContext(Dispatchers.IO) { seal(JSON.encodeToString(Payload.serializer(), payload), password) }
        val envelope = buildJsonObject {
            put("formatVersion", FORMAT_VERSION)
            put("app", APP)
            put("appVersion", appVersion)
            put("exportedAt", now.toString())
            put("platform", platform)
            put("contains", kotlinx.serialization.json.JsonArray(CONTAINS.map(::JsonPrimitive)))
            put("encryption", sealed.header)
            put("payload", Base64.encode(sealed.cipherText))
        }
        return PRETTY.encodeToString(JsonObject.serializer(), envelope).encodeToByteArray()
    }

    /** Restores [bytes] under [password]; [profileScope] is the active profile's, which the settings part's library settings go to. */
    suspend fun restore(bytes: ByteArray, password: String, profileScope: String?): PlebzBackupRestore {
        val envelope = envelope(bytes) ?: return PlebzBackupRestore.NotABackup
        val text = withContext(Dispatchers.IO) { open(envelope, password) } ?: return PlebzBackupRestore.WrongPassword
        val payload = try {
            JSON.decodeFromString(Payload.serializer(), text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "the backup's payload doesn't read" }
            return PlebzBackupRestore.NotABackup
        }
        var restoredConnections = 0
        for (entry in payload.connections) {
            val kind = BackendKind.entries.firstOrNull { it.id == entry.kind }
            if (kind == null) {
                Log.w(TAG) { "skipping a connection of the unknown kind ${entry.kind}" }
                continue
            }
            // One unreadable entry costs only itself.
            if (guarded("restoring a connection") { connections.upsert(StoredConnection(entry.id, kind, entry.config, entry.createdAt, entry.lastAuthenticatedAt)) }) {
                restoredConnections++
            }
        }
        var restoredProfiles = 0
        for (entry in payload.profiles) {
            val profile = LocalProfile(entry.id, entry.displayName, entry.avatarThumbUrl, entry.pinHash, entry.sortOrder, entry.createdAt)
            if (guarded("restoring a profile") { profiles.upsert(profile) }) restoredProfiles++
        }
        val known = connections.list().mapTo(HashSet()) { it.id }
        for (entry in payload.bindings) {
            if (entry.connectionId !in known) continue
            guarded("restoring a profile's connection") {
                bindings.upsert(
                    ProfileConnection(entry.profileId, entry.connectionId, entry.userToken, entry.userIdentifier, entry.isDefault, entry.tokenAcquiredAt),
                    makeDefault = entry.isDefault,
                )
            }
        }
        val rows = payload.profileSettings.flatMap { (scope, values) -> values.map { Profile_setting(scope, it.key, it.valueJson) } }
        if (rows.isNotEmpty()) db.write { rows.forEach(q.deviceSettingQueries::upsertProfileSetting) }
        for ((scope, session) in payload.seerrSessions) {
            guarded("restoring a Seerr session") { secrets.put(SEERR_SESSION_SECRET_PREFIX + scope, session.encodeToByteArray()) }
        }
        iptv.load()
        // Plebz: each profile's sources to that profile; a backup from before carries the active one's only.
        val added = if (payload.iptvSourcesByProfile.isEmpty()) {
            iptv.addNew(payload.iptvSources)
        } else {
            payload.iptvSourcesByProfile.flatMap { (profile, list) -> iptv.addNewFor(profile, list) }
        }
        // The settings last: a profile's library settings go to the active profile, as from a settings file.
        if (!profileScope.isNullOrEmpty()) {
            settings.import(JSON.encodeToString(JsonElement.serializer(), payload.settings).encodeToByteArray(), profileScope)
        }
        return PlebzBackupRestore.Restored(restoredConnections, restoredProfiles, added.size)
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, e) { "$what failed" }
        false
    }

    private class Sealed(val header: JsonObject, val cipherText: ByteArray)

    @OptIn(DelicateCryptographyApi::class)
    private suspend fun seal(text: String, password: String): Sealed {
        val salt = CryptographyRandom.nextBytes(SALT_BYTES)
        val nonce = CryptographyRandom.nextBytes(NONCE_BYTES)
        val cipher = cipher(password, salt, rounds)
        val boxed = cipher.encryptWithIv(nonce, text.encodeToByteArray())
        // GCM appends its tag; 2.x's envelope keeps it apart as `mac`.
        val body = boxed.copyOfRange(0, boxed.size - TAG_BYTES)
        val mac = boxed.copyOfRange(boxed.size - TAG_BYTES, boxed.size)
        val header = buildJsonObject {
            put("algorithm", ALGORITHM)
            put("kdf", KDF)
            put("iterations", rounds)
            put("salt", Base64.encode(salt))
            put("nonce", Base64.encode(nonce))
            put("mac", Base64.encode(mac))
        }
        return Sealed(header, body)
    }

    @OptIn(DelicateCryptographyApi::class)
    private suspend fun open(envelope: Envelope, password: String): String? = try {
        cipher(password, envelope.salt, envelope.rounds).decryptWithIv(envelope.nonce, envelope.payload + envelope.mac).decodeToString()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun cipher(password: String, salt: ByteArray, rounds: Int) =
        cryptoProvider.get(AES.GCM).keyDecoder().decodeFromByteArray(
            AES.Key.Format.RAW,
            cryptoProvider.get(PBKDF2).secretDerivation(SHA256, rounds, 256.bits, salt).deriveSecretToByteArray(password.encodeToByteArray()),
        ).cipher()

    @Serializable
    private data class Payload(
        val settings: JsonElement,
        val profileSettings: Map<String, List<BackupSetting>> = emptyMap(),
        val profiles: List<BackupProfile> = emptyList(),
        val activeProfileId: String? = null,
        val connections: List<BackupConnection> = emptyList(),
        val bindings: List<BackupBinding> = emptyList(),
        val iptvSources: List<IptvSource> = emptyList(),
        val iptvSourcesByProfile: Map<String, List<IptvSource>> = emptyMap(),
        val seerrSessions: Map<String, String> = emptyMap(),
    )

    @Serializable
    private data class BackupSetting(val key: String, val valueJson: String)

    @Serializable
    private data class BackupProfile(
        val id: String,
        val displayName: String,
        val avatarThumbUrl: String? = null,
        val pinHash: String? = null,
        val sortOrder: Long = 0,
        val createdAt: Long,
    )

    @Serializable
    private data class BackupConnection(val id: String, val kind: String, val config: JsonObject, val createdAt: Long, val lastAuthenticatedAt: Long? = null)

    @Serializable
    private data class BackupBinding(
        val profileId: String,
        val connectionId: String,
        val userIdentifier: String,
        val userToken: String? = null,
        val isDefault: Boolean = false,
        val tokenAcquiredAt: Long? = null,
    )

    companion object {
        private const val TAG = "PlebzBackup"
        private const val FORMAT_VERSION = 1
        private const val APP = "plebz-neu"
        private val CONTAINS = listOf("settings", "servers", "iptv", "profiles", "seerr")
        private const val ALGORITHM = "aes-256-gcm"
        private const val KDF = "pbkdf2-hmac-sha256"

        /**
         * 2.x's count since its 1.3.0: OWASP's figure for PBKDF2-HMAC-SHA256 (2023). A TV box takes a few seconds, off
         * the main thread; a backup is made rarely and a weak password is guessed often. Older files name their own.
         */
        const val ROUNDS = 600_000
        private const val SALT_BYTES = 16
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16

        // A crafted file can neither hold the import for hours nor pass a trivial count off as protection.
        private const val MIN_ROUNDS = 10_000
        private const val MAX_ROUNDS = 5_000_000

        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val PRETTY = Json { prettyPrint = true; prettyPrintIndent = "  " }

        /** Whether [bytes] look like a Plebz full backup (its readable envelope), before any password. */
        fun isBackup(bytes: ByteArray): Boolean = envelope(bytes) != null

        /** The backup's suggested file name for the local date: `plebz-backup-YYYYMMDD.json`. */
        fun defaultFileName(year: Int, month: Int, day: Int): String =
            "plebz-backup-${year.toString().padStart(4, '0')}${month.toString().padStart(2, '0')}${day.toString().padStart(2, '0')}.json"

        private class Envelope(val rounds: Int, val salt: ByteArray, val nonce: ByteArray, val mac: ByteArray, val payload: ByteArray)

        private fun envelope(bytes: ByteArray): Envelope? = try {
            val json = JSON.parseToJsonElement(bytes.decodeToString()) as? JsonObject
            val header = json?.get("encryption") as? JsonObject
            fun field(key: String) = (header?.get(key) as? JsonPrimitive)?.contentOrNull
            val rounds = (header?.get("iterations") as? JsonPrimitive)?.intOrNull
            val payload = (json?.get("payload") as? JsonPrimitive)?.contentOrNull
            val app = (json?.get("app") as? JsonPrimitive)?.contentOrNull
            when {
                app != APP || header == null || payload == null || rounds == null -> null
                field("algorithm") != ALGORITHM || field("kdf") != KDF || rounds !in MIN_ROUNDS..MAX_ROUNDS -> null
                else -> Envelope(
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
    }
}
