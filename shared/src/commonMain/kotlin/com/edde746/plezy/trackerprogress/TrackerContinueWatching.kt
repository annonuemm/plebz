package com.edde746.plezy.trackerprogress

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** A series' episodes on a server; see [TrackerContinueWatching.loadEpisodes]. */
typealias EpisodeLists = suspend (client: MediaBackend, showId: String) -> List<MediaItem>

/**
 * Continue Watching for a tracker-led profile from what its tracker says (Plebz, port of Plebz 2.x's
 * `tracker_continue_watching.dart`): the server's own list belongs to whoever shares the account.
 *
 * Two kinds of entry, newest first: a film or an episode the tracker holds a paused session for, and for each series
 * watched lately the next episode after the last one seen, the way Plex's On Deck offers it. Each is found on the
 * server through its ids ([index]) and fetched from there, so it carries the server's artwork and files and (through
 * the mappers) the tracker's state. Also the titles watched last ([recentlyWatched]) that recommendations reason from.
 */
class TrackerContinueWatching(
    private val state: TrackerWatchState,
    private val index: Map<String, ExternalIds>,
    private val episodesOf: EpisodeLists = ::loadEpisodes,
) {
    private val itemsById: Map<String, List<String>> = buildMap<String, MutableList<String>> {
        for ((itemId, ids) in index) for (key in TrackerWatchState.idKeys(ids)) getOrPut(key) { mutableListOf() }.add(itemId)
    }

    /** The server's items known by [ids], most-named first. */
    private fun itemsFor(ids: ExternalIds): List<String> {
        val found = LinkedHashSet<String>()
        for (key in TrackerWatchState.idKeys(ids)) itemsById[key]?.let(found::addAll)
        return found.toList()
    }

    suspend fun fetch(client: MediaBackend, count: Int? = null, excludedLibraryIds: Set<String> = emptySet()): List<MediaItem> = coroutineScope {
        val limit = count ?: 20
        val rows = mutableListOf<MediaItem>()
        val seriesDone = HashSet<String>()
        val gate = Semaphore(PARALLEL_LOOKUPS)
        // A failed list is met where it is used, never by the whole row: each holds its outcome.
        val lists = HashMap<String, Deferred<Result<List<MediaItem>>>>()
        fun episodesAsync(showId: String): Deferred<Result<List<MediaItem>>> =
            lists.getOrPut(showId) { async { runCatching { gate.withPermit { episodesOf(client, showId) } } } }
        suspend fun episodes(showId: String): List<MediaItem> = episodesAsync(showId).await().getOrThrow()

        fun add(item: MediaItem?, atMs: Long): Boolean {
            if (item == null || rows.size >= limit) return false
            if (item.libraryId != null && item.libraryId in excludedLibraryIds) return false
            if (rows.any { it.id == item.id }) return false
            rows += item.copy(lastViewedAt = atMs / 1000)
            return true
        }

        val paused = state.playback.sortedByDescending { it.pausedAtMs }
        val watching = state.shows.filter { it.lastWatchedAtMs != null && it.watched.isNotEmpty() }
            .sortedByDescending { it.lastWatchedAtMs }
            .take(SERIES_LIMIT)

        // Every series looked at below is asked for up front, a few at a time, at most one per row the list can take.
        val ahead = LinkedHashSet<String>().apply {
            for (session in paused) if (session.isEpisode) itemsFor(session.ids).firstOrNull()?.let(::add)
            for (show in watching) itemsFor(show.ids).firstOrNull()?.let(::add)
        }
        ahead.take(limit).forEach(::episodesAsync)

        for (session in paused) {
            if (rows.size >= limit) break
            try {
                if (!session.isEpisode) {
                    for (itemId in itemsFor(session.ids)) {
                        val item = client.fetchItem(itemId)
                        if (item?.kind == MediaKind.MOVIE && add(item, session.pausedAtMs)) break
                    }
                    continue
                }
                for (showId in itemsFor(session.ids)) {
                    val episode = episodes(showId).firstOrNull { it.parentIndex == session.season && it.index == session.episode } ?: continue
                    seriesDone += showId
                    add(episode, session.pausedAtMs)
                    break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, e) { "a paused session could not be placed" }
            }
        }

        for (show in watching) {
            if (rows.size >= limit) break
            try {
                for (showId in itemsFor(show.ids)) {
                    if (showId in seriesDone) break
                    val list = episodes(showId)
                    if (list.isEmpty()) continue
                    seriesDone += showId
                    add(nextAfterLastSeen(list, show), show.lastWatchedAtMs ?: 0L)
                    break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, e) { "the next episode could not be found" }
            }
        }
        // Lists asked for ahead that no row needed: not left running.
        lists.values.forEach { if (!it.isCompleted) it.cancel() }
        rows.sortedByDescending { it.recencySortKey }
    }

    /** The episode a series' page offers next: the one left paused, else the next after the last seen; null for none. */
    suspend fun nextEpisodeOf(client: MediaBackend, showId: String): MediaItem? {
        val ids = index[showId] ?: return null
        val paused = state.playback.filter { it.isEpisode && it.ids.intersects(ids) }.sortedByDescending { it.pausedAtMs }
        val show = state.show(ids)
        if (paused.isEmpty() && show == null) return null
        val list = episodesOf(client, showId)
        for (session in paused) {
            list.firstOrNull { it.parentIndex == session.season && it.index == session.episode }?.let { return it }
        }
        return show?.let { nextAfterLastSeen(list, it) }
    }

    /**
     * The films and series this profile watched or left paused last that [client]'s server holds, newest first, at most
     * [limit]: found through the tracker's dates and the server's ids, so no library is read whole to know them.
     */
    suspend fun recentlyWatched(client: MediaBackend, limit: Int = RECENT_LIMIT): List<MediaItem> = coroutineScope {
        val dated = buildList {
            for (movie in state.movies) movie.watchedAtMs?.let { add(Triple(it, movie.ids, MediaKind.MOVIE)) }
            for (show in state.shows) show.lastWatchedAtMs?.let { add(Triple(it, show.ids, MediaKind.SHOW)) }
            // A paused episode names its series.
            for (session in state.playback) add(Triple(session.pausedAtMs, session.ids, if (session.isEpisode) MediaKind.SHOW else MediaKind.MOVIE))
        }.sortedByDescending { it.first }

        // A film and a series may share a TMDB number: each item is kept only when it is what the tracker named.
        val wanted = LinkedHashMap<String, MediaKind>()
        for ((_, ids, kind) in dated) {
            if (wanted.size >= limit) break
            for (itemId in itemsFor(ids)) if (itemId !in wanted) wanted[itemId] = kind
        }
        val gate = Semaphore(PARALLEL_LOOKUPS)
        wanted.entries.take(limit).map { (itemId, kind) ->
            async {
                gate.withPermit {
                    try {
                        client.fetchItem(itemId)?.takeIf { it.kind == kind }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(TAG, e) { "recent title $itemId could not be fetched" }
                        null
                    }
                }
            }
        }.awaitAll().filterNotNull()
    }

    companion object {
        private const val TAG = "TrackerContinueWatching"

        /** How many series are looked at for a next episode: each costs a request. */
        const val SERIES_LIMIT = 20

        /** How many requests run at once: one after another, twenty lists held the home page for a minute. */
        const val PARALLEL_LOOKUPS = 4

        const val RECENT_LIMIT = 30

        /** How many episodes one series' list holds at most. */
        const val EPISODE_LIST_SIZE = 2000

        /** A series' episodes, as lightly as [client] can list them. */
        suspend fun loadEpisodes(client: MediaBackend, showId: String): List<MediaItem> {
            val items = (client as? TrackerEpisodeLists)?.fetchEpisodesWithoutStreams(showId)
                ?: client.fetchPlayableDescendantsPage(showId, start = 0, size = EPISODE_LIST_SIZE).items
            return items.filter { it.kind == MediaKind.EPISODE }
        }

        /**
         * The first episode on the server after the last one seen that isn't seen itself; null for a series seen to its
         * end. Specials (season 0) are never offered as next.
         */
        internal fun nextAfterLastSeen(episodes: List<MediaItem>, show: TrackedShow): MediaItem? {
            var last: Pair<Int, Int>? = null
            for ((season, numbers) in show.watched) {
                if (season <= 0) continue
                for (number in numbers) {
                    val current = last
                    if (current == null || season > current.first || (season == current.first && number > current.second)) last = season to number
                }
            }
            val (lastSeason, lastNumber) = last ?: return null
            return episodes
                .filter { (it.parentIndex ?: 0) > 0 && it.index != null }
                .sortedWith(compareBy({ it.parentIndex }, { it.index }))
                .firstOrNull { episode ->
                    val season = episode.parentIndex!!
                    val number = episode.index!!
                    val after = season > lastSeason || (season == lastSeason && number > lastNumber)
                    after && !show.hasWatched(season, number)
                }
        }
    }
}
