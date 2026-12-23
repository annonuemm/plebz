package com.edde746.plezy.livetv.playback

// Plebz: Fast variant fallback guard and in-memory working-copy memory for merged IPTV channels.
// Ported from Plebz 2.x's lib/services/live_variant_fallback.dart.

import com.edde746.plezy.livetv.LiveTvPlaybackSession
import com.edde746.plezy.log.Log
import dev.edde746.mpv.engine.EngineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The copy after the one [session] plays, or null when it plays the last one or has only one. Forward-only: a run of
 * dead copies stops at the last one instead of looping forever.
 */
fun nextLiveVariant(session: LiveTvPlaybackSession): Int? {
    val next = session.variantIndex + 1
    return if (next < session.variantCount) next else null
}

/**
 * Copies found lately not to be the channel (Plebz).
 *
 * When a channel's first copy is dead or plays an off-air clip, the guard remembers the working copy for [KEEP_FOR]
 * (30 minutes) so reopening the same channel skips straight to the working copy. Memory-only; nothing is persisted.
 */
object LiveCopyMemory {
    val KEEP_FOR: Duration = 30.minutes

    private data class Entry(val index: Int, val at: Instant)

    private val entries = HashMap<String, Entry>()

    fun startIndexFor(key: String, count: Int, now: Instant = Clock.System.now()): Int {
        val entry = entries[key] ?: return 0
        if (now - entry.at > KEEP_FOR || entry.index !in 0 until count) {
            entries.remove(key)
            return 0
        }
        return entry.index
    }

    fun remember(key: String, index: Int, now: Instant = Clock.System.now()) {
        entries[key] = Entry(index, now)
    }

    fun forget(key: String) {
        entries.remove(key)
    }

    fun clear() {
        entries.clear()
    }
}

/**
 * Whether a live stream reporting [durationSeconds] and mpv's [fileFormat] is known immediately to be a provider's
 * finite "not on air" clip rather than a live feed. HLS (`hls`/`applehttp`) and transport streams (`mpegts`) report
 * their rolling window / bytes read so far as a short duration and are excluded; unknown formats are given the benefit
 * of the doubt (their EOF still tells).
 */
fun isOffAirClip(durationSeconds: Double, fileFormat: String?): Boolean {
    if (!durationSeconds.isFinite() || durationSeconds <= 0.0) return false
    if (durationSeconds > LiveVariantFallbackGuard.OFF_AIR_CLIP_LIMIT.inWholeSeconds.toDouble()) return false
    val format = fileFormat?.trim()?.lowercase()
    if (format.isNullOrEmpty()) return false
    return !format.contains("hls") && !format.contains("applehttp") && !format.contains("mpegts")
}

/**
 * Watches the open of a merged channel's copy and steps to the next copy when:
 * 1. No first frame arrives within [patience] + live buffer lead (5s + Live-Puffer),
 * 2. The opened stream reports a finite off-air clip shape ([isOffAirClip]), or
 * 3. The stream hits EOF within [OFF_AIR_CLIP_LIMIT] (60s) of opening (reopened once if [onEndedOnce] is supplied to
 *    distinguish a dropped feed from a looping off-air clip; moved past immediately if it ends again within
 *    [REPEAT_END_WINDOW]).
 */
class LiveVariantFallbackGuard(
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val patience: Duration = DEFAULT_PATIENCE,
) {
    private data class LastEnd(val copyKey: String, val at: Instant)

    private class Watch(
        val since: Instant,
        val loadId: Long,
        val session: LiveTvPlaybackSession,
        val next: Int,
        val onMoveToVariant: (Int) -> Unit,
        val onEndedOnce: (() -> Unit)?,
    ) {
        var started = false
        var framed = false
        var timer: Job? = null
    }

    private var watch: Watch? = null
    private var lastEnd: LastEnd? = null

    val isWatching: Boolean get() = watch != null

    fun arm(
        session: LiveTvPlaybackSession,
        loadId: Long,
        lead: Duration = Duration.ZERO,
        onMoveToVariant: (Int) -> Unit,
        onEndedOnce: (() -> Unit)? = null,
    ) {
        disarm()
        val next = nextLiveVariant(session) ?: return
        val startedAt = clock.now()
        val w = Watch(startedAt, loadId, session, next, onMoveToVariant, onEndedOnce)
        watch = w
        val wait = patience + lead
        w.timer = scope.launch {
            delay(wait)
            if (watch !== w || w.framed) return@launch
            moveOn(w, "showed no picture after ${wait.inWholeSeconds}s")
        }
    }

    fun onState(state: EngineState) {
        val w = watch ?: return
        if (state.loadId != w.loadId) return
        if (state.error != null) {
            release(w)
            return
        }
        if (state.loaded) {
            w.started = true
            if (isOffAirClip(state.durationSeconds, state.fileFormat)) {
                moveOn(
                    w,
                    "is a ${(state.durationSeconds * 1000).toLong()} ms clip (format ${state.fileFormat}), not a live stream",
                )
                return
            }
        }
        if (state.eof && w.started) {
            onEnded(w)
            return
        }
        if (!w.framed && state.loaded && state.playbackRestarts > 0) {
            settleAfterFrame(w)
        }
    }

    fun disarm() {
        watch?.let(::release)
    }

    fun resetRepeatMemory() {
        lastEnd = null
    }

    private fun settleAfterFrame(w: Watch) {
        w.framed = true
        w.timer?.cancel()
        val elapsed = clock.now() - w.since
        val left = OFF_AIR_CLIP_LIMIT - elapsed
        w.timer = scope.launch {
            if (left > Duration.ZERO) delay(left)
            if (watch === w) release(w)
        }
    }

    private fun onEnded(w: Watch) {
        if (watch !== w) return
        val now = clock.now()
        val age = now - w.since
        if (age > OFF_AIR_CLIP_LIMIT) {
            release(w)
            return
        }
        val copy = copyKey(w)
        val previous = lastEnd
        val endedJustBefore = previous != null && previous.copyKey == copy && now - previous.at <= REPEAT_END_WINDOW
        val reopen = w.onEndedOnce
        if (reopen == null || endedJustBefore) {
            lastEnd = null
            moveOn(w, "ended ${age.inWholeSeconds}s after open${if (endedJustBefore) " again" else ""} — off-air clip")
            return
        }
        lastEnd = LastEnd(copy, now)
        release(w)
        Log.i(TAG) { "Live TV: ${copyLabel(w)} ended ${age.inWholeSeconds}s after open — reopening once" }
        reopen()
    }

    private fun moveOn(w: Watch, reason: String) {
        if (watch !== w) return
        release(w)
        Log.i(TAG) { "Live TV: ${copyLabel(w)} $reason — trying copy ${w.next + 1}" }
        w.session.copyMemoryKey?.let { key -> LiveCopyMemory.remember(key, w.next, clock.now()) }
        w.onMoveToVariant(w.next)
    }

    private fun release(w: Watch) {
        if (watch === w) watch = null
        w.timer?.cancel()
        w.timer = null
    }

    private fun copyKey(w: Watch): String =
        "${w.session.copyMemoryKey ?: w.session.hashCode()}#${w.session.variantIndex}"

    private fun copyLabel(w: Watch): String =
        "copy ${w.session.variantIndex + 1} of ${w.session.variantCount}"

    companion object {
        private const val TAG = "LiveVariantFallback"
        val DEFAULT_PATIENCE: Duration = 5.seconds
        val OFF_AIR_CLIP_LIMIT: Duration = 60.seconds
        val REPEAT_END_WINDOW: Duration = 90.seconds
    }
}
