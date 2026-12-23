package com.edde746.plezy.trackerprogress

import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlinx.serialization.Serializable

/** The ids a server's film or series is known by elsewhere; null when the server named none or wasn't asked yet. */
typealias ServerItemIds = (serverId: String, itemId: String) -> ExternalIds?

/** A change made in this app the tracker hasn't confirmed yet: marked watched or unwatched, or left at [offsetMs]. */
@Serializable
data class LocalWatchPatch(
    /** True or false for a mark; null for a playback position. */
    val watched: Boolean? = null,
    val offsetMs: Long? = null,
    val atMs: Long,
) {
    companion object {
        fun keyOf(serverId: String, itemId: String): String = "$serverId|$itemId"
    }
}

/** What a tracker-led profile lays over every server item ([PlebzProgressRouting]). */
fun interface WatchStateOverlay {
    fun apply(item: MediaItem): MediaItem
}

/**
 * Lays a tracker's watch state over what a server says (Plebz, port of Plebz 2.x's `tracker_watch_overlay.dart`).
 *
 * What the server said about watching is set aside whole (on a shared account it is someone else's) and replaced by
 * the tracker's: watched or not, where playback was left, how many episodes of a series or season are seen. A title the
 * tracker doesn't know is unwatched. Films and series are found by their ids ([idsOf]); a season or an episode by its
 * series' ids and its own season and episode numbers. Anything else (music, photos, clips) passes untouched.
 *
 * [patches] are this app's own changes the tracker hasn't echoed yet. They win over its state until it says something
 * newer about the same title, and a mark on a series or a season reaches its episodes.
 */
