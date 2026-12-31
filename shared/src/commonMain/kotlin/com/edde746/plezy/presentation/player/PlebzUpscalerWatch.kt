package com.edde746.plezy.presentation.player

import dev.edde746.mpv.engine.ShaderPreset
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Plebz: tells from the video output's dropped frames whether the device keeps up with the running shader (the user,
 * 2026-12-31: a TV box takes 200 ms a frame for Anime4K at 720p). After [SETTLE] of undisturbed playback (the shader
 * compiles, the output is rebuilt) it judges windows of [WINDOW]; one with [TOO_MANY] of its frames dropped is too slow,
 * [GOOD_WINDOWS] without are the end of it: the load is the same for every frame.
 */
internal class PlebzUpscalerWatch {
    private var from: Duration? = null
    private var settled = false
    private var droppedFrom = 0L
    private var good = 0

    /** The share of frames the last window lost, for the log. */
    var lastShare: Double? = null
        private set

    /** It has seen enough: the device keeps up. */
    val done: Boolean get() = good >= GOOD_WINDOWS

    /** Playback was disturbed (a pause, a seek, buffering): what was counted so far says nothing. */
    fun disturb() {
        from = null
        settled = false
    }

    /**
     * A reading at [now] of [dropped] frames in all, of a video of [fps] on a display of [refreshRate] (which drops what
     * it can't show, with a shader or without). True when the device doesn't keep up.
     */
    fun tooSlow(now: Duration, dropped: Long, fps: Double, refreshRate: Double?): Boolean {
        val start = from
        // The count starts over with a new output.
        if (start == null || dropped < droppedFrom) {
            begin(now, dropped)
            settled = false
            return false
        }
        val elapsed = now - start
        if (elapsed < if (settled) WINDOW else SETTLE) return false
        if (!settled) {
            settled = true
            begin(now, dropped)
            return false
        }
        val seconds = elapsed.inWholeMilliseconds / 1000.0
        val unshown = refreshRate?.takeIf { it > 0 }?.let { max(0.0, fps - it) } ?: 0.0
        val lost = (dropped - droppedFrom) - unshown * seconds
        begin(now, dropped)
        lastShare = lost / (fps * seconds)
        if (lost >= fps * seconds * TOO_MANY) return true
        good++
        return false
    }

    private fun begin(now: Duration, dropped: Long) {
        from = now
        droppedFrom = dropped
    }

    companion object {
        val SETTLE = 4.seconds
        val WINDOW = 5.seconds
        const val GOOD_WINDOWS = 3
        const val TOO_MANY = 0.1
    }
}

/** Plebz: a video's size in pixels, turned as it shows, and its frame rate where known. */
internal data class PlebzVideoSize(val width: Int, val height: Int, val fps: Double?) {
    /** Pixels a second: what a shader has to work through. */
    val load: Double get() = width.toDouble() * height * (fps ?: FALLBACK_FPS)

    /**
     * Fitted into a [window] (its two sides) the picture is hardly enlarged: an upscaler has nothing to do, and one on
     * Android's GPU output draws a 4K film at the window's 1080p.
     */
    fun fills(window: Pair<Int, Int>): Boolean {
        if (width <= 0 || height <= 0 || window.first <= 0 || window.second <= 0) return false
        // A player holds landscape for a wide picture, whatever the window was before.
        val long = max(window.first, window.second)
        val short = min(window.first, window.second)
        val scale = if (width >= height) min(long.toDouble() / width, short.toDouble() / height) else min(short.toDouble() / width, long.toDouble() / height)
        return scale <= HARDLY
    }

    private companion object {
        const val FALLBACK_FPS = 24.0
        const val HARDLY = 1.02
    }
}

/**
 * Plebz: which presets this device was too slow for, and from which load on, until the app ends: the next film doesn't
 * stutter first. Nothing is stored, so an update that makes a shader faster gets its chance.
 */
class PlebzUpscalerLimits {
    private val tooSlowFrom = mutableMapOf<String, Double>()

    /** The last player's window ([PlayerStore.onWindowSize]): the next one, a preview too, knows it from its start. */
    internal var window: Pair<Int, Int>? = null

    internal fun note(preset: ShaderPreset, size: PlebzVideoSize) {
        tooSlowFrom[preset.id] = min(size.load, tooSlowFrom[preset.id] ?: Double.MAX_VALUE)
    }

    private companion object {
        /** 23.976 and 24 fps are one load. */
        const val SAME = 0.95
    }

    internal fun tooSlow(preset: ShaderPreset, size: PlebzVideoSize): Boolean = tooSlowFrom[preset.id]?.let { size.load >= it * SAME } == true
}
