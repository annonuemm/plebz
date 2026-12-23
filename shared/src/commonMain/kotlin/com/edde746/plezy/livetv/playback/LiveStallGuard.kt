package com.edde746.plezy.livetv.playback

// Plebz: Live TV stall guard + reopen budget.
// Ported from Plebz 2.x's lib/services/live_stall_guard.dart.

import dev.edde746.mpv.engine.EngineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Caps automatic stall reopens in a rolling window so a broken channel never loops forever (Plebz).
 * Reset on every manual zap or manual retry.
 */
class LiveStallReopenBudget(
    private val maxReopens: Int = DEFAULT_MAX_REOPENS,
    private val window: Duration = DEFAULT_WINDOW,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val recent = ArrayDeque<TimeMark>()

    /** True when another automatic reopen is allowed now (and consumes one slot); false when the budget is spent. */
    fun tryTake(): Boolean {
        val now = timeSource.markNow()
        while (recent.isNotEmpty() && recent.first().elapsedNow() >= window) {
            recent.removeFirst()
        }
        if (recent.size >= maxReopens) return false
        recent.addLast(now)
        return true
    }

    fun reset() {
        recent.clear()
    }

    companion object {
        const val DEFAULT_MAX_REOPENS = 3
        val DEFAULT_WINDOW: Duration = 90.seconds
    }
}

/**
 * Watches a live mpv stream for a frozen playhead or unexpected end and calls [onStall] instead of waiting out mpv's
 * 60-second network timeout (Plebz).
 *
 * - Before the stream ever moves: fires after [startLimit] + lead (20s + Live-Puffer).
 * - Once playing: resets whenever position advances; fires after [stallLimit] + lead (10s + Live-Puffer) with no progress.
 * - On EOF while unpaused: fires after [endLimit] (3s) so a dropped feed recovers rapidly.
 * - While paused: timer is suspended so a viewer pausing never triggers recovery.
 */
class LiveStallGuard(
    private val scope: CoroutineScope,
    private val startLimit: Duration = DEFAULT_START_LIMIT,
    private val stallLimit: Duration = DEFAULT_STALL_LIMIT,
    private val endLimit: Duration = DEFAULT_END_LIMIT,
) {
    private var armed = false
    private var activeLoadId = 0L
    private var lead: Duration = Duration.ZERO
    private var started = false
    private var paused = false
    private var lastPositionSeconds = Double.NaN
    private var lastRestarts = 0
    private var onStall: ((String) -> Unit)? = null
    private var timer: Job? = null

    val isArmed: Boolean get() = armed

    /** Arms the guard for a live stream open ([loadId]); cancels any prior watch. */
    fun arm(loadId: Long, lead: Duration = Duration.ZERO, onStall: (reason: String) -> Unit) {
        disarm()
        this.armed = true
        this.activeLoadId = loadId
        this.lead = lead
        this.started = false
        this.paused = false
        this.lastPositionSeconds = Double.NaN
        this.lastRestarts = 0
        this.onStall = onStall
        schedule(startLimit + lead, "never started after ${(startLimit + lead).inWholeSeconds}s")
    }

    fun onState(state: EngineState) {
        if (!armed || state.loadId != activeLoadId) return
        if (state.error != null) {
            disarm()
            return
        }
        val nowPaused = state.paused
        if (nowPaused) {
            paused = true
            timer?.cancel()
            timer = null
            return
        }
        val resumedFromPause = paused
        paused = false

        if (state.eof && started) {
            schedule(endLimit, "ended unexpectedly")
            return
        }

        val moved = !lastPositionSeconds.isNaN() && abs(state.positionSeconds - lastPositionSeconds) >= MIN_PROGRESS_SECONDS
        val newlyPlaying = state.loaded && state.playbackRestarts > lastRestarts && state.playbackRestarts > 0
        if (state.loaded) {
            lastPositionSeconds = state.positionSeconds
            lastRestarts = state.playbackRestarts
        }

        if (moved || newlyPlaying) {
            started = true
            schedule(stallLimit + lead, "stalled for ${(stallLimit + lead).inWholeSeconds}s")
        } else if (resumedFromPause) {
            val wait = (if (started) stallLimit else startLimit) + lead
            schedule(wait, if (started) "stalled after resume" else "never started after resume")
        }
    }

    fun disarm() {
        armed = false
        onStall = null
        timer?.cancel()
        timer = null
    }

    private fun schedule(wait: Duration, reason: String) {
        timer?.cancel()
        val callback = onStall ?: return
        val watchedLoad = activeLoadId
        timer = scope.launch {
            delay(wait)
            if (!armed || activeLoadId != watchedLoad || paused) return@launch
            disarm()
            callback(reason)
        }
    }

    companion object {
        val DEFAULT_START_LIMIT: Duration = 20.seconds
        val DEFAULT_STALL_LIMIT: Duration = 10.seconds
        val DEFAULT_END_LIMIT: Duration = 3.seconds
        private const val MIN_PROGRESS_SECONDS = 0.05
    }
}