class TrackerWatchOverlay(
    private val state: TrackerWatchState,
    private val idsOf: ServerItemIds,
    private val patches: Map<String, LocalWatchPatch> = emptyMap(),
) : WatchStateOverlay {
    override fun apply(item: MediaItem): MediaItem {
        val serverId = item.serverId ?: return item
        fun ids(itemId: String?): ExternalIds? = if (itemId.isNullOrEmpty()) null else idsOf(serverId, itemId)

        // This device's own change stands until the tracker says something newer about the same title: a mark or
        // position made here never echoed (a scrobble refused, a sync missed) isn't lost after a few minutes.
        val patch = patchFor(item, serverId)
        if (patch != null && !trackerNewer(item, serverId, patch.atMs)) return patched(item, patch)

        return when (item.kind) {
            MediaKind.MOVIE -> {
                val movieIds = ids(item.id)
                val movie = movieIds?.let(state::movie)
                val paused = if (movieIds == null || movie?.isWatched == true) null else state.moviePlayback(movieIds)
                leaf(item, movie?.watchedAtMs, paused)
            }
            MediaKind.EPISODE -> {
                val showIds = ids(item.grandparentId)
                val season = item.parentIndex
                val number = item.index
                if (showIds == null || season == null || number == null) return leaf(item, null, null)
                val show = state.show(showIds)
                val watched = show?.hasWatched(season, number) == true
                leaf(
                    item,
                    watchedAtMs = if (watched) show?.lastWatchedAtMs ?: 0L else null,
                    paused = if (watched) null else state.episodePlayback(showIds, season, number),
                )
            }
            MediaKind.SHOW -> {
                val show = ids(item.id)?.let(state::show)
                container(item, seen = show?.watchedCount ?: 0, lastWatchedAtMs = show?.lastWatchedAtMs)
            }
            MediaKind.SEASON -> {
                val show = ids(item.parentId)?.let(state::show)
                val season = item.index ?: item.parentIndex
                container(item, seen = if (season == null) 0 else show?.watchedIn(season) ?: 0, lastWatchedAtMs = show?.lastWatchedAtMs)
            }
            else -> item
        }
    }

    /** Whether the tracker holds anything about [item] from after [atMs]: a watch or pause of its own, or a later watch in its series. */
    private fun trackerNewer(item: MediaItem, serverId: String, atMs: Long): Boolean {
        fun after(moment: Long?): Boolean = moment != null && moment > atMs
        fun ids(itemId: String?): ExternalIds? = if (itemId.isNullOrEmpty()) null else idsOf(serverId, itemId)
        return when (item.kind) {
            MediaKind.MOVIE -> {
                val movieIds = ids(item.id) ?: return false
                after(state.movie(movieIds)?.watchedAtMs) || after(state.moviePlayback(movieIds)?.pausedAtMs)
            }
            MediaKind.EPISODE -> {
                val showIds = ids(item.grandparentId) ?: return false
                val season = item.parentIndex
                val number = item.index
                val paused = if (season == null || number == null) null else state.episodePlayback(showIds, season, number)
                after(state.show(showIds)?.lastWatchedAtMs) || after(paused?.pausedAtMs)
            }
            MediaKind.SHOW -> after(ids(item.id)?.let(state::show)?.lastWatchedAtMs)
            MediaKind.SEASON -> after(ids(item.parentId)?.let(state::show)?.lastWatchedAtMs)
            else -> false
        }
    }

    /** The newest patch on [item] itself, or a mark on the season or series it belongs to. */
    private fun patchFor(item: MediaItem, serverId: String): LocalWatchPatch? {
        if (patches.isEmpty()) return null
        val ancestors = when (item.kind) {
            MediaKind.EPISODE -> listOf(item.parentId, item.grandparentId)
            MediaKind.SEASON -> listOf(item.parentId)
            MediaKind.MOVIE, MediaKind.SHOW -> emptyList()
            else -> return null
        }
        var newest = patches[LocalWatchPatch.keyOf(serverId, item.id)]
        for (id in ancestors) {
            if (id.isNullOrEmpty()) continue
            val patch = patches[LocalWatchPatch.keyOf(serverId, id)] ?: continue
            if (patch.watched == null) continue
            if (newest == null || patch.atMs > newest.atMs) newest = patch
        }
        return newest
    }

    private companion object {
        fun patched(item: MediaItem, patch: LocalWatchPatch): MediaItem {
            val at = patch.atMs / 1000
            if (item.kind.usesLeafWatchCounts) {
                val watched = patch.watched == true
                return item.copy(
                    viewedLeafCount = if (watched) item.leafWatchTotal ?: item.viewedLeafCount else 0,
                    viewCount = if (watched) 1 else 0,
                    viewOffsetMs = null,
                    lastViewedAt = if (watched) at else null,
                )
            }
            val offset = patch.offsetMs
            return item.copy(
                viewCount = if (patch.watched == true) 1 else 0,
                viewOffsetMs = if (patch.watched == null && offset != null && offset > 0) offset else null,
                lastViewedAt = if (patch.watched == false) null else at,
            )
        }

        /** A film or an episode: watched when [watchedAtMs] is set, else resumable where [paused] left it. */
        fun leaf(item: MediaItem, watchedAtMs: Long?, paused: TrackedPlayback?): MediaItem {
            val duration = item.durationMs
            val offset = if (paused != null && duration != null && duration > 0) paused.positionIn(duration) else null
            val at = watchedAtMs ?: paused?.pausedAtMs
            return item.copy(
                viewCount = if (watchedAtMs != null) 1 else 0,
                viewOffsetMs = offset?.takeIf { it > 0 },
                lastViewedAt = at?.let { it / 1000 },
            )
        }

        /** A series or a season: [seen] episodes watched, capped at what the server holds. */
        fun container(item: MediaItem, seen: Int, lastWatchedAtMs: Long?): MediaItem {
            val total = item.leafWatchTotal
            val viewed = if (total == null) seen else minOf(seen, total)
            return item.copy(
                viewedLeafCount = viewed,
                viewCount = if (total != null && viewed >= total) 1 else 0,
                viewOffsetMs = null,
                lastViewedAt = if (viewed > 0 && lastWatchedAtMs != null) lastWatchedAtMs / 1000 else null,
            )
        }
    }
}
