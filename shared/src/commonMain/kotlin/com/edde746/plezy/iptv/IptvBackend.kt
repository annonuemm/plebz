package com.edde746.plezy.iptv

import com.edde746.plezy.backend.BackendCache
import com.edde746.plezy.backend.DownloadArtworkSpec
import com.edde746.plezy.backend.DownloadResolution
import com.edde746.plezy.backend.DownloadScrubPreview
import com.edde746.plezy.backend.ExternalPlaybackTarget
import com.edde746.plezy.backend.HealthStatus
import com.edde746.plezy.backend.HubFetchDiagnostics
import com.edde746.plezy.backend.ItemWithOnDeck
import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.backend.PlaybackInitializationOptions
import com.edde746.plezy.backend.PlaybackInitializationResult
import com.edde746.plezy.backend.PlaybackReportMetadata
import com.edde746.plezy.backend.ScrubPreviewSource
import com.edde746.plezy.livetv.LiveTvSupport
import com.edde746.plezy.model.ArtistDiscographyGroup
import com.edde746.plezy.model.BackendKind
import com.edde746.plezy.model.CollectionMembership
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.ExternalSeasonRef
import com.edde746.plezy.model.LibraryFilterResult
import com.edde746.plezy.model.LibraryGenre
import com.edde746.plezy.model.LibraryPage
import com.edde746.plezy.model.LibraryQuery
import com.edde746.plezy.model.Lyrics
import com.edde746.plezy.model.MediaFileInfo
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaLibrary
import com.edde746.plezy.model.MediaPerson
import com.edde746.plezy.model.MediaPersonDetails
import com.edde746.plezy.model.MediaPlaylist
import com.edde746.plezy.model.MediaSort
import com.edde746.plezy.model.MediaSourceInfo
import com.edde746.plezy.model.PlaybackExtras
import com.edde746.plezy.model.ServerCapabilities
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.model.WatchedRule
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * An IPTV source standing in for a server, so Live TV's screens and player take its channels as they take a server's:
 * it has [liveTv] and nothing else. Libraries, hubs and search are empty; what would act on a server's items throws
 * [UnsupportedOperationException] (nothing reaches those with an IPTV source's id). It speaks as a MediaBrowser server
 * ([BackendKind.JELLYFIN]): one flat channel list, and image URLs used as they are.
 */
class IptvBackend(val source: IptvSource, override val liveTv: LiveTvSupport) : MediaBackend {
    override val serverId: ServerId = serverIdOf(source.id)
    override val serverName: String? get() = source.name
    override val backend: BackendKind get() = BackendKind.JELLYFIN
    override val capabilities: ServerCapabilities = ServerCapabilities(liveTv = true, videoTranscoding = false)
    override val authenticationSessionId: Any = Any()
    override var isOfflineMode: Boolean = false
    override val cache: BackendCache get() = unsupported("cache")
    override val streamHeaders: Map<String, String> get() = emptyMap()
    override val marksWatchedOnPlaybackStopped: Boolean get() = false

    override fun close() = Unit
    override suspend fun checkHealth(): HealthStatus = HealthStatus.ONLINE
    override suspend fun getMachineIdentifier(): String = serverId.value
    override fun authorizeDownloadUrl(url: String): String = url
    override suspend fun watchedRule(itemId: String): WatchedRule = WatchedRule.Plex()
    override fun thumbnailUrl(path: String?, width: Int?, height: Int?, cover: Boolean): String = path.orEmpty()
    override fun externalImageUrl(url: String, width: Int?, height: Int?, cover: Boolean): String = url

    // Browsing: an IPTV source has no libraries, so every list is empty.
    override suspend fun fetchLibraries(): List<MediaLibrary> = emptyList()
    override suspend fun fetchLibraryPagedContent(libraryId: String, query: LibraryQuery, libraryKind: MediaKind?): LibraryPage<MediaItem> = empty()
    override suspend fun fetchLibraryFiltersWithValues(libraryId: String, libraryKind: MediaKind?): LibraryFilterResult = LibraryFilterResult.EMPTY
    override suspend fun fetchSortOptions(libraryId: String, libraryType: String?): List<MediaSort> = emptyList()
    override suspend fun fetchLibraryGenres(libraryId: String, libraryKind: MediaKind): List<LibraryGenre> = emptyList()
    override suspend fun refreshLibraryMetadata(libraryId: String) = Unit
    override suspend fun scanLibrary(libraryId: String) = Unit
    override suspend fun fetchLibraryFolders(libraryId: String, onPage: ((List<MediaItem>) -> Unit)?): List<MediaItem> = emptyList()
    override suspend fun fetchFolderChildren(folder: MediaItem, libraryId: String?, libraryTitle: String?, onPage: ((List<MediaItem>) -> Unit)?): List<MediaItem> =
        emptyList()
    override suspend fun fetchItem(id: String): MediaItem? = null
    override suspend fun fetchItemWithOnDeck(id: String, backgroundRefresh: Boolean, onItemReady: ((MediaItem) -> Unit)?): ItemWithOnDeck = ItemWithOnDeck(null, null)
    override suspend fun fetchExtras(id: String): List<MediaItem> = emptyList()
    override suspend fun fetchRelatedHubs(id: String, count: Int): List<MediaHub> = emptyList()
    override suspend fun fetchPersonMediaPage(personId: String, start: Int?, size: Int?): LibraryPage<MediaItem> = empty()
    override suspend fun fetchPersonDetails(personId: String): MediaPersonDetails = unsupported("fetchPersonDetails")
    override suspend fun fetchExternalIds(itemId: String): ExternalIds = unsupported("fetchExternalIds")
    override suspend fun findByExternalIds(
        ids: ExternalIds,
        kind: MediaKind,
        titles: List<String>,
        year: Int?,
        plexGuid: String?,
        season: ExternalSeasonRef?,
    ): List<MediaItem>? = null
    override suspend fun fetchChildren(parentId: String): List<MediaItem> = emptyList()
    override suspend fun fetchChildrenPage(parentId: String, start: Int?, size: Int?): LibraryPage<MediaItem> = empty()
    override suspend fun fetchPlayableDescendantsPage(parentId: String, start: Int?, size: Int?): LibraryPage<MediaItem> = empty()
    override suspend fun fetchPlayableDescendants(parentId: String): List<MediaItem> = emptyList()
    override suspend fun fetchClientSideEpisodeQueue(seriesId: String): List<MediaItem>? = null
    override suspend fun fetchContinueWatching(count: Int?, excludedLibraryIds: Set<String>): List<MediaItem> = emptyList()
    override suspend fun fetchGlobalHubs(limit: Int, includePlaybackHubs: Boolean, diagnostics: HubFetchDiagnostics?): List<MediaHub> = emptyList()
    override suspend fun fetchLibraryHubs(
        libraryId: String,
        libraryName: String,
        limit: Int,
        includePlaybackHubs: Boolean,
        libraryKind: MediaKind?,
        diagnostics: HubFetchDiagnostics?,
    ): List<MediaHub> = emptyList()
    override suspend fun fetchMoreHubItems(hubId: String, limit: Int?): List<MediaItem> = emptyList()
    override suspend fun fetchMoreHubItemsPage(hubId: String, start: Int?, size: Int?): LibraryPage<MediaItem> = empty()
    override suspend fun searchItems(query: String, limit: Int, excludedLibraryIds: Set<String>): List<MediaItem> = emptyList()
    override suspend fun searchPeople(query: String, limit: Int, excludedLibraryIds: Set<String>): List<MediaPerson> = emptyList()

    // Watch state and item playback: there are no items to act on.
    override suspend fun markWatched(item: MediaItem) = unsupported("markWatched")
    override suspend fun markUnwatched(item: MediaItem) = unsupported("markUnwatched")
    override suspend fun removeFromContinueWatching(item: MediaItem) = unsupported("removeFromContinueWatching")
    override suspend fun rate(item: MediaItem, rating: Double) = unsupported("rate")
    override suspend fun writePlayState(item: MediaItem, position: Duration, played: Boolean, lastPlayedAt: Instant) = unsupported("writePlayState")
    override suspend fun setFavorite(item: MediaItem, isFavorite: Boolean) = unsupported("setFavorite")
    override suspend fun getPlaybackInitialization(options: PlaybackInitializationOptions): PlaybackInitializationResult =
        unsupported("getPlaybackInitialization")
    override suspend fun reportPlaybackStarted(
        itemId: String,
        position: Duration,
        duration: Duration?,
        playSessionId: String?,
        playMethod: String?,
        liveStreamId: String?,
        mediaSourceId: String?,
        audioStreamIndex: Int?,
        subtitleStreamIndex: Int?,
    ) = Unit
    override suspend fun reportPlaybackProgress(
        itemId: String,
        position: Duration,
        duration: Duration,
        isPaused: Boolean,
        playSessionId: String?,
        playMethod: String?,
        liveStreamId: String?,
        mediaSourceId: String?,
        audioStreamIndex: Int?,
        subtitleStreamIndex: Int?,
    ) = Unit
    override suspend fun reportPlaybackStopped(
        itemId: String,
        position: Duration,
        duration: Duration?,
        playSessionId: String?,
        liveStreamId: String?,
        mediaSourceId: String?,
        audioStreamIndex: Int?,
        subtitleStreamIndex: Int?,
        report: PlaybackReportMetadata,
    ) = Unit
    override suspend fun fetchPlaybackExtras(
        itemId: String,
        introPattern: String?,
        creditsPattern: String?,
        forceChapterFallback: Boolean,
        forceRefresh: Boolean,
    ): PlaybackExtras = PlaybackExtras(emptyList(), emptyList())
    override suspend fun fetchPlaybackExtrasFromCacheOnly(
        itemId: String,
        introPattern: String?,
        creditsPattern: String?,
        forceChapterFallback: Boolean,
    ): PlaybackExtras? = null
    override suspend fun fetchCachedMediaSourceInfo(itemId: String, mediaIndex: Int, mediaSourceId: String?, preferredVersionSignature: String?): MediaSourceInfo? =
        null
    override suspend fun createScrubPreviewSource(item: MediaItem, mediaSource: MediaSourceInfo): ScrubPreviewSource? = null
    override suspend fun resolveExternalPlayback(item: MediaItem, mediaIndex: Int, mediaSourceId: String?, position: Duration?): ExternalPlaybackTarget? = null

    // Music, playlists, collections, downloads: none.
    override suspend fun fetchArtistAlbums(artist: MediaItem): List<MediaItem> = emptyList()
    override suspend fun fetchArtistDiscography(artist: MediaItem): List<ArtistDiscographyGroup> = emptyList()
    override suspend fun fetchAlbumTracks(albumId: String): List<MediaItem> = emptyList()
    override suspend fun fetchInstantMix(itemId: String, limit: Int): List<MediaItem> = emptyList()
    override suspend fun fetchLyrics(track: MediaItem): Lyrics? = null
    override suspend fun fetchPlaylistsPage(playlistType: String, smart: Boolean?, start: Int?, size: Int?): LibraryPage<MediaPlaylist> = empty()
    override suspend fun fetchPlaylistMetadata(id: String): MediaPlaylist? = null
    override suspend fun fetchPlaylistPage(id: String, start: Int?, size: Int?): LibraryPage<MediaItem> = empty()
    override suspend fun createPlaylist(title: String, items: List<MediaItem>): MediaPlaylist? = null
    override suspend fun addToPlaylist(playlistId: String, items: List<MediaItem>): Boolean = false
    override suspend fun deletePlaylist(playlist: MediaPlaylist): Boolean = false
    override suspend fun movePlaylistItem(playlistId: String, item: MediaItem, newIndex: Int, afterItem: MediaItem?): Boolean = false
    override suspend fun removeFromPlaylist(playlistId: String, item: MediaItem): Boolean = false
    override suspend fun fetchCollectionsPage(libraryId: String, start: Int?, size: Int?): LibraryPage<MediaItem> = empty()
    override suspend fun fetchCollectionPage(collectionId: String, start: Int?, size: Int?, libraryId: String?, libraryTitle: String?): LibraryPage<MediaItem> =
        empty()
    override suspend fun fetchCollectionMemberships(itemIds: Set<String>): List<CollectionMembership> = emptyList()
    override suspend fun createCollection(libraryId: String, title: String, items: List<MediaItem>, itemKind: MediaKind?): String? = null
    override suspend fun addToCollection(collectionId: String, items: List<MediaItem>): Boolean = false
    override suspend fun removeFromCollection(collectionId: String, item: MediaItem): Boolean = false
    override suspend fun deleteCollection(collection: MediaItem): Boolean = false
    override suspend fun deleteMediaItem(item: MediaItem): Boolean = false
    override suspend fun resolveDownload(item: MediaItem, mediaIndex: Int, mediaSourceId: String?): DownloadResolution = unsupported("resolveDownload")
    override suspend fun stampLibrary(item: MediaItem): MediaItem = item
    override fun resolveDownloadArtwork(item: MediaItem): List<DownloadArtworkSpec> = emptyList()
    override suspend fun resolveDownloadScrubPreviews(item: MediaItem, mediaIndex: Int, mediaSourceId: String?): List<DownloadScrubPreview?> = emptyList()
    override suspend fun getFileInfo(item: MediaItem): MediaFileInfo? = null

    private fun <T> empty(): LibraryPage<T> = LibraryPage(emptyList(), 0)

    private fun unsupported(member: String): Nothing = throw UnsupportedOperationException("An IPTV source has no $member")

    companion object {
        /** The id an IPTV source stands under among the servers: `iptv-{sourceId}`, never a server's. */
        fun serverIdOf(sourceId: String): ServerId = ServerId("$PREFIX$sourceId")

        /**
         * What stands for a DVR's key in an IPTV source's Live TV entry, and so in its channels' scope keys. The import
         * from Plebz 2.x writes its keys with it, so arrangements are lost if the two ever differ.
         */
        val DVR_KEY: String = BackendKind.JELLYFIN.id

        /** The source a favourite of the IPTV source [sourceId] names ([IptvLiveTv.buildFavoriteChannelSource]). */
        fun favoriteSourceOf(sourceId: String): String = "server://${serverIdOf(sourceId).value}/iptv"

        /** Whether [serverId] is an IPTV source's. */
        fun isIptv(serverId: ServerId): Boolean = serverId.value.startsWith(PREFIX)

        private const val PREFIX = "iptv-"
    }
}
