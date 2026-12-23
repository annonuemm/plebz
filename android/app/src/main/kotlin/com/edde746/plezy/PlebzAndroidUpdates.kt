package com.edde746.plezy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.edde746.plezy.updates.PlebzUpdateDevice
import java.io.File

/**
 * Plebz: Android's side of Plebz's own updates (Plebz 2.x's `UpdateInstallerChannel`). An app installed by hand cannot
 * update itself silently: the installer asks once per update, and before that Android wants Plebz allowed to install
 * apps at all ("Unbekannte Apps installieren"). Android checks the signature itself: an APK not signed with the
 * installed app's key is refused, whatever the download claimed.
 *
 * The APK goes to the installer that came with the system, not to whichever app claims APKs: a file manager or another
 * store registered for them would otherwise be offered the update (and the read grant on it) too. A box with no system
 * installer for it keeps the open request.
 *
 * [active] only in a release build installed as Plebz (`app.plebz`). A debug build (Plebz Dev) is active only against a
 * stand-in for GitHub named in its files folder, written over adb (`run-as app.plebz.dev`), to try a whole update on an
 * emulator; a release build never reads that file.
 */
internal class PlebzAndroidUpdates(context: Context, private val activity: () -> android.app.Activity?) : PlebzUpdateDevice {
    private val context = context.applicationContext

    override val releaseApiBase: String? = if (BuildConfig.DEBUG) {
        File(this.context.filesDir, STAND_IN_FILE).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.startsWith("http") }
    } else {
        null
    }

    override val active: Boolean =
        (BuildConfig.BUILD_TYPE == "release" && this.context.packageName == PLEBZ_PACKAGE) || releaseApiBase != null

    override val installedBuild: Int = BuildConfig.PLEBZ_BUILD

    override val installedVersion: String = BuildConfig.VERSION_NAME

    override val supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList()

    override val downloadDirectory: String = File(this.context.cacheDir, "plebz_updates").absolutePath

    override fun onMobileDataOnly(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    override fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    override fun openInstallPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        start(intent)
    }

    override fun install(apkPath: String): Boolean {
        val apk = File(apkPath)
        if (!apk.isFile) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        systemInstaller(intent)?.let(intent::setPackage)
        return start(intent)
    }

    /** Starts [intent] from the activity on screen, else as a new task; false when nothing takes it. */
    private fun start(intent: Intent): Boolean {
        val from = activity()
        if (from == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            (from ?: context).startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** The package of a system app that installs what [intent] opens, or null when none does. */
    private fun systemInstaller(intent: Intent): String? {
        val packageManager = context.packageManager
        val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return matches.map { it.activityInfo }.firstOrNull { (it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }?.packageName
    }

    private companion object {
        const val APK_MIME = "application/vnd.android.package-archive"

        /** Plebz's package. */
        const val PLEBZ_PACKAGE = "app.plebz"

        /** A debug build's stand-in for GitHub's API, one address in the app's files folder. */
        const val STAND_IN_FILE = "plebz_update_api.txt"
    }
}
