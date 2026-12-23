package com.edde746.plezy.presentation.onboarding

import com.edde746.plezy.profiles.Profile
import com.edde746.plezy.profiles.ProfileServices
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * A 4-digit PIN the app is asking for: [title] (the profile's name, or Set PIN / Confirm PIN) and [error] (the last
 * one was wrong). The UIs draw it as a dialog over everything (a hidden field on phones, a keypad on TV and desktop)
 * and answer with [PinPrompter.submit] or [PinPrompter.cancel]. Plebz: [locked]: too many wrong ones, [error] counts
 * the wait down and no digit counts.
 */
data class PinRequest(val title: String, val error: String?, val id: Int, val locked: Boolean = false)

/**
 * Asks for PINs one at a time ([request]); a new ask cancels the one shown. Plebz: after [TRIES] wrong PINs for a
 * profile its next ask waits, longer each time ([WAITS]); [FORGET] after the last wrong one, or once a PIN was
 * [accepted], the count starts over. Main thread only.
 */
class PinPrompter(private val time: TimeSource = TimeSource.Monotonic) {
    private class Wrong(var last: TimeMark, var count: Int = 0, var waits: Int = 0, var until: TimeMark? = null)

    private val wrong = HashMap<String, Wrong>()
    private val mutableRequest = MutableStateFlow<PinRequest?>(null)
    private var answer: CompletableDeferred<String?>? = null
    private var next = 0

    val request: StateFlow<PinRequest?> = mutableRequest.asStateFlow()

    /** [profile]'s PIN; [incorrectPin]: the last one was wrong. Null when cancelled. */
    suspend fun ask(profile: Profile, incorrectPin: Boolean): String? {
        if (incorrectPin) rejected(profile)
        return ask(profile.displayName, if (incorrectPin) T.profiles.incorrectPinTryAgain else null, wrong[profile.id]?.until)
    }

    /** Plebz: a PIN given for [profile] was wrong; [ask] with `incorrectPin` says so itself. */
    fun rejected(profile: Profile) {
        val now = time.markNow()
        val tries = wrong[profile.id]?.takeIf { it.last.elapsedNow() < FORGET } ?: Wrong(now).also { wrong[profile.id] = it }
        tries.last = now
        if (++tries.count < TRIES) return
        tries.count = 0
        tries.until = now + WAITS[tries.waits.coerceAtMost(WAITS.lastIndex)]
        tries.waits++
    }

    /** Plebz: [profile]'s PIN was right: earlier wrong ones no longer count. */
    fun accepted(profile: Profile) {
        wrong.remove(profile.id)
    }

    /** A new PIN, typed twice: null when cancelled or when the two differ ([mismatch] says so). */
    suspend fun askNew(mismatch: () -> Unit): String? {
        val pin = ask(T.profiles.setPinTitle, null) ?: return null
        val again = ask(T.profiles.confirmPinTitle, null) ?: return null
        if (pin != again) {
            mismatch()
            return null
        }
        return pin
    }

    suspend fun ask(title: String, error: String?): String? = ask(title, error, null)

    private suspend fun ask(title: String, error: String?, until: TimeMark?): String? {
        answer?.complete(null)
        val pending = CompletableDeferred<String?>()
        answer = pending
        mutableRequest.value = PinRequest(title, error, ++next)
        try {
            if (until != null) countDown(pending, until)
            return pending.await()
        } finally {
            if (answer === pending) {
                answer = null
                mutableRequest.value = null
            }
        }
    }

    /** Plebz: shows the wait [until] over and leaves an empty pad after it; [pending] cancelled meanwhile ends it. */
    private suspend fun countDown(pending: CompletableDeferred<String?>, until: TimeMark) {
        val shown = mutableRequest.value ?: return
        while (!until.hasPassedNow()) {
            val left = -until.elapsedNow()
            val seconds = left.inWholeSeconds + if (left.inWholeMilliseconds % 1000 > 0) 1 else 0
            mutableRequest.value = shown.copy(
                error = T.profiles.tooManyPins(time = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"),
                locked = true,
            )
            withTimeoutOrNull(left - (seconds - 1).seconds) { pending.await() }
            if (pending.isCompleted) return
        }
        mutableRequest.value = shown.copy(error = null)
    }

    /** Answers the request shown with [pin] (4 digits); not while it is [PinRequest.locked]. */
    fun submit(pin: String) {
        if (mutableRequest.value?.locked == true) return
        answer?.complete(pin)
    }

    fun cancel() {
        answer?.complete(null)
    }

    private companion object {
        const val TRIES = 5
        val WAITS = listOf(30.seconds, 1.minutes, 5.minutes)
        val FORGET = 15.minutes
    }
}

/**
 * Whether a screen's "Switching profile…" shows: its own switch is [running], past its PIN ([ProfileServices.switching]),
 * and no PIN is being asked (a bind may ask one), so it never covers the keypad.
 */
fun profileSwitchBusy(running: Flow<Boolean>, profiles: ProfileServices, pins: PinPrompter): Flow<Boolean> =
    combine(running, profiles.switching, pins.request) { running, switching, asked -> running && switching && asked == null }
