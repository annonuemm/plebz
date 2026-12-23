package com.edde746.plezy.livetv.playback

// Plebz: Live-Puffer (mpv live buffer) setting and property mapping.
// Ported from Plebz 2.x's lib/services/live_buffer.dart and lib/services/plebz_prefs.dart.

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * How much of a live channel mpv holds in hand before showing its first frame, and before playing on after running dry
 * (Plebz, "Live-Puffer").
 *
 * [OFF] is Plebz 2.x's default: play immediately at the first decoded frame (`cache-pause-initial=no`) and resume after
 * 1 second (`cache-pause-wait=1`) — avoiding upstream Plezy 3.0's hardcoded 6-second initial wait on every channel zap.
 * Higher choices bridge uneven IPTV feeds at the cost of slower zapping.
 */
@Serializable
enum class LiveBufferSize(val id: String, val lead: Duration) {
    @SerialName("off")
    OFF("off", Duration.ZERO),

    @SerialName("small")
    SMALL("small", 2.seconds),

    @SerialName("medium")
    MEDIUM("medium", 4.seconds),

    @SerialName("large")
    LARGE("large", 8.seconds);

    /** mpv properties applied to a live playback engine's startup config. */
    val mpvProperties: Map<String, String>
        get() = if (this == OFF) {
            mapOf("cache-pause-initial" to "no", "cache-pause-wait" to "1")
        } else {
            mapOf("cache-pause-initial" to "yes", "cache-pause-wait" to lead.inWholeSeconds.toString())
        }

    companion object {
        fun fromId(id: String): LiveBufferSize = entries.firstOrNull { it.id == id } ?: OFF
    }
}
