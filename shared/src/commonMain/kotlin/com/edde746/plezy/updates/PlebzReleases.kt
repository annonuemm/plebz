package com.edde746.plezy.updates

import com.edde746.plezy.crypto.cryptoProvider
import com.edde746.plezy.net.readBody
import com.edde746.plezy.net.readText
import dev.whyoleg.cryptography.algorithms.SHA256
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/** Plebz: one downloadable file of a Plebz release on GitHub; [sha256] lower-case hex where GitHub reports a digest. */
data class PlebzReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String?)

/**
 * Plebz: a published Plebz release (Plebz 2.x's `PlebzRelease`). [build] is the Android build number it carries
 * ("…+551" or "…build551"), which decides whether it is newer, never the version name; [important] is offered whatever
 * "Updates anbieten" says ([PlebzReleases.isImportantTag]). [notes] are empty since Plebz 1.3.1: the notes live in the
 * app ("Was ist neu").
 */
data class PlebzRelease(
    val tag: String,
    val title: String,
    val notes: String,
    val build: Int?,
    val assets: List<PlebzReleaseAsset>,
    val important: Boolean = false,
)

/** Plebz: GitHub answered the release query, but not with a release. */
class PlebzUpdateCheckException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Plebz: the downloaded update is not the file the release lists (its digest differs, or the release has none). */
class PlebzUpdateIntegrityException(message: String) : Exception(message)

/**
 * Plebz: how often the start-up check may show an available update ("Updates anbieten", Plebz 2.x's
 * `PlebzUpdateOffer`). Only with "Beim Start nach Updates suchen" on; asking by hand always shows it, and an important
 * release comes whatever is set here.
 */
@Serializable
enum class PlebzUpdateOffer(val spacing: Duration?) {
    WHEN_AVAILABLE(null),
    WEEKLY(7.days),
    BIWEEKLY(14.days),
    MONTHLY(30.days),
}

/**
 * Plebz: whether the start-up check shows an available update now. GitHub is still asked at every start (that lets an
 * [important] release through at once), but the offer waits out [offer]'s spacing since the last one ([lastOfferAtMs],
 * 0 for never); a "Später" counts as one. A last offer in the future, a clock set back, holds nothing up.
 */
fun plebzUpdateOfferDue(offer: PlebzUpdateOffer, lastOfferAtMs: Long, nowMs: Long, important: Boolean): Boolean {
    val spacing = offer.spacing
    if (important || spacing == null || lastOfferAtMs <= 0) return true
    if (lastOfferAtMs > nowMs) return true
    return nowMs - lastOfferAtMs >= spacing.inWholeMilliseconds
}

/** Plebz: reading Plebz's GitHub releases (Plebz 2.x's `PlebzUpdateService`, its parsing and choices). */
object PlebzReleases {
    /** Whether a release tag marks an important update: `v1.22.2+779-wichtig`. The tag, not the body (2.x's reason). */
    fun isImportantTag(tag: String): Boolean = IMPORTANT.containsMatchIn(tag)

    /** The build number in "…+551", "…build551" or "(Build 551)". */
    fun buildNumberOf(text: String): Int? = BUILD.find(text)?.groupValues?.get(1)?.toIntOrNull()

    fun isNewer(release: PlebzRelease, currentBuild: Int): Boolean = (release.build ?: -1) > currentBuild

    /** Whether [tag] names this Plebz, version 2 and up: Plebz 1.x shares the repository and may carry higher builds. */
    fun isThisPlebz(tag: String): Boolean = (MAJOR.find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: 0) >= 2

    /**
     * The APK for the first of [supportedAbis] (the device's own order of preference) the release has a file for, by
     * the names Plebz's release builds give them: `…-arm64-…`, `…-arm32-…`, `…-x86_64-…`.
     */
    fun assetFor(assets: List<PlebzReleaseAsset>, supportedAbis: List<String>): PlebzReleaseAsset? {
        for (abi in supportedAbis) {
            val label = ABI_LABELS[abi] ?: continue
            assets.firstOrNull { val name = it.name.lowercase(); name.endsWith(".apk") && "-$label-" in name }?.let { return it }
        }
        return null
    }

