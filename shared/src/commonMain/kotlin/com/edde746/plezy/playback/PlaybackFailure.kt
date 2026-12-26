package com.edde746.plezy.playback

import com.edde746.plezy.backend.PlaybackFailureReason
import com.edde746.plezy.log.Redactor
import com.edde746.plezy.strings.T
import dev.edde746.mpv.engine.EngineError
import dev.edde746.mpv.engine.EngineErrorKind

/**
 * Why the current video can't play: what the playback session surfaces and the player store words. No variant holds a
 * URL: the session builds [Engine] errors with [withoutSecrets].
 */
sealed interface PlaybackFailure {
    /**
     * The error offers to play the item transcoded ([PlayerSession.forceTranscode]) instead of retrying it as it was:
     * a direct play on a server that transcodes on request, once per item.
     */
    val transcodeOffered: Boolean get() = false

    /**
     * The engine couldn't open or keep playing the video; [EngineError.httpStatus] when an HTTP answer said why.
     * [transcodeOffered] when it couldn't read or decode a direct play before its first frame.
     */
    data class Engine(val error: EngineError, override val transcodeOffered: Boolean = false) : PlaybackFailure

    /** The media server wouldn't start the playback ([PlaybackFailureReason]); [message] is the text the player shows. */
    data class Server(val reason: PlaybackFailureReason, val message: String) : PlaybackFailure

    /** The server answered HTTP 500 for the file (Plex: a bandwidth or transcode limit likely refused the session). */
    data class ServerLimit(override val transcodeOffered: Boolean) : PlaybackFailure

    /** Plebz: the server ended the session it streamed to (an admin's stop, paused too long); [reason] in its words. */
    data class StoppedByServer(val reason: String?) : PlaybackFailure
}

/** The failure as the player words it (its error card's message). */
internal val PlaybackFailure.displayText: String
    get() = when (this) {
        // The engine's own text is English (mpv's): it goes to the log, the player says what it means.
        is PlaybackFailure.Engine -> error.httpStatus?.let(::httpText) ?: when (error.kind) {
            EngineErrorKind.OPEN -> T.player.error.cantOpen
            EngineErrorKind.FORMAT -> T.player.error.unsupportedFormat
            EngineErrorKind.DECODE -> T.player.error.cantDecode
            EngineErrorKind.OTHER -> T.player.error.engineFailed
            EngineErrorKind.AUDIO_OUTPUT -> T.messages.audioOutputFailed
            EngineErrorKind.CUT_SHORT -> T.player.error.cutShort
        }
        is PlaybackFailure.Server -> message
        is PlaybackFailure.ServerLimit -> T.messages.serverLimitBody
        is PlaybackFailure.StoppedByServer -> stoppedByServerText(reason)
    }

/** Plebz: that the server ended the playback, with the admin's [reason] when it gave one. */
internal fun stoppedByServerText(reason: String?): String {
    val said = reason?.substringAfter(PLEX_ADMIN_STOP)?.trim()?.take(MAX_REASON)
    return if (said.isNullOrEmpty()) T.messages.serverStoppedBody else T.messages.serverStoppedReason(reason = said)
}

/** What Plex puts before the words an admin typed. */
private const val PLEX_ADMIN_STOP = "Admin terminated playback with reason:"
private const val MAX_REASON = 200

private fun httpText(status: Int): String = when (status) {
    403, 410 -> T.player.error.expired
    404 -> T.player.error.notFound
    else -> T.player.error.http(status.toString())
}

/**
 * The error with its message fit to keep in the session's state, which logs and reports print (the player shows its
 * [EngineError.kind] instead): URLs (stream links carry API keys) and key-shaped tokens are cut out ([Redactor]).
 */
internal fun EngineError.withoutSecrets(): EngineError {
    // Prose punctuation right after a URL stays: "Failed to open <url>: 403" keeps its colon.
    val text = URL.replace(message) { match -> match.value.substring(match.value.trimEnd { it in TRAILING_PUNCTUATION }.length) }
        .let(Redactor::redact)
        .replace(SPACE_BEFORE_PUNCTUATION, "$1")
        .replace(SPACES, " ")
        .trim()
        .trimStart(':', ',', ';', '.')
        .trimEnd(':', ',', ';')
        .trim()
    return copy(message = text)
}

// An apostrophe inside a URL is part of it (`Night's.Journey.mkv`), a closing one is not ([Redactor]'s rule). The
// second branch is a peer-to-peer link.
private val URL = Regex("""\b[A-Za-z][A-Za-z0-9+.\-]*://[^\s"<>]*|\bmagnet:\?[^\s"'<>]*""", RegexOption.IGNORE_CASE)
private const val TRAILING_PUNCTUATION = ").,;:!?]}'"
private val SPACE_BEFORE_PUNCTUATION = Regex("""\s+([:,;.!?])""")
private val SPACES = Regex("""\s{2,}""")
