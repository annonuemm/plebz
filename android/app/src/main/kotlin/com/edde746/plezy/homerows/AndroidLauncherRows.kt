package com.edde746.plezy.homerows

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.edde746.plezy.launcher.LauncherRows
import com.edde746.plezy.log.Log
import java.util.concurrent.Executors

/**
 * Plebz: keeps the home rows ([HomeRowsStore]) and announces each change on [HomeRowsFiles.rowsUri], so a launcher
 * watching it refreshes at once. While the app runs it also takes a launcher's call for fresh rows
 * (`<applicationId>.homerows.REFRESH`, sent only by apps holding the rows' signature permission); the receiver is
 * registered here, not in the manifest, so the call never starts the app.
 */
internal class AndroidLauncherRows(context: Context) : LauncherRows {
    private val context = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "home-rows").apply { priority = Thread.MIN_PRIORITY } }

    override val artBase: String = "content://${HomeRowsFiles.authority(this.context)}/art"

    override var onRefresh: (() -> Unit)? = null

    init {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                onRefresh?.invoke()
            }
        }
        try {
            ContextCompat.registerReceiver(
                this.context,
                receiver,
                IntentFilter("${this.context.packageName}.homerows.REFRESH"),
                "${this.context.packageName}.permission.HOME_ROWS",
                Handler(Looper.getMainLooper()),
                ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, e) { "launcher refresh calls unavailable" }
        }
    }

    override fun begin(owner: String) = run { it.begin(owner) }

    override fun publish(snapshot: String, sources: Map<String, String>) = run {
        it.write(snapshot, sources)
        true
    }

    override fun clear() = run {
        it.clear()
        true
    }

    /** Runs [block], which says whether anything changed, off the main thread, in order. */
    private fun run(block: (HomeRowsStore) -> Boolean) = executor.execute {
        try {
            if (block(HomeRowsFiles.store(context))) context.contentResolver.notifyChange(HomeRowsFiles.rowsUri(context), null)
        } catch (e: Exception) {
            Log.w(TAG, e) { "home rows update failed" }
        }
    }

    private companion object {
        const val TAG = "HomeRows"
    }
}
