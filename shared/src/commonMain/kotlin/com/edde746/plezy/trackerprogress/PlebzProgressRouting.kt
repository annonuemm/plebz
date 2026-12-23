package com.edde746.plezy.trackerprogress

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.LibraryPage
import com.edde746.plezy.model.LibraryQuery
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlin.concurrent.Volatile

/**
 * Where the active profile's watch state comes from (Plebz, port of Plebz 2.x's `progress_routing.dart`): the media
 * server, as in Plezy, or the profile's tracker ([TrackerProgressController] while a profile keeps its progress on
 * Simkl). The server items' mappers ([overlay]) and the backends' watch-state calls ([serverKeepsWatchState],
 * [provider]) ask it, so every screen gets the profile's state without knowing where it comes from. Server mode costs
 * nothing: no overlay, no provider.
 */
object PlebzProgressRouting {
    private class Active(val overlay: WatchStateOverlay, val provider: TrackerProgressProvider)

    @Volatile
    private var active: Active? = null

    /** Whether the server keeps the profile's watch state: false while a tracker does, and marks then stay off it. */
    val serverKeepsWatchState: Boolean get() = active == null

    /** The tracker side while a tracker keeps the profile's watch state; null in server mode. */
    val provider: TrackerProgressProvider? get() = active?.provider

    /** [item] with the profile's watch state; the identical item in server mode. */
    fun overlay(item: MediaItem): MediaItem {
        val laid = active?.overlay?.apply(item) ?: return item
        // Only the watch state is the overlay's to change: an answer of another kind or title is not trusted.
        return if (laid.kind == item.kind && laid.id == item.id && laid.serverId == item.serverId) laid else item
    }

    /** A tracker keeps the profile's watch state from now on, with [overlay] laid over every server item. */
    fun activate(overlay: WatchStateOverlay, provider: TrackerProgressProvider) {
        active = Active(overlay, provider)
    }

    /** The server keeps the watch state again. */
    fun deactivate() {
        active = null
    }
}

/** What the backends ask a tracker-led profile instead of the server. */
interface TrackerProgressProvider {
    /** Continue Watching on [client]'s server from the tracker's paused sessions and series in progress. */
    suspend fun continueWatching(client: MediaBackend, count: Int?, excludedLibraryIds: Set<String>): List<MediaItem>

    /** Makes sure [itemId]'s ids on [client]'s server are known before its page reads it and its episodes. */
    suspend fun prepareItem(client: MediaBackend, itemId: String)

    /** The episode a series' page offers next; null for anything but a series, or none. */
    suspend fun nextEpisode(client: MediaBackend, item: MediaItem?): MediaItem?

    /** The films and series watched last on [client]'s server, newest first: what recommendations reason from. */
    suspend fun recentlyWatched(client: MediaBackend): List<MediaItem>

    /**
     * A library page whose filter or sort depends on watch state (unwatched, last watched, play count), answered from
     * the profile's state over the library read whole through [read]; null for any other query, which the server answers.
     */
    suspend fun libraryPage(
        client: MediaBackend,
        libraryId: String,
        query: LibraryQuery,
        libraryKind: MediaKind?,
        read: suspend (LibraryQuery) -> LibraryPage<MediaItem>,
    ): LibraryPage<MediaItem>?
}

/**
 * A server that can name the IMDb/TMDB/TVDB ids of every film and series it holds in one go. A tracker knows titles only
 * by those ids and a server's lists don't carry them; Plex and Jellyfin/Emby answer a whole library at once.
 */
interface ExternalIdIndexSource {
    /**
     * The server's films and series by item id with the ids each knows; titles without any of the three left out. With
     * [addedSince] (an earlier read's [ExternalIdIndexRead.newest]) only what was added after it, where the server can.
     */
    suspend fun fetchExternalIdIndex(addedSince: Long? = null): ExternalIdIndexRead
}

/**
 * One [ExternalIdIndexSource.fetchExternalIdIndex] answer. [complete]: the whole index, else only additions to lay over
 * the one known. [newest]: when the newest title read was added (Unix seconds, the server's clock).
 */
data class ExternalIdIndexRead(val ids: Map<String, ExternalIds>, val complete: Boolean, val newest: Long? = null)

/** A server that lists a series' episodes lighter than its general list (without audio and subtitle tracks). */
interface TrackerEpisodeLists {
    suspend fun fetchEpisodesWithoutStreams(seriesId: String): List<MediaItem>
}
