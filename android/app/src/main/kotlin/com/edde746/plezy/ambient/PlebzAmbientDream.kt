package com.edde746.plezy.ambient

import android.content.Intent
import android.net.Uri
import android.service.dreams.DreamService
import android.view.KeyEvent
import com.edde746.plezy.PlebzArrivalPicture
import com.edde746.plezy.PlezyActivity
import com.edde746.plezy.PlezyApplication
import com.edde746.plezy.saver.SaverOptions
import com.edde746.plezy.saver.SaverStage
import com.edde746.plezy.strings.InterfaceLocale

/**
 * Plebz: the screensaver in Android's own place for one, where the device lets the viewer choose it. It reads what the
 * app last wrote, so it also comes while the app is not running.
 *
 * Keep this name and package: Android stores the chosen screensaver by them, and they are Plebz 2.x's, so the choice
 * survives the move to this app.
 */
class PlebzAmbientDream : DreamService(), SaverStage.Host {
    private var stage: SaverStage? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        isScreenBright = true
        val options = SaverOptions.read(this)
        if (app()?.runningApp == null) options.language?.let(InterfaceLocale::show)
        stage = SaverStage(this, options, this).also(::setContentView)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        stage?.start(app()?.runningApp?.saverPaused(), null)
        stage?.requestFocus()
    }

    override fun onDreamingStopped() {
        stage?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        stage?.stop()
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = stage?.onKey(event) == true || super.dispatchKeyEvent(event)

    override fun open(link: String, picture: String?) = startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(link)).setClass(this, PlezyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
            picture?.let { putExtra(PlebzArrivalPicture.EXTRA, PlebzArrivalPicture.address(this@PlebzAmbientDream, it)) }
        },
    )

    /** The app takes the play only once its screen is back in front. */
    override fun resume() {
        val app = app()?.runningApp ?: return
        window?.decorView?.postDelayed({ app.saverResume() }, 700)
    }

    override fun ended() = finish()

    override fun setBright(bright: Boolean) {
        isScreenBright = bright
    }

    private fun app(): PlezyApplication? = application as? PlezyApplication
}
