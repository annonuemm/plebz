package com.edde746.plezy

import com.edde746.plezy.log.Log
import dev.edde746.mpv.engine.android.MpvEngineEvents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Plebz: one engine's hold on the audio output, for [awaitFree]. The library releases an engine on that engine's own
 * thread and tells nobody when it is done; the thread ends with the release, so it is what a wait joins. Only a
 * bitstream's output ([passthrough]) is waited for: PCM outputs share the device.
 */
class AudioOutputRelease {
    @Volatile private var thread: Thread? = null

    /** The audio goes out undecoded, as last reported. */
    @Volatile var passthrough = false

    /** [events], and which thread the engine runs on. */
    fun following(events: MpvEngineEvents): MpvEngineEvents = object : MpvEngineEvents by events {
        override fun onStarted() {
            thread = Thread.currentThread()
            events.onStarted()
        }
    }

    /** The engine is about to go. */
    fun released() {
        if (passthrough) closing = thread
    }

    companion object {
        private const val TAG = "AudioOutput"

        /** The longest a new player waits: a decoder that hangs may never let go. */
        val LONGEST_WAIT: Duration = 2500.milliseconds

        @Volatile private var closing: Thread? = null

        /** Waits for the last released engine that sent a bitstream to end, [longest] at most. */
        suspend fun awaitFree(longest: Duration = LONGEST_WAIT) {
            val thread = closing ?: return
            if (thread.isAlive) {
                val began = TimeSource.Monotonic.markNow()
                runInterruptible(Dispatchers.IO) { thread.join(longest.inWholeMilliseconds) }
                Log.i(TAG) { "waited ${began.elapsedNow().inWholeMilliseconds} ms for the last player's output${if (thread.isAlive) ", still open" else ""}" }
            }
            if (closing === thread) closing = null
        }
    }
}
