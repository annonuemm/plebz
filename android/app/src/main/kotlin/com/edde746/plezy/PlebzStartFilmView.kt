package com.edde746.plezy

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import com.edde746.plezy.log.Log
import com.edde746.plezy.ui.app.PlebzIntroFilm
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Plebz: plays the start intro's [film] (`res/raw/plebz_intro_*.mp4`) once, filling the view, in a TextureView so it can
 * fade into the app. It holds its last picture, the standing logo, until [release]. The films have no sound.
 */
@SuppressLint("ViewConstructor")
internal class PlebzStartFilmView(
    context: Context,
    private val film: PlebzIntroFilm,
    christmas: Boolean,
    private val onStarted: () -> Unit,
    private val onStanding: () -> Unit,
    private val onFailed: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var started = false

    init {
        surfaceTextureListener = this
        // Prepared while the surface is still on its way.
        val made = MediaPlayer()
        player = made
        try {
            context.resources.openRawResourceFd(resource(film, christmas)).use { made.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            made.setOnPreparedListener {
                prepared = true
                startWhenReady()
            }
            made.setOnCompletionListener { onStanding() }
            made.setOnErrorListener { _, what, extra ->
                Log.w(TAG) { "The start film failed ($what, $extra)" }
                onFailed()
                true
            }
            made.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG) { "The start film can't play: ${e::class.simpleName}" }
            post { onFailed() }
        }
    }

    private fun startWhenReady() {
        val player = player ?: return
        val surface = surface ?: return
        if (!prepared) return
        runCatching {
            player.setSurface(surface)
            player.start()
        }.onFailure { onFailed() }
    }

    /** The app left the screen: the film stops and counts as seen. */
    fun leave() {
        val player = player ?: return
        runCatching { if (player.isPlaying) player.pause() }
        onStanding()
    }

    /** Frees the player, off the main thread: a codec takes its time to close. */
    fun release() {
        val player = player ?: return
        this.player = null
        val surface = surface
        this.surface = null
        player.setOnPreparedListener(null)
        player.setOnCompletionListener(null)
        player.setOnErrorListener(null)
        thread(name = "plebz-start-film-release") {
            runCatching { player.release() }
            surface?.release()
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        fill(width, height)
        surface = Surface(texture)
        startWhenReady()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = fill(width, height)

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean = true

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (started) return
        started = true
        onStarted()
    }

    /** Fills [width] x [height] with the film, what juts out cut off evenly: a TextureView stretches it otherwise. */
    private fun fill(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val scale = max(width / film.width.toFloat(), height / film.height.toFloat())
        setTransform(Matrix().apply { setScale(film.width * scale / width, film.height * scale / height, width / 2f, height / 2f) })
    }

    private companion object {
        const val TAG = "StartFilm"

        fun resource(film: PlebzIntroFilm, christmas: Boolean): Int = when (film) {
            PlebzIntroFilm.WIDE -> if (christmas) R.raw.plebz_intro_christmas_wide else R.raw.plebz_intro_wide
            PlebzIntroFilm.TABLET_WIDE -> if (christmas) R.raw.plebz_intro_christmas_tablet_wide else R.raw.plebz_intro_tablet_wide
            PlebzIntroFilm.TABLET_TALL -> if (christmas) R.raw.plebz_intro_christmas_tablet_tall else R.raw.plebz_intro_tablet_tall
            PlebzIntroFilm.TALL -> if (christmas) R.raw.plebz_intro_christmas_tall else R.raw.plebz_intro_tall
        }
    }
}
