package com.edde746.plezy.presentation.onboarding

import com.edde746.plezy.backend.net.isPlainHttpOverInternet
import io.ktor.http.Url
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plebz: the question before a password or token goes out as plain HTTP across the internet (Plebz 2.x's
 * `confirmPlainHttpIfNeeded`). [allows] answers at once for HTTPS and for the home network; otherwise it shows [host]
 * (the screen asks "Unverschlüsselte Verbindung") and waits for [answer]. Used by the Jellyfin/Emby and Seerr connect
 * flows right after the probe found the server.
 */
class PlebzPlainHttpGate {
    private val asking = MutableStateFlow<String?>(null)
    private var pending: CompletableDeferred<Boolean>? = null

    /** The host the screen asks about, or null. */
    val host: StateFlow<String?> = asking.asStateFlow()

    suspend fun allows(url: String): Boolean {
        if (!isPlainHttpOverInternet(url)) return true
        val answer = CompletableDeferred<Boolean>()
        pending?.complete(false)
        pending = answer
        asking.value = runCatching { Url(url).host }.getOrNull() ?: url
        return try {
            answer.await()
        } finally {
            if (pending === answer) {
                pending = null
                asking.value = null
            }
        }
    }

    /** The person's answer: [connect] true for "Trotzdem verbinden". */
    fun answer(connect: Boolean) {
        pending?.complete(connect)
    }
}
