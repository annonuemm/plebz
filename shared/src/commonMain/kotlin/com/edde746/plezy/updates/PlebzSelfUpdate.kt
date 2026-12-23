package com.edde746.plezy.updates

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.log.Log
import com.edde746.plezy.settings.AppSettings
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

/**
 * Plebz: what the device does for Plebz's own updates (Android's side of Plebz 2.x's `com.plebz/update_installer`).
 * Updates cannot be silent for an app installed by hand: Android's installer asks once per update, and Plebz must be
 * allowed to install apps.
 */
interface PlebzUpdateDevice {
    /**
     * Whether this install updates itself from Plebz's releases: a release build installed as Plebz (`app.plebz`).
     * A development build beside it never does.
     */
    val active: Boolean

    /**
     * A development build's stand-in for GitHub's API (a local server answering `/repos/<owner>/<name>/releases…`), so a
     * whole update can be tried on an emulator without publishing anything; always null in the product.
     */
    val releaseApiBase: String? get() = null

    /** The installed build number (CURRENT_PROJECT_VERSION), which a release's build is compared with. */
    val installedBuild: Int

    /** The installed version ("2.0.0"), as "Plebz wurde aktualisiert" names it. */
    val installedVersion: String

    /** The processor types this device runs, best first (Android's `Build.SUPPORTED_ABIS`). */
    val supportedAbis: List<String>

    /** The folder the downloaded update lands in (the app's cache, emptied before each download). */
    val downloadDirectory: String

    /** Whether the device is online over mobile data alone right now (the download may be paid for). */
    fun onMobileDataOnly(): Boolean

    /** Whether Plebz may install apps ("Unbekannte Apps installieren"). */
    fun canInstall(): Boolean

    /** Opens the system page that allows it. */
    fun openInstallPermission()

    /** Hands [apkPath] to Android's installer; false when it could not be handed over. */
    fun install(apkPath: String): Boolean
}

/** Plebz: an update found and ready to offer: [release], the file for this device, and what the offer's lead says. */
data class PlebzUpdateFound(val release: PlebzRelease, val asset: PlebzReleaseAsset, val important: Boolean, val onMobileData: Boolean)

/** Plebz: the outcome of a check the user asked for. */
sealed interface PlebzCheckResult {
    data object UpToDate : PlebzCheckResult

    /** GitHub could not be asked: nothing is known about what is newer (not "up to date"). */
    data object Failed : PlebzCheckResult

    /** The newer release has no file for this device's processor. */
    data object NoDownload : PlebzCheckResult

    data class Found(val update: PlebzUpdateFound) : PlebzCheckResult
}

/**
 * Plebz: Plebz's own updates, as Plebz 2.x's `plebz_updates.dart`: the start-up check (with "Beim Start nach Updates
 * suchen" on, keeping to "Updates anbieten"; an important release comes anyway, also when an ordinary one has followed
 * it), the check by hand (always shows), the download, and "Plebz wurde aktualisiert" once after an update.
 */
class PlebzSelfUpdate(
    private val releases: PlebzReleaseClient,
    private val settings: DeviceSettingsRepository,
    val device: PlebzUpdateDevice,
    private val clock: Clock = Clock.System,
) {
    /** The start-up check: an update to offer now, or null (off, nothing newer, not due, failed: all silent). */
    suspend fun atLaunch(): PlebzUpdateFound? {
        if (!device.active || !settings.value(AppSettings.autoCheckUpdatesOnStartup)) return null
        val result = check(userInitiated = false)
        return (result as? PlebzCheckResult.Found)?.update
    }

    /** The check the user asked for: says "up to date" and failures too. */
    suspend fun checkNow(): PlebzCheckResult = if (device.active) check(userInitiated = true) else PlebzCheckResult.UpToDate

    private suspend fun check(userInitiated: Boolean): PlebzCheckResult {
        val published = try {
            releases.recentReleases()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "GitHub could not be asked" }
            return PlebzCheckResult.Failed
        }
        val build = device.installedBuild
        val release = published.maxByOrNull { it.build ?: -1 }
        Log.i(TAG) { "installed build $build, latest release ${release?.tag ?: "none"}" }
        if (release == null || !PlebzReleases.isNewer(release, build)) return PlebzCheckResult.UpToDate
        val asset = PlebzReleases.assetFor(release.assets, device.supportedAbis) ?: return PlebzCheckResult.NoDownload
        // An important release still counts once an ordinary one has followed it.
        val important = published.any { it.important && PlebzReleases.isNewer(it, build) }
        if (!userInitiated) {
            val offer = settings.value(AppSettings.plebzUpdateOffer)
            val due = plebzUpdateOfferDue(offer, settings.value(AppSettings.plebzLastUpdateOfferAt), clock.now().toEpochMilliseconds(), important)
            if (!due) {
                Log.i(TAG) { "${release.title} waits for the next offer (${offer.name})" }
                return PlebzCheckResult.UpToDate
            }
        }
        // Shown is offered: a "Später" holds until the next offer is due.
        settings.set(AppSettings.plebzLastUpdateOfferAt, clock.now().toEpochMilliseconds())
        return PlebzCheckResult.Found(PlebzUpdateFound(release, asset, important, device.onMobileDataOnly()))
    }

    /** Downloads [update]'s file (checked against its digest); the file's path. Throws when that fails. */
    suspend fun download(update: PlebzUpdateFound, onProgress: (Float) -> Unit): String =
        releases.download(update.asset, device.downloadDirectory, onProgress)

    /**
     * Once after an update, at start: the notes since the build last started (a skipped release's too), to show under
     * "Du nutzt jetzt Plebz …"; null when nothing is to be said: the same build, an older one, or a first start (a fresh
     * install is not an update).
     */
    suspend fun updatedNotes(entries: suspend () -> List<PlebzWhatsNewEntry>): List<PlebzWhatsNewEntry>? {
        val current = device.installedBuild
        if (current <= 0) return null
        val lastSeen = settings.value(AppSettings.plebzLastSeenBuild)
        if (lastSeen == current) return null
        settings.set(AppSettings.plebzLastSeenBuild, current)
        if (lastSeen > current || lastSeen <= 0) return null
        Log.i(TAG) { "first start of build $current (last seen $lastSeen)" }
        return plebzWhatsNewSince(entries(), lastSeen, current)
    }

    private companion object {
        const val TAG = "plebz-updates"
    }
}

/** Plebz: Plebz's own updates on [graph] (its HTTP client, settings and clock), for [device]. */
fun plebzSelfUpdate(graph: com.edde746.plezy.app.AppGraph, device: PlebzUpdateDevice): PlebzSelfUpdate =
    PlebzSelfUpdate(
        device.releaseApiBase?.let { PlebzReleaseClient(graph.http, apiBase = it) } ?: PlebzReleaseClient(graph.http),
        graph.data.deviceSettings,
        device,
        graph.clock,
    )
