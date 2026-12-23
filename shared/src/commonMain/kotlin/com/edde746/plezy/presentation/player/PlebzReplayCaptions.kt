package com.edde746.plezy.presentation.player

import com.edde746.plezy.playback.tracks.TrackSelector
import dev.edde746.mpv.engine.Track
import dev.edde746.mpv.engine.TrackKind

/**
 * Plebz: captions after a skip back (Plebz 2.x "Untertitel beim Zurückspringen"): a skip of [MIN_BACK_SECONDS] to
 * [MAX_BACK_SECONDS] back shows subtitles until the playback is [CLOSE_PAST_SECONDS] past where it skipped from. Further
 * skips back within [MAX_BACK_SECONDS] of that point keep it open.
 */
internal object ReplayCaptions {
    const val MIN_BACK_SECONDS = 2.0
    const val MAX_BACK_SECONDS = 30.0
    const val CLOSE_PAST_SECONDS = 2.0

    /** A skip from [from] to [to] opens the window. */
    fun opens(from: Double, to: Double): Boolean = (from - to) in MIN_BACK_SECONDS..MAX_BACK_SECONDS

    /**
     * The subtitle track to borrow for it: one in [language], never forced-only or commentary, the default first; null
     * where there is none (never another language).
     */
    fun pickTrack(tracks: List<Track>, language: String?): Track? = tracks
        .filter { it.kind == TrackKind.SUBTITLE && !it.forced && !commentary(it) && TrackSelector.languageMatches(it.language, language) }
        .sortedByDescending { it.isDefault }
        .firstOrNull()

    private fun commentary(track: Track): Boolean {
        val title = track.title?.lowercase().orEmpty()
        return "commentary" in title || "kommentar" in title
    }
}