    /**
     * The release's profile (`….dm`, Android's "dex metadata"): installed with the APK, it has Android compile Plebz at
     * once instead of on some idle night, until when everything runs up to three times slower (audit 2026-12-23). It fits
     * only the APKs built with it, whichever processor they are for.
     */
    fun profileOf(assets: List<PlebzReleaseAsset>): PlebzReleaseAsset? = assets.firstOrNull { it.name.endsWith(".dm", ignoreCase = true) }

    /** [json] (one release of GitHub's API) as a release, or null without a tag. */
    fun parseRelease(json: JsonObject): PlebzRelease? {
        val tag = json.string("tag_name") ?: return null
        val title = json.string("name")?.takeIf { it.isNotEmpty() } ?: tag
        val assets = (json["assets"] as? JsonArray).orEmpty().mapNotNull { raw ->
            val asset = raw as? JsonObject ?: return@mapNotNull null
            val name = asset.string("name") ?: return@mapNotNull null
            val url = asset.string("browser_download_url") ?: return@mapNotNull null
            PlebzReleaseAsset(name, url, (asset["size"] as? JsonPrimitive)?.longOrNull ?: 0L, sha256Of(asset.string("digest")))
        }
        return PlebzRelease(
            tag = tag,
            title = title,
            notes = json.string("body").orEmpty(),
            build = buildNumberOf(tag) ?: buildNumberOf(title) ?: assets.firstNotNullOfOrNull { buildNumberOf(it.name) },
            assets = assets,
            important = isImportantTag(tag),
        )
    }

    private fun sha256Of(digest: String?): String? {
        if (digest == null || !digest.startsWith("sha256:")) return null
        val hex = digest.removePrefix("sha256:").lowercase()
        return hex.takeIf { HEX64.matches(it) }
    }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private val IMPORTANT = Regex("[-_.](wichtig|important)$", RegexOption.IGNORE_CASE)
    private val BUILD = Regex("""(?:\+|build\s*)(\d+)""", RegexOption.IGNORE_CASE)
    private val MAJOR = Regex("""^v?(\d+)\.""")
    private val HEX64 = Regex("^[0-9a-f]{64}$")
    private val ABI_LABELS = mapOf("arm64-v8a" to "arm64", "armeabi-v7a" to "arm32", "x86_64" to "x86_64")
}

/**
 * Plebz: the releases of [repository] ("owner/name") on GitHub and their files, through [http] (Plebz 2.x's
 * `PlebzUpdateService`). What makes an update safe is Android itself (it refuses an APK not signed with the installed
 * app's key) plus the file digest GitHub publishes, checked here: no digest, no install.
 */
