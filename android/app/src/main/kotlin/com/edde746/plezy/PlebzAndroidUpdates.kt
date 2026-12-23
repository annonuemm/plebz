package com.edde746.plezy

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import com.edde746.plezy.log.Log
import com.edde746.plezy.updates.PlebzUpdateDevice
import com.edde746.plezy.updates.PlebzUpdateFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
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

    /** From Android 12 on: the profile a release carries is in the format of its ART. */
    override val takesProfile: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    override suspend fun install(files: PlebzUpdateFiles): Boolean {
        val apk = File(files.apk)
        if (!apk.isFile) return false
        val profile = files.profile?.let(::File)?.takeIf { it.isFile && takesProfile }
        return profile?.let { installWithProfile(apk, it) } ?: open(apk)
    }

    /**
     * Installs [apk] in a session of Android's own installer, the only way an app can hand [profile] over with it. The
     * user confirms as ever. True once they said no, false when Android refused it, null when no session came about (the
     * APK is then opened as before). A success ends this process.
     */
    private suspend fun installWithProfile(apk: File, profile: File): Boolean? {
        val installer = context.packageManager.packageInstaller
        var session = -1
        var handedOver = false
        try {
            session = withContext(Dispatchers.IO) {
                installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(context.packageName)
                params.setInstallReason(PackageManager.INSTALL_REASON_USER)
                params.setSize(apk.length() + profile.length())
                val id = installer.createSession(params)
                session = id
                installer.openSession(id).use { open ->
                    // Android pairs the two by their names.
                    for ((file, name) in listOf(apk to "base.apk", profile to "base.dm")) {
                        ensureActive()
                        open.openWrite(name, 0, file.length()).use { out ->
                            file.inputStream().use { it.copyTo(out, COPY_BUFFER) }
                            open.fsync(out)
                        }
                    }
                }
                id
            }
            val status = commit(installer, session) { handedOver = true }
            Log.i(TAG) { "the installer ended with status $status" }
            return status == PackageInstaller.STATUS_FAILURE_ABORTED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "the update could not be installed in a session" }
            return if (handedOver) false else null
        } finally {
            // Closed while Android asks or installs, it goes on; one never handed over is thrown away.
            if (session >= 0 && !handedOver) runCatching { installer.abandonSession(session) }
        }
    }

    /** Commits [session] and shows Android's question ([asked] once it is up); the status it ends with. */
    private suspend fun commit(installer: PackageInstaller, session: Int, asked: () -> Unit): Int {
        val results = Channel<Intent>(Channel.UNLIMITED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                results.trySend(intent)
            }
        }
        val action = "${context.packageName}.PLEBZ_UPDATE_STATUS"
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            // Mutable: the installer writes the status into it. For this app alone, and only its own session counts.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val status = PendingIntent.getBroadcast(context, session, Intent(action).setPackage(context.packageName), flags)
            installer.openSession(session).use { it.commit(status.intentSender) }
            for (intent in results) {
                if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != session) continue
                val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (code != PackageInstaller.STATUS_PENDING_USER_ACTION) return code
                val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (question == null || !start(question)) error("Android's question could not be shown")
                asked()
            }
            error("no status")
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    /** Opens [apk] in the system's installer. */
    private fun open(apk: File): Boolean {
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
        const val TAG = "plebz-updates"
        const val COPY_BUFFER = 1 shl 18

        const val APK_MIME = "application/vnd.android.package-archive"

        /** Plebz's package. */
        const val PLEBZ_PACKAGE = "app.plebz"

        /** A debug build's stand-in for GitHub's API, one address in the app's files folder. */
        const val STAND_IN_FILE = "plebz_update_api.txt"
    }
}
