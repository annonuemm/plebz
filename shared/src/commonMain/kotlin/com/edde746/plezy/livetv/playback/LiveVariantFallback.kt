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
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The copy after the one [session] plays, the first after the last one, or null when it has only one. 2.x stopped at the
 * last copy; channels often fail for a moment only, so the copies go round (the user, 2026-12-28). [LiveCopyRounds]
 * paces that and ends it.
 */
fun nextLiveVariant(session: LiveTvPlaybackSession): Int? =
    if (session.variantCount > 1) (session.variantIndex + 1) % session.variantCount else null

/**
 * The rounds through a channel's copies since one last played for good ([reset]). The first copies follow each other at
 * once; from the third on, and more so before a new round, some time lies between two opens: a provider takes a burst of
 * them for abuse and refuses the viewer's address for minutes. After [ROUNDS] rounds without a copy that plays it is over.
 */
class LiveCopyRounds(private val timeSource: TimeSource = TimeSource.Monotonic) {
    /** What follows a failed copy: the next one after [wait]; [roundOver] when every copy failed since the last such. */
    data class Step(val wait: Duration, val roundOver: Boolean)

    private var failed = 0
    private var openedAt: TimeMark? = null

    /**
     * What a copy opened now gets for its first picture beyond the guard's patience: more with every round, or a channel
     * slow on every copy would be left each time just before it plays.
     */
    fun patience(count: Int): Duration = if (count > 0) PATIENCE_PER_ROUND * (failed / count) else Duration.ZERO

    /** A stream was opened: the time to the next open runs from here. */
    fun opened() {
        openedAt = timeSource.markNow()
    }

    fun reset() {
        failed = 0
    }

    /** One of [count] copies failed; null when that was the last round's last one. */
    fun onFailed(count: Int): Step? {
        failed++
        val roundOver = failed % count == 0
        val round = failed / count
        if (roundOver && round >= ROUNDS) return null
        val gap = when {
            roundOver -> ROUND_GAP * round
            failed <= AT_ONCE -> Duration.ZERO
            else -> COPY_GAP
        }
        val since = openedAt?.elapsedNow() ?: Duration.ZERO
        return Step((gap - since).coerceAtLeast(Duration.ZERO), roundOver)
    }

    companion object {
        const val ROUNDS = 3
        private const val AT_ONCE = 2
        val COPY_GAP: Duration = 4.seconds
        val ROUND_GAP: Duration = 10.seconds
        val PATIENCE_PER_ROUND: Duration = 5.seconds
    }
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
 * Watches the open of a merged channel's copy and reports it failed ([arm]'s onFailed) when:
 * 1. No first frame arrives within [patience] + live buffer lead (5s + Live-Puffer),
 * 2. The opened stream reports a finite off-air clip shape ([isOffAirClip]), or
 * 3. The stream hits EOF within [OFF_AIR_CLIP_LIMIT] (60s) of opening (reopened once if [onEndedOnce] is supplied to
 *    distinguish a dropped feed from a looping off-air clip; moved past immediately if it ends again within
 *    [REPEAT_END_WINDOW]).
 * A copy still playing [OFF_AIR_CLIP_LIMIT] after its open is the channel (onSettled).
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
        val onFailed: () -> Unit,
        val onEndedOnce: (() -> Unit)?,
        val onSettled: () -> Unit,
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
        onFailed: () -> Unit,
        onEndedOnce: (() -> Unit)? = null,
        onSettled: () -> Unit = {},
    ) {
        disarm()
        if (session.variantCount <= 1) return
        val startedAt = clock.now()
        val w = Watch(startedAt, loadId, session, onFailed, onEndedOnce, onSettled)
        watch = w
        val wait = patience + lead
        w.timer = scope.launch {
            delay(wait)
            if (watch !== w || w.framed) return@launch
            failed(w, "showed no picture after ${wait.inWholeSeconds}s")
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
                failed(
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
            if (watch !== w) return@launch
            release(w)
            w.onSettled()
        }
    }

    private fun onEnded(w: Watch) {
        if (watch !== w) return
        val now = clock.now()
        val age = now - w.since
        if (age > OFF_AIR_CLIP_LIMIT) {
            release(w)
            w.onSettled()
            return
        }
        val copy = copyKey(w)
        val previous = lastEnd
        val endedJustBefore = previous != null && previous.copyKey == copy && now - previous.at <= REPEAT_END_WINDOW
        val reopen = w.onEndedOnce
        if (reopen == null || endedJustBefore) {
            lastEnd = null
            failed(w, "ended ${age.inWholeSeconds}s after open${if (endedJustBefore) " again" else ""} — off-air clip")
            return
        }
        lastEnd = LastEnd(copy, now)
        release(w)
        Log.i(TAG) { "Live TV: ${copyLabel(w)} ended ${age.inWholeSeconds}s after open — reopening once" }
        reopen()
    }

    private fun failed(w: Watch, reason: String) {
        if (watch !== w) return
        release(w)
        Log.i(TAG) { "Live TV: ${copyLabel(w)} $reason" }
        w.onFailed()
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
