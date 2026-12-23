package com.edde746.plezy.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.util.lerp

/**
 * Plebz: the video plane's way between the guide's preview box and full screen ([PlebzVideoPlane]). [at] is where the
 * picture lies on the way, [corner] how round its corners are (1 in the box, 0 in full screen).
 *
 * The time runs with the frames, not with the clock: a frame that took longer counts for [LONGEST_STEP] at most. The
 * first frames of a change are the heaviest on a box (the player's controls come or go), and counted whole they took the
 * first third of the way at once (measured 2026-12-23).
 */
@Stable
internal class PlebzPlaneGlide(at: Rect, toBox: Boolean) {
    var at by mutableStateOf(at)
        private set
    var corner by mutableFloatStateOf(if (toBox) 1f else 0f)
        private set

    /** On its way; false as soon as it has arrived. */
    var moving by mutableStateOf(false)
        private set

    /** The end it rests at or goes to: the box, else full screen. */
    var toBox by mutableStateOf(toBox)
        private set

    private var from = at
    private var fromCorner = corner
    private var passed = 0f

    /**
     * Whether the picture is under way once the plane should be [previewing]: from the very composition that says so,
     * before [begin] ran. Asked only [moving], the picture showed one frame at its goal before it set out.
     */
    fun movingTo(previewing: Boolean): Boolean = moving || previewing != toBox

    /** Sets out for the box ([previewing]) or full screen from where the picture lies now, also in mid-way. */
    fun begin(previewing: Boolean) {
        if (previewing == toBox) return
        toBox = previewing
        from = at
        fromCorner = corner
        passed = 0f
        moving = true
    }

    /** One frame of [millis] on the way to [target]; true once there. */
    fun step(target: Rect, millis: Float): Boolean {
        passed += millis.coerceIn(0f, LONGEST_STEP)
        val done = passed >= PLANE_MILLIS
        val way = if (done) 1f else FastOutSlowInEasing.transform(passed / PLANE_MILLIS)
        at = if (done) target else lerp(from, target, way)
        corner = lerp(fromCorner, if (toBox) 1f else 0f, way)
        if (done) moving = false
        return done
    }

    /** There at once; true, as [step] says it. */
    fun finish(target: Rect): Boolean {
        passed = PLANE_MILLIS
        return step(target, 0f)
    }

    /** At rest the picture lies at [target] at once. */
    fun rest(target: Rect) {
        if (!moving) at = target
    }

    companion object {
        const val PLANE_MILLIS = 280f

        /** Two refreshes at 60 Hz. */
        const val LONGEST_STEP = 34f
    }
}
