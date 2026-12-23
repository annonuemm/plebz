package com.edde746.plezy.saver

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.PointF
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import com.edde746.plezy.data.whileDataReads
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.launcher.saver.PlebzSaver
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.strings.InterfaceLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Plebz: the screensaver over the app itself, for the many TV boxes that offer no choice of one: after the viewer's
 * minutes without a key it opens in a window of its own above [activity]'s, so the app underneath neither draws nor
 * hears its keys. While it is on, the device's own screensaver does not come first ([keepAwake]); after [RELEASE_MS]
 * without a key the device may sleep as it likes.
 */
internal class InAppSaver(private val activity: Activity, private val app: () -> AppSession?, private val open: (String) -> Unit) : SaverStage.Host {
    private val main = Handler(Looper.getMainLooper())
    private var enabled = false
    private var minutes = 2
    private var options = SaverOptions()
    private var held = false
    private var front = false
    private var lastInput = SystemClock.uptimeMillis()
    private var dialog: Dialog? = null
    private var stage: SaverStage? = null
    private val due = Runnable(::whenDue)
    private val release = Runnable { keepAwake(false) }

    /** Follows the viewer's settings for as long as the activity lives. */
    fun follow(scope: CoroutineScope, settings: DeviceSettingsRepository) {
        scope.launch {
            combine(
                settings.observe(AppSettings.saver), settings.observe(AppSettings.saverMinutes),
                settings.observe(AppSettings.saverShows), settings.observe(AppSettings.saverNight), InterfaceLocale.tag,
            ) { on, after, shows, night, language -> Triple(on, after, SaverOptions(shows, night, language)) }.whileDataReads().collect { (on, after, chosen) ->
                enabled = on
                minutes = after
                if (options != chosen) {
                    options = chosen
                    chosen.write(activity)
                }
                schedule()
            }
        }
    }

    /** A video plays or a reminder asks: none now, and one on screen makes way. */
    fun setHeld(held: Boolean) {
        if (this.held == held) return
        this.held = held
        if (held) stage?.leave()
        onInput()
    }

    fun onInput() {
        lastInput = SystemClock.uptimeMillis()
        schedule()
    }

    fun onFront(front: Boolean) {
        this.front = front
        lastInput = SystemClock.uptimeMillis()
        if (!front) close()
        schedule()
    }

    fun showNow() {
        main.post { if (front && !activity.isFinishing) show() }
    }

    private fun schedule() {
        main.removeCallbacks(due)
        main.removeCallbacks(release)
        val on = enabled && front && !held
        keepAwake(on)
        if (!on) return
        main.postDelayed(due, (minutes * 60_000L - (SystemClock.uptimeMillis() - lastInput)).coerceAtLeast(0))
        main.postDelayed(release, (RELEASE_MS - (SystemClock.uptimeMillis() - lastInput)).coerceAtLeast(0))
    }

    private fun whenDue() {
        if (!enabled || !front || held || dialog != null) return
        // Only over the signed-in app, and not over a window of someone else's (a system dialog, the keyboard).
        if (app() == null || !activity.hasWindowFocus()) {
            main.postDelayed(due, 60_000)
            return
        }
        show()
    }

    private fun show() {
        if (dialog != null) return
        val stage = SaverStage(activity, options, this)
        val start = focused()
        val window = object : Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean = stage.onKey(event) || super.dispatchKeyEvent(event)
        }
        window.setCancelable(false)
        window.window?.run {
            setWindowAnimations(0)
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        window.setContentView(stage, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        try {
            window.show()
        } catch (e: WindowManager.BadTokenException) {
            return
        }
        window.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog = window
        this.stage = stage
        stage.requestFocus()
        stage.start(app()?.saverPaused(), start)
    }

    /** The middle of what has the focus, where the dot sets out. */
    private fun focused(): PointF? {
        val view = activity.currentFocus ?: return null
        val rect = Rect()
        view.getFocusedRect(rect)
        (activity.window.decorView as? ViewGroup)?.runCatching { offsetDescendantRectToMyCoords(view, rect) } ?: return null
        val decor = activity.window.decorView
        if (rect.isEmpty || rect.width() > decor.width * 0.8f) return null
        return PointF(rect.exactCenterX(), rect.exactCenterY())
    }

    private fun close() {
        val shown = dialog ?: return
        dialog = null
        stage?.stop()
        stage = null
        if (!activity.isDestroyed) runCatching { shown.dismiss() }
    }

    private fun keepAwake(on: Boolean) {
        activity.window?.decorView?.keepScreenOn = on
    }

    override fun open(link: String, picture: String?) {
        // The page opens under the picture, which lets it have the keys already.
        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        open.invoke(link)
    }

    override fun resume() {
        app()?.saverResume()
    }

    override fun ended() {
        close()
        onInput()
    }

    override fun setBright(bright: Boolean) {
        val window = dialog?.window ?: return
        window.attributes = window.attributes.apply {
            screenBrightness = if (bright) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else NIGHT_BRIGHTNESS
        }
    }

    private companion object {
        const val RELEASE_MS = 3 * 3_600_000L
        const val NIGHT_BRIGHTNESS = 0.1f
    }
}

/** Plebz: the screensaver as the settings page reaches it. */
internal class AndroidSaver(private val activity: () -> com.edde746.plezy.PlezyActivity?, context: android.content.Context) : PlebzSaver {
    override fun showNow() {
        activity()?.saver?.showNow()
    }

    override val openDeviceSettings: (() -> Unit)? =
        Intent(Settings.ACTION_DREAM_SETTINGS).takeIf { it.resolveActivity(context.packageManager) != null }?.let { page ->
            { activity()?.runCatching { startActivity(page) } }
        }
}
