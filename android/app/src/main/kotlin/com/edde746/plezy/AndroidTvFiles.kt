package com.edde746.plezy

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.edde746.plezy.app.TvFile
import com.edde746.plezy.app.TvFileAccess
import com.edde746.plezy.log.Log
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Plebz: the TV's storage for Settings → Backup, as Plebz 2.x reaches it where the box has no document picker a remote
 * can work: its volumes (internal storage, a USB stick, an SD card) as plain folders, with all-files access on Android
 * 11 and later (`MANAGE_EXTERNAL_STORAGE`, asked for once on the system's page for it), the storage permissions before.
 * Never logs a file's contents.
 */
internal class AndroidTvFiles(context: Context) : TvFileAccess {
    private val context: Context = context.applicationContext

    /** Before Android 11: the activity's launcher that asks for the storage permissions. Main thread. */
    private var activity: ComponentActivity? = null
    private var legacy: ActivityResultLauncher<Array<String>>? = null

    /** Registers [activity]'s permission launcher, in its `onCreate` (as [AndroidFiles.attach]). */
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    fun attach(activity: ComponentActivity) {
        this.activity = activity
        legacy = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    }

    fun detach(activity: ComponentActivity) {
        if (this.activity !== activity) return
        this.activity = null
        legacy = null
    }

    override fun hasAccess(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /**
     * The system's page for this app's all-files access, else the list of all apps' (some boxes have only that); false
     * when the box has neither (then `adb shell appops set <package> MANAGE_EXTERNAL_STORAGE allow`). Before Android 11
     * the system's permission dialog asks for the storage permissions.
     */
    @SuppressLint("InlinedApi")
    override fun requestAccess(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val launcher = legacy ?: return false
            return runCatching {
                launcher.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
            }.isSuccess
        }
        val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
        val all = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        for (intent in listOf(own, all)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) == null) continue
            val started = runCatching { context.startActivity(intent) }.isSuccess
            if (started) return true
        }
        return false
    }

    override val accessCommand: String get() = "adb shell appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow"

    override fun roots(): List<TvFile> {
        val storage = context.getSystemService(StorageManager::class.java)
        val volumes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            storage?.storageVolumes.orEmpty().mapNotNull { volume ->
                val dir = volume.directory ?: return@mapNotNull null
                TvFile(dir.absolutePath, volume.getDescription(context) ?: dir.name, folder = true, removable = volume.isRemovable)
            }
        } else {
            emptyList()
        }
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        return volumes.ifEmpty { listOf(TvFile(primary.absolutePath, primary.name, folder = true, removable = false)) }
    }

    override suspend fun list(folder: TvFile): List<TvFile> = withContext(Dispatchers.IO) {
        val entries = File(folder.path).listFiles().orEmpty().filterNot { it.isHidden }
        entries.map { TvFile(it.absolutePath, it.name, folder = it.isDirectory) }
            .sortedWith(compareBy<TvFile> { !it.folder }.thenBy { it.name.lowercase() })
    }

    override suspend fun read(file: TvFile): String? = withContext(Dispatchers.IO) {
        try {
            File(file.path).takeIf { it.length() <= MAX_BYTES }?.readText()
        } catch (e: Exception) {
            Log.w(TAG, e) { "Reading a backup failed" }
            null
        }
    }

    override suspend fun write(folder: TvFile, name: String, text: String): TvFile? = withContext(Dispatchers.IO) {
        try {
            val file = File(folder.path, name)
            file.writeText(text)
            TvFile(file.absolutePath, file.name, folder = false)
        } catch (e: Exception) {
            Log.w(TAG, e) { "Writing a backup failed" }
            null
        }
    }

    /** Where a save starts: a removable volume first (a stick goes to the next box), its Download folder if it has one. */
    override fun startFolder(): TvFile? {
        val roots = roots()
        val root = roots.firstOrNull { it.removable } ?: roots.firstOrNull() ?: return null
        val download = File(root.path, Environment.DIRECTORY_DOWNLOADS)
        return if (download.isDirectory) TvFile(download.absolutePath, download.name, folder = true) else root
    }

    private companion object {
        const val TAG = "TvFiles"

        /** A settings file is small: anything past this isn't one. */
        const val MAX_BYTES = 16L * 1024 * 1024
    }
}
