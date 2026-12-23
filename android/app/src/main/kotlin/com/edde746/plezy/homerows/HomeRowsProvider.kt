package com.edde746.plezy.homerows

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

/**
 * Plebz: the app's home rows for a launcher signed with its key (Plebz 2.x's): `content://<applicationId>.homerows/rows`
 * is one row with a `json` column holding the latest snapshot, `…/art/<key>` the artwork it names.
 *
 * Reachable only with `<applicationId>.permission.HOME_ROWS`, a signature permission: apps signed with the app's own key
 * hold it without asking, every other app is refused by the system before this provider sees the call. It answers from
 * what the app last wrote, so a launcher can read it while the app itself is not running.
 */
class HomeRowsProvider : ContentProvider() {
    private val fetchLocks = ConcurrentHashMap<String, Any>()

    override fun onCreate(): Boolean = context != null

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val context = context ?: return null
        if (uri.pathSegments != listOf("rows")) return null
        val cursor = MatrixCursor(arrayOf("json"))
        HomeRowsFiles.store(context).snapshot()?.let { cursor.addRow(arrayOf(it)) }
        cursor.setNotificationUri(context.contentResolver, HomeRowsFiles.rowsUri(context))
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Home rows are read-only")
        val segments = uri.pathSegments
        if (segments.size != 2 || segments[0] != "art") throw FileNotFoundException(uri.toString())
        val file = HomeRowsFiles.art(context ?: throw FileNotFoundException(uri.toString()), segments[1], fetchLocks)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = when (uri.pathSegments.firstOrNull()) {
        "rows" -> "vnd.android.cursor.item/vnd.app.plebz.homerows"
        "art" -> "image/*"
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/** Plebz: where the home rows lie, for the provider and for the app itself (the screensaver). */
internal object HomeRowsFiles {
    private val locks = ConcurrentHashMap<String, Any>()

    fun authority(context: Context): String = "${context.packageName}.homerows"

    fun rowsUri(context: Context): Uri = Uri.parse("content://${authority(context)}/rows")

    fun store(context: Context) = HomeRowsStore(File(context.noBackupFilesDir, "home_rows"), File(context.cacheDir, "home_rows_art"))

    /** The artwork of [key], fetched once; throws [FileNotFoundException] when there is none to be had. Blocks. */
    fun art(context: Context, key: String, fetchLocks: ConcurrentHashMap<String, Any> = locks): File {
        val store = store(context)
        val file = store.artFile(key) ?: throw FileNotFoundException(key)
        if (!file.isFile) {
            synchronized(fetchLocks.getOrPut(key) { Any() }) {
                if (!file.isFile) ArtworkFetch.fetch(store.source(key) ?: throw FileNotFoundException(key), file)
            }
        }
        return file
    }
}
