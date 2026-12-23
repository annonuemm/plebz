package com.edde746.plezy.trackerprogress

import com.edde746.plezy.model.ExternalIds
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/** A film as the profile's tracker knows it (Plebz, port of Plebz 2.x's tracker-led profiles). */
@Serializable
data class TrackedMovie(
    /** The tracker's own id, unique among its films. */
    val key: String,
    val ids: ExternalIds,
    /** When it was last watched (epoch ms); null for a film the tracker only lists. */
    val watchedAtMs: Long? = null,
) {
    val isWatched: Boolean get() = watchedAtMs != null
}

/** A series as the profile's tracker knows it: which episodes are watched, season by season, in the tracker's numbering. */
@Serializable
data class TrackedShow(
    val key: String,
    val ids: ExternalIds,
    /** Watched episode numbers by season number. */
    val watched: Map<Int, Set<Int>> = emptyMap(),
    val lastWatchedAtMs: Long? = null,
) {
    fun hasWatched(season: Int, episode: Int): Boolean = watched[season]?.contains(episode) == true

    fun watchedIn(season: Int): Int = watched[season]?.size ?: 0

    val watchedCount: Int get() = watched.values.sumOf { it.size }
}

/**
 * Where playback of a film or an episode was left, as the tracker keeps it. A share of the runtime, not a time: the
 * tracker doesn't know which file was played, so the item's own duration places it.
 */
@Serializable
data class TrackedPlayback(
    /** The tracker's id for this paused session. */
    val key: String,
    /** The film's ids, or the series' for an episode. */
    val ids: ExternalIds,
    /** 0–100. */
    val progress: Double,
    val pausedAtMs: Long,
    val season: Int? = null,
    val episode: Int? = null,
) {
    val isEpisode: Boolean get() = season != null && episode != null

    /** The resume position in [durationMs]. */
    fun positionIn(durationMs: Long): Long = (durationMs * progress.coerceIn(0.0, 100.0) / 100).roundToLong()
}

/**
 * Everything a profile's tracker says about what it watched. Tracker-neutral: Simkl fills it today. Looked up by the ids
 * a media server knows a title by (IMDb, TMDB, TVDB), since the tracker never sees the server's own ids.
 */
@Serializable
class TrackerWatchState(
    val movies: List<TrackedMovie> = emptyList(),
    val shows: List<TrackedShow> = emptyList(),
    val playback: List<TrackedPlayback> = emptyList(),
    /**
     * The tracker's own markers of the state this reflects (when what last changed, per kind), to ask for what changed
     * since; empty before the first sync.
     */
    val syncMarks: Map<String, String> = emptyMap(),
) {
    @kotlinx.serialization.Transient
    private val movieById: Map<String, TrackedMovie> = buildMap {
        for (movie in movies) for (id in idKeys(movie.ids)) if (id !in this) put(id, movie)
    }

    @kotlinx.serialization.Transient
    private val showById: Map<String, TrackedShow> = buildMap {
        for (show in shows) for (id in idKeys(show.ids)) if (id !in this) put(id, show)
    }

    @kotlinx.serialization.Transient
    private val playbackById: Map<String, TrackedPlayback> = buildMap {
        for (entry in playback) {
            for (id in idKeys(entry.ids)) {
                val slot = if (entry.isEpisode) "$id|${entry.season}|${entry.episode}" else id
                val kept = get(slot)
                // The latest pause wins when a session was left twice.
                if (kept == null || entry.pausedAtMs > kept.pausedAtMs) put(slot, entry)
            }
        }
    }

    fun movie(ids: ExternalIds): TrackedMovie? = first(movieById, idKeys(ids))

    fun show(ids: ExternalIds): TrackedShow? = first(showById, idKeys(ids))

    fun moviePlayback(ids: ExternalIds): TrackedPlayback? = first(playbackById, idKeys(ids))

    fun episodePlayback(showIds: ExternalIds, season: Int, episode: Int): TrackedPlayback? =
        first(playbackById, idKeys(showIds).map { "$it|$season|$episode" })

    /** The same state, asked for whole at the next sync: without the marks a tracker answers everything. */
    fun withoutSyncMarks(): TrackerWatchState = TrackerWatchState(movies, shows, playback)

    companion object {
        val EMPTY = TrackerWatchState()

        internal fun idKeys(ids: ExternalIds): List<String> = buildList {
            ids.imdb?.takeIf { it.isNotEmpty() }?.let { add("imdb:$it") }
            ids.tmdb?.takeIf { it > 0 }?.let { add("tmdb:$it") }
            ids.tvdb?.takeIf { it > 0 }?.let { add("tvdb:$it") }
        }

        private fun <T> first(index: Map<String, T>, keys: List<String>): T? = keys.firstNotNullOfOrNull { index[it] }
    }
}
