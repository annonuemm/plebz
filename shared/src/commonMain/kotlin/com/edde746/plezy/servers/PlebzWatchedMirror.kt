package com.edde746.plezy.servers

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.model.episodesOf
import com.edde746.plezy.model.withoutContradictions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Plebz: carries a watched mark over to every other copy of the same film, whole series, season or episode (Plebz 2.x's
 * `CrossServerWatchedMirror`, which leaves episodes out), while [enabled]: someone with Plex and Jellyfin side by side owns the same film twice,
 * and watching it on one leaves the other claiming it unseen. Other libraries on the same server count too: a 4K and
 * an HD library hold the film under two ids.
 *
 * Copies are found by external id (IMDb, TMDB, TVDB) through [findCopies], the lookup the detail page's other copies
 * use; a title is only a search term (the title and the original title, as libraries in different languages spell the
 * same film differently), and a candidate no id confirms is never marked. A season is found through its show and its
 * own number: neither backend can search a season. An episode likewise, by its season's number and its own, and never
 * one whose ids name another episode: two libraries may count a series differently. Episodes go one after the other, so
 * that a pile of marks (an offline replay) doesn't ask every server for all of them at once.
 *
 * A mark written here goes out as the same event the mirror listens to ([notify]); a short-lived self-write guard
 * skips that echo, and a copy already in the right state is never written, which keeps a round self-limiting. A pass
 * that fails is a log line: it changes nothing the viewer asked for.
 */
class PlebzWatchedMirror(
    private val events: Flow<WatchStateEvent>,
    /** The switch, read as an event comes rather than observed: a watched mark is rare, a settings write is not. */
    private val enabled: suspend () -> Boolean,
    private val client: (ServerId) -> MediaBackend?,
    private val findCopies: suspend (ids: ExternalIds, kind: MediaKind, titles: List<String>, year: Int?, plexGuid: String?) -> List<MediaItem>,
    private val notify: (copy: MediaItem, watched: Boolean, cacheServerId: String) -> Unit,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /** Copies this mirror marked, and when: their event is the echo of its own write. */
    private val selfWritten = HashMap<String, TimeMark>()
    private val guard = Mutex()

    /** One episode at a time. */
    private val episodes = Mutex()

    fun start() {
        scope.launch {
            events.collect { event -> scope.launch { handle(event) } }
        }
    }

    /** One pass over [event]; open for a test to await. */
    suspend fun handle(event: WatchStateEvent) {
        val watched = when (event.changeType) {
            WatchStateChangeType.WATCHED -> true
            WatchStateChangeType.UNWATCHED -> false
            else -> return
        }
        if (consumeSelfWrite(event.globalKey)) return
        // A profile that keeps its progress on Simkl marks nothing on the servers: there is nothing to mirror.
        if (!enabled() || !com.edde746.plezy.trackerprogress.PlebzProgressRouting.serverKeepsWatchState) return
        val source = client(event.serverId) ?: return
        try {
            // Null: the server no longer knows it, nothing to match on.
            val item = source.fetchItem(event.itemId) ?: return
            when (item.kind) {
                MediaKind.MOVIE, MediaKind.SHOW -> for (copy in copiesOf(source, item)) mirrorTo(copy, watched, event.globalKey)
                MediaKind.SEASON -> mirrorSeason(source, item, watched, event.globalKey)
                MediaKind.EPISODE -> episodes.withLock { mirrorEpisode(source, item, watched, event.globalKey) }
                // Everything else (tracks, photos) stays out of it.
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "Watched mirror failed for ${event.globalKey}" }
        }
    }

    /** A season: its show is what can be found, its number picks it out of each other copy of the show. */
    private suspend fun mirrorSeason(source: MediaBackend, season: MediaItem, watched: Boolean, origin: String) {
        // Plex hangs a season off its show by parentId; Jellyfin fills both with the series.
        val showId = season.parentId ?: season.grandparentId ?: return
        val number = season.index ?: return
        val show = source.fetchItem(showId) ?: return
        for (showCopy in copiesOf(source, show)) {
            // The show this season hangs off: its season with this number is the one just marked.
            if (showCopy.globalKey == show.globalKey) continue
            val target = ServerId.tryParse(showCopy.serverId)?.let(client) ?: continue
            for (child in target.fetchChildren(showCopy.id)) {
                if (child.kind == MediaKind.SEASON && child.index == number) mirrorTo(child, watched, origin)
            }
        }
    }

    /** An episode: its show is what can be found, the season's number and its own pick it out of each other copy. */
    private suspend fun mirrorEpisode(source: MediaBackend, episode: MediaItem, watched: Boolean, origin: String) {
        val showId = episode.grandparentId ?: return
        val season = episode.parentIndex ?: return
        val number = episode.index ?: return
        val show = source.fetchItem(showId) ?: return
        val others = copiesOf(source, show).filter { it.globalKey != show.globalKey }
        if (others.isEmpty()) return
        val ids = source.fetchExternalIds(episode.id)
        for (showCopy in others) {
            val target = ServerId.tryParse(showCopy.serverId)?.let(client) ?: continue
            try {
                val found = target.episodesOf(showCopy, season, number).filter { it.isWatched != watched }
                for (copy in if (ids.hasAny) target.withoutContradictions(found, ids) else found) mirrorTo(copy, watched, origin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One server out of reach keeps the mark from no other.
                Log.w(TAG, e) { "Could not look for the episode in ${showCopy.globalKey}" }
            }
        }
    }

    /**
     * Every library copy of [item] the servers hold, its own one included (the caller skips it). Without an external
     * id there is only the title, never enough to call two entries the same thing.
     */
    private suspend fun copiesOf(source: MediaBackend, item: MediaItem): List<MediaItem> {
        val ids = source.fetchExternalIds(item.id)
        if (!ids.hasCatalogIds) return emptyList()
        val titles = listOfNotNull(item.title?.takeIf { it.isNotBlank() }, item.originalTitle?.takeIf { it.isNotBlank() }).distinct()
        return findCopies(ids, item.kind, titles, item.year, item.guid)
    }

    private suspend fun mirrorTo(copy: MediaItem, watched: Boolean, origin: String) {
        if (copy.globalKey == origin) return
        // Already right: watched on both, or work an earlier pass did.
        if (copy.isWatched == watched) return
        val target = ServerId.tryParse(copy.serverId)?.let(client) ?: return
        guard.withLock { selfWritten[copy.globalKey] = timeSource.markNow() }
        try {
            if (watched) target.markWatched(copy) else target.markUnwatched(copy)
            // The copy may be on a screen already: the app learns of it as of any other mark.
            notify(copy, watched, target.cacheServerId)
            Log.d(TAG) { "Mirrored watched=$watched to ${copy.globalKey}" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            guard.withLock { selfWritten.remove(copy.globalKey) }
            Log.w(TAG, e) { "Could not mirror the watched state to ${copy.globalKey}" }
        }
    }

    /** True when the event for [globalKey] is the echo of this mirror's own write. */
    private suspend fun consumeSelfWrite(globalKey: String): Boolean = guard.withLock {
        val at = selfWritten.remove(globalKey)
        selfWritten.entries.removeAll { it.value.elapsedNow() >= SELF_WRITE_WINDOW }
        at != null && at.elapsedNow() < SELF_WRITE_WINDOW
    }

    companion object {
        private const val TAG = "WatchedMirror"

        /** How long a copy written here stays exempt from the mirror's own listener (an event that never comes). */
        val SELF_WRITE_WINDOW: Duration = 1.minutes
    }
}