class PlebzReleaseClient(
    private val http: HttpClient,
    private val repository: String = PLEBZ_RELEASE_REPOSITORY,
    private val apiBase: String = "https://api.github.com",
    private val idleTimeout: Duration = DOWNLOAD_IDLE_TIMEOUT,
) {
    /**
     * The published releases of this Plebz ([PlebzReleases.isThisPlebz]) among the [count] newest, drafts left out; empty
     * when there is none. Pre-releases count: version 2 is published as one, as Plebz up to 1.48.0 leaves those out and
     * would install it without a copy of its setup, so GitHub's "latest" stays Plebz 1.x's last. Throws when GitHub can't
     * be asked or answers with anything else (a refusal, a rate limit, no network): those used to read as "nothing newer",
     * a claim the app could not make.
     */
    suspend fun recentReleases(count: Int = 20): List<PlebzRelease> {
        val answer = get("repos/$repository/releases?per_page=$count") as? JsonArray ?: return emptyList()
        return answer.mapNotNull { raw ->
            val release = raw as? JsonObject ?: return@mapNotNull null
            if (release.flag("draft")) null else PlebzReleases.parseRelease(release)?.takeIf { PlebzReleases.isThisPlebz(it.tag) }
        }
    }

    /**
     * Downloads [asset] into [directory] (emptied first unless [beside] says to keep what is there) and checks it against the digest GitHub published; the file's
     * path. Throws on a failed or stalled download (no byte for [idleTimeout]), a mismatch or a missing digest; a file
     * that did not finish or did not match is removed. Cancelling the coroutine stops it.
     */
    suspend fun download(asset: PlebzReleaseAsset, directory: String, beside: Boolean = false, onProgress: (Float) -> Unit = {}): String {
        val expected = asset.sha256 ?: throw PlebzUpdateIntegrityException("the release publishes no checksum for ${asset.name}")
        val folder = Path(directory)
        val file = Path(folder, asset.name.substringAfterLast('/'))
        withContext(Dispatchers.IO) {
            if (SystemFileSystem.exists(folder)) {
                if (!beside) SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it, mustExist = false) }
            } else {
                SystemFileSystem.createDirectories(folder)
            }
        }
        var complete = false
        try {
            val digest = http.prepareGet(asset.url) {
                timeout {
                    requestTimeoutMillis = Long.MAX_VALUE
                    socketTimeoutMillis = idleTimeout.inWholeMilliseconds
                }
            }.execute { response ->
                if (response.status != HttpStatusCode.OK) throw PlebzUpdateCheckException("the download answered HTTP ${response.status.value}")
                val total = response.contentLength() ?: asset.size
                val hash = cryptoProvider.get(SHA256).hasher().createHashFunction()
                response.readBody { body ->
                    withContext(Dispatchers.IO) {
                        SystemFileSystem.sink(file).buffered().use { sink ->
                            val chunk = ByteArray(CHUNK)
                            var received = 0L
                            while (true) {
                                val read = body.readAvailable(chunk, 0, chunk.size)
                                if (read < 0) break
                                if (read == 0) continue
                                sink.write(chunk, 0, read)
                                hash.update(chunk, 0, read)
                                received += read
                                if (total > 0) onProgress((received.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                    }
                }
                hash.hashToByteArray().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
            }
            if (digest != expected) throw PlebzUpdateIntegrityException("the downloaded update does not match the published checksum")
            complete = true
            return file.toString()
        } finally {
            if (!complete) withContext(Dispatchers.IO) { runCatching { SystemFileSystem.delete(file, mustExist = false) } }
        }
    }

    /** GitHub's answer at [path]: null for a 404 (a repository without a release); throws for any other refusal. */
    private suspend fun get(path: String): JsonElement? = try {
        http.prepareGet("$apiBase/$path") {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            timeout { requestTimeoutMillis = REQUEST_TIMEOUT.inWholeMilliseconds }
        }.execute { response ->
            when (response.status) {
                HttpStatusCode.NotFound -> null
                HttpStatusCode.OK -> {
                    val text = response.readText(MAX_BODY_BYTES) ?: throw PlebzUpdateCheckException("GitHub's answer is over $MAX_BODY_BYTES bytes")
                    Json.parseToJsonElement(text)
                }
                else -> throw PlebzUpdateCheckException("GitHub answered HTTP ${response.status.value}")
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: PlebzUpdateCheckException) {
        throw e
    } catch (e: Exception) {
        throw PlebzUpdateCheckException("GitHub could not be asked", e)
    }

    private fun JsonObject.flag(key: String): Boolean = (get(key) as? JsonPrimitive)?.booleanOrNull == true

    companion object {
        /** Where Plebz's releases are published. */
        const val PLEBZ_RELEASE_REPOSITORY = "annonuemm/plebz"

        /** How long the download may go without a byte before it counts as failed (2.x's `downloadIdleTimeout`). */
        val DOWNLOAD_IDLE_TIMEOUT = 30.seconds
        private val REQUEST_TIMEOUT = 15.seconds
        private const val MAX_BODY_BYTES = 4L * 1024 * 1024
        private const val CHUNK = 64 * 1024
    }
}
