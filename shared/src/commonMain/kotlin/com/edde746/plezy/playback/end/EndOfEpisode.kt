package com.edde746.plezy.playback.end

import com.edde746.plezy.format.formatDurationTextual
import com.edde746.plezy.strings.T
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Plebz: what the end of an episode shows (Plebz 2.x's "Am Ende einer Folge"). The stored names are 2.x's, so a 2.x
 * settings file brings the choice along.
 */
@Serializable
enum class EndOfEpisodeStyle {
    /** The "Up next" panel at the right edge: the next episode's still, names and summary, from the credits or 97 %. */
    @SerialName("upNextPanel")
    UP_NEXT_PANEL,

    /** The end card: the picture shrinks into a box, the next episode (or a similar title) beside it. */
    @SerialName("endCard")
    END_CARD,

    /** Plezy's own button in the corner. */
    @SerialName("plezyPrompt")
    PLEZY_PROMPT,
}

/** Plebz: where the end of an episode starts showing, as Plebz 2.x has it (`up_next_trigger.dart`). */
object EndOfEpisode {
    /** Without a credits marker the panel comes up at this share of the runtime. */
    const val PANEL_FRACTION = 0.97

    /** Without a credits marker the end card opens by itself at this share: 97 % is often still the story. */
    const val END_CARD_FRACTION = 0.98

    /** Shorter files (trailers, extras) get no panel. */
    const val MIN_RUNTIME_SECONDS = 300.0

    /** From here a film or a series' last episode looks for a similar title for the end card. */
    const val SUGGEST_FROM_FRACTION = 0.8

    /** The shares of the runtime from which Back opens the end card ("Endkarte per Zurück ab"). */
    val BACK_FROM_CHOICES = listOf(90, 93, 95, 97)

    /** How long a second Back may take to leave the player instead (2.x: 2.5 s). */
    const val BACK_AGAIN_MILLIS = 2_500L

    /** Near the end with the end card, one Back waits this long for a second that leaves the player at once. */
    const val END_CARD_BACK_WAIT_MILLIS = 450L

    /**
     * Where the panel comes up: the credits' start when there is one, else [PANEL_FRACTION] of [duration]; null for a
     * file shorter than [MIN_RUNTIME_SECONDS].
     */
    fun panelStart(duration: Double, credits: Double?): Double? = when {
        duration < MIN_RUNTIME_SECONDS -> null
        credits != null -> credits
        else -> duration * PANEL_FRACTION
    }

    /** Where the end card opens by itself: the credits' start when there is one, else [END_CARD_FRACTION] of [duration]. */
    fun endCardStart(duration: Double, credits: Double?): Double? = when {
        duration <= 0 -> null
        credits != null -> credits
        else -> duration * END_CARD_FRACTION
    }

    /** Back opens the end card at [position]: from [backFromPercent] % of [duration] on. */
    fun backOpensEndCard(position: Double, duration: Double, backFromPercent: Int): Boolean =
        duration > 0 && position >= duration * backFromPercent / 100.0

    /**
     * The title the end card suggests from [hubs] (a film's or a series' related rows) when nothing follows: rows whose
     * id or identifier names "similar" first, only titles of [kind] (a series for an episode, a film for a film) and not
     * [exclude] itself, the first unwatched one, else the first (Plebz 2.x `pickEndCardSuggestion`).
     */
    fun pickSuggestion(hubs: List<MediaHub>, kind: MediaKind, exclude: String): MediaItem? {
        val ordered = hubs.sortedByDescending { hub -> listOf(hub.id, hub.identifier.orEmpty()).any { "similar" in it.lowercase() } }
        val items = ordered.flatMap { it.items }.filter { it.kind == kind && it.id != exclude }.distinctBy { it.id }
        return items.firstOrNull { !it.isWatched } ?: items.firstOrNull()
    }

    /** The facts line under a title: "Staffel 1, Folge 2 · 42 Min. · 2024", whatever of it [item] has. */
    fun facts(item: MediaItem): String? = listOfNotNull(
        if (item.kind == MediaKind.EPISODE && item.parentIndex != null && item.index != null) {
            T.plebzPlayer.seasonEpisode(item.parentIndex.toString(), item.index.toString())
        } else {
            null
        },
        item.durationMs?.takeIf { it > 0 }?.let { formatDurationTextual(it) },
        item.year?.toString(),
    ).joinToString(" · ").takeIf { it.isNotEmpty() }
}
