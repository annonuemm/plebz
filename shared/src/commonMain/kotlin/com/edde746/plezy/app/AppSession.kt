package com.edde746.plezy.app

import com.edde746.plezy.sport.best
import kotlinx.coroutines.flow.onStart
import com.edde746.plezy.livetv.liveTvLaunch
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.livetv.reminders.ProgramReminders
import com.edde746.plezy.livetv.reminders.ProgramReminderHost
import com.edde746.plezy.livetv.reminders.ProgramReminder
import com.edde746.plezy.downloads.DownloadOfflineWatchItems
import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.catalog.matching.CatalogLibraryMatcher
import com.edde746.plezy.catalog.matching.libraryCopyLookup
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.catalog.CatalogSource
import com.edde746.plezy.catalog.CatalogSourceId
import com.edde746.plezy.catalog.FribbIndexSource
import com.edde746.plezy.catalog.anilist.AnilistCatalogSource
import com.edde746.plezy.catalog.mal.MalCatalogSource
import com.edde746.plezy.catalog.mdblist.MdblistCatalogSource
import com.edde746.plezy.catalog.plex.PlexCatalogSource
import com.edde746.plezy.catalog.seerr.SeerrCatalogSource
import com.edde746.plezy.catalog.simkl.SimklCatalogSource
import com.edde746.plezy.catalog.trakt.TraktCatalogSource
import com.edde746.plezy.model.MediaRatingSource
import com.edde746.plezy.presentation.explore.catalogSourceId
import com.edde746.plezy.jellyfin.JellyfinClient
import com.edde746.plezy.jellyfin.JellyfinConnection
import com.edde746.plezy.livetv.LiveTvLaunch
import com.edde746.plezy.livetv.LiveTvLaunchResult
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.log.Log
import com.edde746.plezy.launcher.CARD_CHANNEL
import com.edde746.plezy.launcher.CARD_GAME
import com.edde746.plezy.launcher.CARD_REMINDER
import com.edde746.plezy.launcher.launcherCardKey
import com.edde746.plezy.input.PlayerCommand
import com.edde746.plezy.presentation.player.PlaybackMode
import com.edde746.plezy.launcher.saver.SaverPaused
import com.edde746.plezy.links.AppLinks
import com.edde746.plezy.links.DeepLink
import com.edde746.plezy.links.PlayLinkResolution
import com.edde746.plezy.links.PlayLinkResolver
import com.edde746.plezy.model.LibraryChangeEvent
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.AccountRef
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.model.buildGlobalKey
import com.edde746.plezy.music.MusicPlaybackService
import com.edde746.plezy.music.MusicSessionStore
import com.edde746.plezy.music.MusicSourceResolver
import com.edde746.plezy.music.PlaybackMusicSourceResolver
import com.edde746.plezy.music.appleAudioOutput
import com.edde746.plezy.music.playTrackWithAlbumContext
import com.edde746.plezy.net.WebUrl
import com.edde746.plezy.playback.queue.PlayQueueLauncher
import com.edde746.plezy.playback.report.OfflineProgressQueue
import com.edde746.plezy.playback.report.reportExternalPlayback
import com.edde746.plezy.playback.players.ExternalLaunchOutcome
import com.edde746.plezy.playback.players.ExternalPlaybackEnded
import com.edde746.plezy.playback.players.ExternalPlayerService
import com.edde746.plezy.playback.session.PlayRequest
import com.edde746.plezy.playback.source.PlaybackServers
import com.edde746.plezy.playback.source.PlaybackSourceResolver
import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.cast.CastReceiver
import com.edde746.plezy.cast.CastSender
import com.edde746.plezy.cast.CastPeerInfo
import com.edde746.plezy.cast.CastDiscovery
import com.edde746.plezy.cast.CastPlayback
import com.edde746.plezy.playback.source.fileUrl
import com.edde746.plezy.playback.source.playbackServers
import com.edde746.plezy.format.localToday
import com.edde746.plezy.plex.tv.PlexDiscoverClient
import com.edde746.plezy.plex.tv.PlexDiscoverSession
import com.edde746.plezy.plex.getFilterValues
import com.edde746.plezy.plex.tv.PlexAccountConnection
import com.edde746.plezy.plex.tv.PlexAccountPreferencesSource
import com.edde746.plezy.presentation.browse.CardOptions
import com.edde746.plezy.presentation.detail.CollectionStore
import com.edde746.plezy.presentation.detail.DetailDeps
import com.edde746.plezy.presentation.detail.MediaDetailStore
import com.edde746.plezy.presentation.detail.SectionLoad
import com.edde746.plezy.servers.childScope
import kotlinx.coroutines.flow.emptyFlow
import com.edde746.plezy.settings.json.MediaVersionPreferences
import com.edde746.plezy.presentation.ratings.RatingSheetStore
import com.edde746.plezy.presentation.detail.PersonStore
import com.edde746.plezy.presentation.search.SearchDeps
import com.edde746.plezy.presentation.search.SearchStore
import com.edde746.plezy.presentation.downloads.DownloadLocationModel
import com.edde746.plezy.presentation.downloads.DownloadsStore
import com.edde746.plezy.presentation.downloads.SyncRulesStore
import com.edde746.plezy.presentation.music.AlbumStore
import com.edde746.plezy.presentation.music.ArtistStore
import com.edde746.plezy.presentation.music.ControllerMusicDownloads
import com.edde746.plezy.presentation.music.MiniPlayerStore
import com.edde746.plezy.presentation.music.MusicMenuEntries
import com.edde746.plezy.presentation.music.MusicPlaylistStore
import com.edde746.plezy.presentation.music.MusicScreens
import com.edde746.plezy.presentation.music.NowPlayingStore
import com.edde746.plezy.presentation.catalog.CatalogDetailHost
import com.edde746.plezy.presentation.catalog.CatalogDetailStore
import com.edde746.plezy.presentation.catalog.CatalogItemMenu
import com.edde746.plezy.presentation.explore.CatalogSearchStore
import com.edde746.plezy.presentation.explore.CatalogSources
import com.edde746.plezy.presentation.explore.CatalogSourcesState
import com.edde746.plezy.presentation.explore.ExploreStore
import com.edde746.plezy.presentation.explore.ExploreBody
import com.edde746.plezy.presentation.explore.ExploreRowStore
import com.edde746.plezy.presentation.livetv.LiveTvAction
import com.edde746.plezy.presentation.livetv.LiveTvScreen
import com.edde746.plezy.presentation.livetv.LiveTvServers
import com.edde746.plezy.presentation.livetv.channelsOf
import com.edde746.plezy.presentation.livetv.liveTvServers
import com.edde746.plezy.presentation.livetv.schedule.ShowScheduleStore
import com.edde746.plezy.presentation.homescreen.HomeScreenSync
import com.edde746.plezy.presentation.homescreen.SystemShelf
import com.edde746.plezy.presentation.browse.MediaActions
import com.edde746.plezy.presentation.browse.MediaMenu
import com.edde746.plezy.presentation.browse.MenuSlot
import com.edde746.plezy.presentation.browse.MenuEntryProvider
import com.edde746.plezy.presentation.browse.MenuMessage
import com.edde746.plezy.music.MusicPlayContext
import com.edde746.plezy.music.MusicPlayContextKind
import com.edde746.plezy.playback.queue.fetchAllPlaylistItems
import com.edde746.plezy.presentation.browse.QueueLaunch
import com.edde746.plezy.presentation.playlists.PlaylistDetailStore
import com.edde746.plezy.presentation.browse.hubKey
import com.edde746.plezy.presentation.browse.toCardUi
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.catalog.toMediaItems
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.presentation.home.DiscoverStore
import com.edde746.plezy.presentation.home.HomeStore
import com.edde746.plezy.presentation.home.HubDetailStore
import com.edde746.plezy.presentation.home.KnownLibraryRow
import com.edde746.plezy.presentation.home.librariesAnswer
import com.edde746.plezy.presentation.home.remembered
import com.edde746.plezy.presentation.home.shortcut
import com.edde746.plezy.presentation.home.shortcutsSettled
import com.edde746.plezy.presentation.libraries.LibrariesScreenStore
import com.edde746.plezy.presentation.libraries.LibraryPlayRequest
import com.edde746.plezy.presentation.navigation.KnownLiveTv
import com.edde746.plezy.presentation.navigation.LiveTvOffer
import com.edde746.plezy.presentation.navigation.NavigationTabs
import com.edde746.plezy.presentation.navigation.PlezyNavigator
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.isAccountGate
import com.edde746.plezy.presentation.navigation.ShellAvailability
import com.edde746.plezy.presentation.navigation.ShellStore
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.presentation.onboarding.AddConnectionOption
import com.edde746.plezy.presentation.onboarding.AddMediaBrowserStore
import com.edde746.plezy.presentation.onboarding.AddPlexAccountStore
import com.edde746.plezy.presentation.onboarding.AddProfileStore
import com.edde746.plezy.presentation.onboarding.BorrowStore
import com.edde746.plezy.presentation.onboarding.EditConnectionStore
import com.edde746.plezy.presentation.onboarding.Onboarding
import com.edde746.plezy.presentation.onboarding.ProfileDetailStore
import com.edde746.plezy.presentation.onboarding.ProfilePickerStore
import com.edde746.plezy.presentation.onboarding.ReconnectStore
import com.edde746.plezy.presentation.onboarding.SignInStore
import com.edde746.plezy.presentation.home.PlexServerTasks
import com.edde746.plezy.presentation.home.ServerTaskServers
import com.edde746.plezy.presentation.home.ServerTasksStore
import com.edde746.plezy.presentation.home.UserMenuStore
import com.edde746.plezy.presentation.navigation.AuthErrorBannerUi
import com.edde746.plezy.presentation.navigation.authErrorBanner
import com.edde746.plezy.presentation.onboarding.addConnectionOptions
import com.edde746.plezy.presentation.seerr.SeerrConnectStore
import com.edde746.plezy.presentation.seerr.SeerrRequestStore
import com.edde746.plezy.presentation.seerr.SeerrPersonStore
import com.edde746.plezy.presentation.detail.PlexPersonStore
import com.edde746.plezy.presentation.seerr.SeerrSettingsStore
import com.edde746.plezy.presentation.seerr.seerrRequestBlock
import com.edde746.plezy.presentation.supporter.AppIconPickerStore
import com.edde746.plezy.presentation.supporter.SupporterSheetStore
import com.edde746.plezy.presentation.settings.AccountPreferenceAccount
import com.edde746.plezy.presentation.settings.JellyfinAccountPreferencesSource
import com.edde746.plezy.presentation.settings.SettingsSession
import com.edde746.plezy.presentation.settings.SettingsStores
import com.edde746.plezy.presentation.settings.ThemePerks
import com.edde746.plezy.presentation.settings.resolveAccountPreferenceAccounts
import com.edde746.plezy.presentation.settings.manageLibrariesShown
import com.edde746.plezy.presentation.theme.Appearance
import com.edde746.plezy.presentation.theme.AppearanceSettings
import com.edde746.plezy.presentation.trackers.DetailWatchlistStore
import com.edde746.plezy.presentation.trackers.TrackerServicesStore
import com.edde746.plezy.presentation.trackers.servicesRowSubtitle
import com.edde746.plezy.profiles.ActivePlexToken
import com.edde746.plezy.presentation.watch.WatchToolbarUi
import com.edde746.plezy.presentation.watch.WatchTogetherStore
import com.edde746.plezy.profiles.Profile
import com.edde746.plezy.profiles.ProfileRemoval
import com.edde746.plezy.profiles.ProfileServices
import com.edde746.plezy.profiles.mediaBrowser
import com.edde746.plezy.profiles.plexAccount
import com.edde746.plezy.profiles.resolveActivePlexIdentity
import com.edde746.plezy.profiles.resolveActivePlexToken
import com.edde746.plezy.profiles.profileUserScope
import com.edde746.plezy.seerr.SeerrAccounts
import com.edde746.plezy.servers.DownloadedWatchItem
import com.edde746.plezy.servers.MediaBrowserServerClient
import com.edde746.plezy.servers.OfflineWatchDownloads
import com.edde746.plezy.settings.AppLocale
import com.edde746.plezy.plex.UltraBlurSource
import com.edde746.plezy.plex.firstPlex
import com.edde746.plezy.profiles.BootRoute
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.ContinueWatchingPosterMode
import com.edde746.plezy.settings.ProfileSettings
import com.edde746.plezy.strings.InterfaceLocale
import com.edde746.plezy.trackers.TrackerHub
import com.edde746.plezy.strings.Locales
import com.edde746.plezy.strings.T
import com.edde746.plezy.trackers.TrackerBinding
import dev.edde746.trackers.Rating
import dev.edde746.trackers.TrackerService
import dev.edde746.trackers.anilist.AnilistProvider
import dev.edde746.trackers.mal.MalProvider
import dev.edde746.trackers.mdblist.MdblistProvider
import dev.edde746.trackers.simkl.SimklProvider
import dev.edde746.trackers.trakt.TraktProvider
import com.edde746.plezy.servers.TrackerWatchMarks
import com.edde746.plezy.supporter.AppIcons
import com.edde746.plezy.supporter.Supporter
import com.edde746.plezy.supporter.SupporterMode
import com.edde746.plezy.supporter.SupporterPlatform
import com.edde746.plezy.supporter.SupporterStore
import com.edde746.plezy.supporter.entitlementCache
import com.edde746.plezy.data.settings.DeviceSetting
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.edde746.plezy.presentation.metadata.MetadataEditDeps
import com.edde746.plezy.presentation.metadata.MetadataEditing
import com.edde746.plezy.presentation.browse.isAdminActionAllowed
import com.edde746.plezy.settings.json.RecentTags
import com.edde746.plezy.settings.AccountPreferencesController
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.edde746.plezy.settings.PreferencesAccount
import kotlinx.coroutines.flow.collectLatest

/**
 * The running app: its [navigator] over the shell's destinations, the navigation chrome's rules ([shell]), what the UIs
 * draw with ([appearance]), Home over the servers ([discover], [home], [hubDetail], [continueWatching]), the Libraries
 * destination's store ([libraries]) over [servers], its playbacks ([play], [player]), and Explore's: the active
 * profile's catalog sources ([catalogSources]) and Seerr account ([seerr]) with the stores of their screens ([explore],
 * [catalogSearch], [catalogDetail]). Built by [RootSession] (or a development session) on the main thread, or off it
 * while the main thread waits ([RootSession]'s preparation); [close] it when the app goes. It runs the profile's [music]
 * session.
 *
 * @param start where to start; null for the startup section setting's.
 * @param initialSettings the appearance settings stored when the app starts ([AppearanceSettings.read]), which the
 *   first frame paints; the app follows them as they change after.
 * @param musicSources how [music] finds a track's stream; its server's by default.
 * @param supporterPlatform the Supporter perks' platform: [AppPlatform.supporter], or a development session's choice.
 * @param supporterCached the cached Supporter entitlement, read as the app starts, so a perk never flashes locked.
 * @param serverTaskServers where Home's Server Tasks come from: the online Plex servers, or a development session's.
 * @param liveTvServerStandIns Live TV's servers and clients from the signed-in ones: as they are, or a development
 *   session's stand-ins for them.
 * @param detailClientStandIn a detail page's client from the server's: as it is, or a development session's stand-in.
 */
class AppSession(
    val graph: AppGraph,
    private val platform: AppPlatform,
    start: TopLevelDestination? = null,
    initialSettings: AppearanceSettings = AppearanceSettings(),
    musicSources: MusicSourceResolver? = null,
    supporterPlatform: SupporterPlatform = platform.supporter,
    supporterCached: Boolean = false,
    serverTaskServers: ServerTaskServers? = null,
    private val liveTvServerStandIns: (LiveTvServers) -> LiveTvServers = { it },
    private val detailClientStandIn: (MediaBackend) -> MediaBackend = { it },
    /** The server Libraries' tabs browse, as given (development builds stand in a failing one). */
    private val libraryClient: (MediaBackend) -> MediaBackend = { it },
) {
    private val scope = graph.scope.childScope()
    private val storedAppearance: StateFlow<AppearanceSettings> =
        AppearanceSettings.observe(graph.data.deviceSettings).stateIn(scope, SharingStarted.Eagerly, initialSettings)


    // Plebz: the navigation shows a destination's main page (PlebzFork.pickShowsRoot).
    val navigator = PlezyNavigator(Route.Home, pickShowsRoot = PlebzFork.pickShowsRoot)

    /** The Supporter entitlement: whether the perks (preset and custom themes, alternate icons) show and paint. */
    val supporter = Supporter(
        supporterPlatform.availability,
        supporterPlatform.billing?.takeIf { supporterPlatform.mode == SupporterMode.IAP }?.let(SupporterStore::of),
        graph.data.deviceSettings.entitlementCache(),
        supporterCached,
        scope,
    )

    /** The home-screen icon; it falls back to the default when the entitlement is revoked. */
    val appIcons = AppIcons(supporterPlatform.appIcons?.takeIf { supporter.available }, supporter.unlocked, scope)

    /** The Supporter sheet and Settings' top tile (purchasable builds). */
    val supporterSheet = SupporterSheetStore(supporter, offersAppIcons = supporterPlatform.appIcons != null, scope)

    /** Settings › Appearance's App icon row and picker. */
    val appIconPicker = AppIconPickerStore(appIcons, supporter, scope, ::notify)

    /** Where Settings' donation tile links ([SupporterPlatform.donationUrl]); null where the build has no donation tile. */
    val donationUrl: String? = supporterPlatform.donationUrl

    /** The theme, the effective form factor (Force TV mode), the card settings and whether this is a car's display. */
    val appearance: StateFlow<Appearance> = combine(storedAppearance, supporter.unlocked) { stored, unlocked ->
        Appearance.of(stored, platform.formFactor, unlocked, platform.automotive)
    }.stateIn(scope, SharingStarted.Eagerly, Appearance.of(storedAppearance.value, platform.formFactor, supporter.unlocked.value, platform.automotive))

    init {
        scope.launch {
            supporter.init()
            appIcons.refresh()
        }
        scope.launch { graph.foreground.drop(1).filter { it }.collect { supporter.onForeground() } }
    }

    /** The trackers of every profile on this device ([AppGraph.trackers]); they follow the active profile. */
    val trackers: TrackerHub get() = graph.trackers

    private val platformDownloads = platform.downloads

    /**
     * The downloaded copies offline watch state and play links read, through [downloads]' controller, which is built
     * after the servers; nothing on a device without downloads.
     */
    private val downloadedItems: OfflineWatchDownloads =
        if (platformDownloads == null) NothingDownloaded else DownloadOfflineWatchItems(graph.data.downloadLibrary) { checkNotNull(downloads).controller }

    /**
     * The `plezy://` links the app is handed ([AppLinks]); one handed over before the profiles start (those it was opened
     * with, which [RootSession] hands over once it's built) can name the profile the app starts on.
     */
    val links = AppLinks(scope)

    /** The media servers, the profiles and what reads across them; watched marks reach the active profile's trackers. */
    val servers: AppServers = AppServers(
        graph,
        platform,
        downloadedItems,
        graph.trackers.watchMarks { servers.profiles.active.value?.id },
        graph.trackers.profileWatchMarks,
        links::startupProfile,
        links::settleStartupProfile,
    )

    private val liveTvDefaultFavorites: StateFlow<Boolean> = graph.data.deviceSettings.observe(AppSettings.liveTvDefaultFavorites)
        .stateIn(scope, SharingStarted.Eagerly, AppSettings.liveTvDefaultFavorites.default)

    /** Plebz: the active profile's favourite-channel order, as Live TV keeps it. */
    private suspend fun liveTvFavoriteOrder(): List<String> =
        profiles.active.value?.let { graph.data.profileSettings.value(profileUserScope(it.id), ProfileSettings.liveTvFavoriteOrder) }.orEmpty()

    /** Plebz: the active profile's channel layout (renames, hidden channels, order), as Live TV keeps it. */
    private suspend fun liveTvChannelLayout(): com.edde746.plezy.livetv.LiveTvChannelLayout =
        com.edde746.plezy.livetv.LiveTvChannelLayout.decode(
            profiles.active.value?.let { graph.data.profileSettings.value(profileUserScope(it.id), ProfileSettings.liveTvChannelLayout) },
        )

    /** Plebz: a Live TV image, a server's [path] or an IPTV logo's own address. */
    fun liveTvArtwork(serverId: String?, path: String?, kind: com.edde746.plezy.image.ImageKind): com.edde746.plezy.image.Artwork? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return com.edde746.plezy.image.Artwork.fixed(path)
        return com.edde746.plezy.image.Artwork.of(ServerId.tryParse(serverId)?.let(servers.store::client), path, kind)
    }

    /** Plebz: Live TV was opened since the "Jetzt live" row last loaded: its favourites or layout may have changed. */
    private var liveTvVisited = false

    /**
     * Plebz: the home screen's "Jetzt live" row: favourite channels and what is on them, while its switch is on. Made
     * with Home's store, so nothing loads (or follows the setting) before Home is there.
     */
    val liveNow: com.edde746.plezy.livetv.LiveNowRow by lazy {
        com.edde746.plezy.livetv.LiveNowRow(
            servers = { liveTvServerStandIns(servers.store.liveTvServers()) },
            loadFavoriteOrder = ::liveTvFavoriteOrder,
            loadChannelLayout = ::liveTvChannelLayout,
            enabled = graph.data.deviceSettings.observe(AppSettings.showLiveNowRow),
            visible = graph.foreground,
            scope = scope,
            // Plebz: today's games of the leagues on show, while the Sport tab is on.
            loadGames = {
                val settings = graph.data.deviceSettings
                if (!settings.value(AppSettings.showSportTab)) {
                    emptyList()
                } else {
                    val leagues = com.edde746.plezy.sport.SportLeagueLayout.decode(settings.value(AppSettings.sportLeagueLayout)).visible
                    val byLeague = leagues.associateWith { league -> runCatching { sportRepository.current(league)?.matches }.getOrNull().orEmpty() }
                    val at = kotlin.time.Clock.System.now().epochSeconds
                    // Plebz: goals since the last look, noticed once with the Sport page (one watch for both).
                    val goals = sportGoals.observe(byLeague.values.flatten(), at)
                    com.edde746.plezy.livetv.liveNowGames(byLeague, at).map { game -> goals[game.match.id]?.let { game.copy(goal = it) } ?: game }
                }
            },
            hasSources = servers.store.state.map { it.hasLiveTv },
        )
    }

    /** Plebz: where the home spotlight's games air, by game, with when (kept as the Sport stage keeps them). */
    private val plebzSpotlightBroadcasts = HashMap<Int, Pair<Long, com.edde746.plezy.sport.SportBroadcastResult>>()

    /**
     * Plebz: what the home screen's spotlight shows beside a game of "Jetzt live" (card [cardId]): the game as the
     * provider has it now, the table around its clubs (live while it is played) and the broadcast to name. [withBroadcast]
     * false answers without searching the guide (the first, quick answer).
     */
    suspend fun plebzSportSpotlight(cardId: String, withBroadcast: Boolean): com.edde746.plezy.sport.SportSpotlightGame? {
        val (league, matchId) = com.edde746.plezy.sport.liveNowGameCardKey(cardId) ?: return null
        val current = runCatching { sportRepository.current(league) }.getOrNull() ?: return null
        val match = current.matches.firstOrNull { it.id == matchId } ?: return null
        val now = kotlin.time.Clock.System.now().epochSeconds
        // Plebz: the table and the guide search off the main thread (the home row's steps stay smooth); the cache stays here.
        // The repository is asked here, as the Sport page asks it (its caches are not shared across threads).
        val excerpt = if (league.hasTable) {
            val table = runCatching { sportRepository.table(league, current.season) }.getOrNull().orEmpty()
            val season = if (match.isLive(now)) runCatching { sportRepository.season(league, current.season) }.getOrNull().orEmpty() else emptyList()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val rows = com.edde746.plezy.sport.sportLiveTable(table, current.matches, season, now)
                    ?: table.map { com.edde746.plezy.sport.SportLiveRow(it) }
                com.edde746.plezy.sport.sportTableExcerpt(rows, listOf(match.home.id, match.away.id))
            }
        } else {
            emptyList()
        }
        val broadcast = if (!withBroadcast || match.isFinished) {
            null
        } else {
            val kept = plebzSpotlightBroadcasts[matchId]?.takeIf { now - it.first < com.edde746.plezy.presentation.sport.SportStore.STAGE_WATCH_KEPT }?.second
            val result = kept
                ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { sportFinder.search(match, league) }.getOrNull() }
                    ?.also { plebzSpotlightBroadcasts[matchId] = now to it }
            result?.best()
        }
        return com.edde746.plezy.sport.SportSpotlightGame(match, league, excerpt, broadcast)
    }

    /** Plebz: the user's TMDB key and the fill-in of clear logos and summaries the servers lack (Plebz 2.x's). */
    val plebzTmdbKey = com.edde746.plezy.tmdb.TmdbKey(graph.secrets)
    // Read once at the start and then told by Services → TMDB, not observed: every observer reruns a query on each
    // settings write while a video plays (AppSessionPlayTest's budget).
    private val plebzTmdbOn = MutableStateFlow(false)
    val plebzTmdb = com.edde746.plezy.tmdb.TmdbFillInService(
        clientFor = { com.edde746.plezy.tmdb.TmdbClient(graph.http, it) },
        enabled = { plebzTmdbOn.value },
        credential = { plebzTmdbKey.value.value },
        // The interface language first, English second: an English logo still beats plain text.
        languages = { serviceLanguage().substringBefore('-').let { if (it == "en") listOf("en") else listOf(it, "en") } },
        externalIds = { serverId, itemId -> servers.manager.client(ServerId(serverId))?.fetchExternalIds(itemId) },
        store = com.edde746.plezy.tmdb.FileTmdbFillInStore(graph.filesDirectory),
        scope = scope,
    )

    /** Plebz: a series' description for its episodes without one: the server's, else TMDB's where the user has a key. */
    val plebzSeriesSummaries = com.edde746.plezy.presentation.browse.PlebzSeriesSummaries { ref ->
        val client = checkNotNull(servers.manager.client(ServerId(ref.serverId))) { "The server isn't connected" }
        val series = checkNotNull(client.fetchItem(ref.seriesId)) { "The series wasn't found" }
        series.summary?.takeIf { it.isNotBlank() }
            ?: com.edde746.plezy.tmdb.TmdbSubject.forItem(series)?.let { plebzTmdb.resolve(it).summary }
    }

    init {
        scope.launch {
            plebzTmdbOn.value = graph.data.deviceSettings.value(AppSettings.tmdbFillIn)
            plebzTmdbKey.load()
            plebzTmdb.warmUp()
        }
        scope.launch { plebzTmdbOn.collect { plebzTmdb.changed() } }
        scope.launch { plebzTmdbKey.value.collect { plebzTmdb.changed() } }
    }

    /** Plebz: the Sport destination's data (OpenLigaDB), its crest fallback and its broadcast search, one each per run. */
    val sportRepository: com.edde746.plezy.sport.SportRepository by lazy {
        com.edde746.plezy.sport.SportRepository(com.edde746.plezy.sport.OpenLigaDbClient(graph.http), now = { kotlin.time.Clock.System.now().epochSeconds })
    }
    val sportCrests: com.edde746.plezy.sport.SportCrestFallback by lazy { com.edde746.plezy.sport.SportCrestFallback(graph.http) }
    /** Plebz: the goals the Sport page and the home screen have seen, one watch for both. */
    val sportGoals = com.edde746.plezy.sport.SportGoalWatch()
    private val sportFinder by lazy {
        com.edde746.plezy.sport.SportBroadcastFinder({ liveTvServerStandIns(servers.store.liveTvServers()) }, ::liveTvChannelLayout)
    }

    /** Plebz: the Sport page's store, kept for the session (each league keeps what it loaded). */
    val sport: com.edde746.plezy.presentation.sport.SportStore by lazy {
        val settings = graph.data.deviceSettings
        com.edde746.plezy.presentation.sport.SportStore(
            sportRepository,
            sportFinder,
            layout = settings.observe(AppSettings.sportLeagueLayout).map(com.edde746.plezy.sport.SportLeagueLayout::decode),
            favouriteClub = settings.observe(AppSettings.sportFavouriteClub),
            saveLayout = { settings.set(AppSettings.sportLeagueLayout, it.encode()) },
            tune = { broadcast, channels -> tuneLiveNow(broadcast.channel, channels) },
            parentScope = scope,
            // Plebz: the stage's "Erinnern" sets the guide's own reminders.
            reminders = reminders,
            goals = sportGoals,
        )
    }

    /** Plebz: a channel tuned from the "Jetzt live" row, zapping through [channels]. */
    private fun tuneLiveNow(channel: LiveTvChannel, channels: List<LiveTvChannel>) {
        scope.launch {
            val liveServers = liveTvServerStandIns(servers.store.liveTvServers())
            when (val result = liveTvLaunch(liveServers.entries, liveServers::client, channel, channels)) {
                is LiveTvLaunchResult.Ready -> playLive(result.launch)
                is LiveTvLaunchResult.Failed -> links.report(result.message)
            }
        }
    }

    /** Plebz: the programme reminders set in the guide, on this device (Plebz 2.x's). */
    val reminders = ProgramReminders(
        read = { graph.data.deviceSettings.value(AppSettings.programReminders) },
        write = { graph.data.deviceSettings.set(AppSettings.programReminders, it) },
        parentScope = scope,
    )

    /** Plebz: brings a reminder up over everything as its programme is about to start. */
    val reminderHost = ProgramReminderHost(
        reminders,
        graph.foreground,
        scope,
        takeFired = { platform.reminderNotifications?.takeFired().orEmpty() },
    )

    /**
     * Plebz: a reminder's channel tuned, as the guide tunes it: among the Live TV screen's channels while it is open,
     * else its source's. Replaces whatever plays.
     */
    fun tuneReminder(reminder: ProgramReminder) {
        reminderHost.dismiss()
        scope.launch {
            val liveServers = liveTvServerStandIns(servers.store.liveTvServers())
            val shown = (navigator.retained(Route.LiveTv, LIVE_TV) as? LiveTvScreen)?.screen?.state?.value?.channels.orEmpty()
            val channels = shown.takeIf { list -> list.any { it.scopeKey == reminder.channelScopeKey } }
                ?: ServerId.tryParse(reminder.channelScopeKey.substringBefore('\u0000'))?.let { liveServers.channelsOf(it) }.orEmpty()
            val channel = channels.firstOrNull { it.scopeKey == reminder.channelScopeKey }
            if (channel == null) {
                links.report(T.plebzLiveTv.reminderChannelGone(channel = reminder.channelTitle))
                return@launch
            }
            // Over the guide it zaps through the guide's group, as the guide's own tune.
            val group = shownLiveTv()?.takeIf { navigator.stacks.value.current.lastOrNull { it != Route.Player } == Route.LiveTv }?.screen?.state?.value?.selectedGroup
            when (val result = liveTvLaunch(liveServers.entries, liveServers::client, channel, channels, group = group)) {
                is LiveTvLaunchResult.Ready -> playLive(result.launch)
                is LiveTvLaunchResult.Failed -> links.report(result.message)
            }
        }
    }

    /**
     * The downloads; null on a device without them (Apple TV: [AppPlatform.downloads] is null). The item playing
     * ([playingKey]) is protected from auto-removal.
     */
    val downloads: AppDownloads? = platformDownloads?.let {
        AppDownloads(graph, it, platform.notificationPermission, servers, playingItemKey = { playingKey.value }) { url -> WebUrl.isWeb(url) && platform.openUrl(url) }
    }

    /** Plebz: the servers' own rule on downloads (Plex's `allowSync`, Jellyfin's policy), asked as each comes online. */
    val plebzDownloadPermissions = com.edde746.plezy.downloads.DownloadPermissions()

    init {
        downloads?.controller?.let { controller ->
            controller.serverPermissions = plebzDownloadPermissions
            // The switch on Settings → Downloads, read from the appearance already observed (no extra query per write).
            scope.launch { storedAppearance.collect { controller.offersNewDownloads.value = it.showDownloads } }
            scope.launch {
                servers.manager.changes
                    .onStart { emit(Unit) }
                    .map { servers.manager.onlineClients.keys }
                    .distinctUntilChanged()
                    .collect { plebzDownloadPermissions.refreshAll(servers.manager.onlineClients.values.toList()) }
            }
        }
    }

    /** Downloads' store, kept with its route; null without downloads. */
    fun downloadsStore(): DownloadsStore? = downloads?.let { d ->
        navigator.retain(Route.Downloads, "downloads", { d.downloadsStore(scope) { cardOptions.value } }, DownloadsStore::release)
    }

    /** The sync rules screen's store, kept while its route is on a stack; null without downloads. */
    fun syncRulesStore(): SyncRulesStore? = downloads?.let { d ->
        navigator.retain(Route.SyncRules, "syncRules", { d.syncRulesStore(scope) }, SyncRulesStore::release)
    }

    /** Settings → Downloads location, for as long as the session runs; null without downloads. */
    val downloadLocation: DownloadLocationModel? by lazy { downloads?.location(scope) }

    /** The profiles: [ProfileServices.profiles], the [ProfileServices.active] one and its [ProfileServices.bindState]. */
    val profiles: ProfileServices get() = servers.profiles

    /** The active profile's Seerr account; a Plex sign-in and its re-auth take the profile's Plex token. */
    val seerr = SeerrAccounts(
        graph.http,
        graph.secrets,
        scope,
        plexToken = { activePlexToken()?.token },
        language = ::serviceLanguage,
        dispatcher = graph.requestDispatcher,
    )

    /** Removing profiles, connections and accounts with their downloads and integrations. */
    private val removal = ProfileRemoval(profiles, graph.data, downloads?.controller, seerr)

    private val catalog = CatalogSources(
        trackerBindings = profiles.active.map { it?.id }.distinctUntilChanged()
            .flatMapLatest { id -> id?.let(graph.trackers.accounts::bindings) ?: flowOf(emptyList()) },
        seerrClient = seerr.client,
        plexSession = ::plexDiscoverSession,
        settings = graph.data.profileSettings,
        isTv = appearance.value.tv,
        trackerSource = ::trackerCatalogSource,
        // Plebz: keep Discover's destination shelves (streaming providers, genres, awards).
        plexSource = { session, imageVariants ->
            PlexCatalogSource(PlexDiscoverClient(session, graph.http, ::serviceLanguage), imageVariants, includeDestinationShelves = true)
        },
        // Plebz: the tiles' episode facts, where the setting asks for them.
        seerrSource = { client -> SeerrCatalogSource(client) { graph.data.deviceSettings.value(AppSettings.seerrCardEpisodeFacts) } },
        parentScope = scope,
    )

    /** Plebz: the titles the active profile's watchlist keeps in the app, for providers that don't know them. */
    private val plebzLocalWatchlist = com.edde746.plezy.catalog.matching.PlebzLocalWatchlist(
        graph.data.profileSettings,
        profiles.active.map { active -> active?.let { profileUserScope(it.id) } }.distinctUntilChanged(),
        graph.clock,
        scope,
    )

    /** The active profile's connected catalog sources and the one Explore shows. */
    val catalogSources: StateFlow<CatalogSourcesState> = catalog.state

    /** The profile whose Seerr account and catalog sources are bound: the active one, once its accounts are read. */
    private val boundProfile = MutableStateFlow<String?>(null)

    /** Matches catalog titles to the active profile's libraries; one per profile, so no profile sees another's copies. */
    private var matcher: CatalogLibraryMatcher? = null

    init {
        scope.launch {
            profiles.active.map { it?.id }.distinctUntilChanged().collect { profileId ->
                matcher?.dispose()
                matcher = CatalogLibraryMatcher(servers.aggregation.libraryCopyLookup(), servers.store.state, scope)
                seerr.onActiveProfileChanged(profileId)
                catalog.onActiveProfileChanged(profileId)
                boundProfile.value = profileId
            }
        }
        scope.launch {
            profiles.bindState.map { it.binding }.distinctUntilChanged().collect { catalog.onProfileBindingStateChanged(it) }
        }
    }

    /** The app started offline ([startOffline]) and no visible server has connected since. */
    private val offlineUntilConnected = MutableStateFlow(false)

    /**
     * The startup bind failed and no server is online: the app starts offline and stays so until a visible server
     * connects, whatever offline mode says meanwhile.
     */
    internal fun startOffline() {
        offlineUntilConnected.value = !servers.store.state.value.hasConnectedServers
    }

    init {
        scope.launch {
            servers.store.state.collect { if (it.hasConnectedServers) offlineUntilConnected.value = false }
        }
    }

    /** Whether the active profile's servers offer Live TV, kept per profile across launches for the chrome's start. */
    private val liveTv = KnownLiveTv(
        profiles.active.map { it?.id }.stateIn(scope, SharingStarted.Eagerly, profiles.active.value?.id),
        servers.store.state,
        profiles.bindState,
        load = { id -> graph.data.profileSettings.value(profileUserScope(id), ProfileSettings.liveTvOffered) },
        save = { id, hasLiveTv -> graph.data.profileSettings.set(profileUserScope(id), ProfileSettings.liveTvOffered, hasLiveTv) },
        scope = scope,
    )

    /** Home's chip row of the active profile's libraries, kept per profile across launches for Home's first frame. */
    private val libraryRow = KnownLibraryRow(
        profiles.active.map { it?.id }.stateIn(scope, SharingStarted.Eagerly, profiles.active.value?.id),
        combine(servers.libraries.state, servers.hiddenLibraries.state, servers.store.state, profiles.bindState, ::librariesAnswer)
            .stateIn(
                scope, SharingStarted.Eagerly,
                librariesAnswer(servers.libraries.state.value, servers.hiddenLibraries.state.value, servers.store.state.value, profiles.bindState.value),
            ),
        load = { id -> graph.data.profileSettings.value(profileUserScope(id), ProfileSettings.homeLibraryRow)?.map { it.shortcut() } },
        save = { id, libraries -> graph.data.profileSettings.set(profileUserScope(id), ProfileSettings.homeLibraryRow, libraries.map { it.remembered() }) },
        scope = scope,
    )

    /**
     * Offline: offline mode ([com.edde746.plezy.servers.OfflineModeStore]: no server the profile sees is reachable), an
     * offline start no server has ended yet, or a development session's offline switch ([AppGraph.offlineHeld]). The
     * device's network is not part of it: a server on loopback or a LAN without internet answers with no network
     * reported. Live TV as [liveTv] knows it; Explore once the active profile's catalog sources are bound.
     */
    private val availability: StateFlow<ShellAvailability> =
        combine(
            combine(servers.offlineMode.isOffline, offlineUntilConnected, graph.offlineHeld) { mode, start, held -> mode || start || held },
            liveTv.state,
            storedAppearance,
            catalog.state,
            combine(boundProfile, profiles.active) { bound, active -> bound == active?.id },
            ::shellAvailability,
        ).stateIn(
            scope,
            SharingStarted.Eagerly,
            shellAvailability(
                servers.offlineMode.isOffline.value || offlineUntilConnected.value || graph.offlineHeld.value,
                liveTv.state.value,
                storedAppearance.value,
                catalog.state.value,
                boundProfile.value == profiles.active.value?.id,
            ),
        )

    private fun shellAvailability(offline: Boolean, liveTv: LiveTvOffer, stored: AppearanceSettings, sources: CatalogSourcesState, sourcesBound: Boolean) =
        ShellAvailability(
            offline = offline,
            hasLiveTv = liveTv.hasLiveTv,
            hasExplore = sources.hasAnySource && stored.showExploreTab,
            // Plebz: the Sport destination.
            hasSport = stored.showSportTab,
            // Plebz: the switch on Settings → Downloads.
            hasDownloads = stored.showDownloads,
            // Plebz: the Merkliste place while a connected service has a watchlist.
            hasWatchlist = sources.watchlistCapableSources.isNotEmpty(),
            // Offline, neither shows whatever the servers answer.
            decided = offline || liveTv.decided && sourcesBound,
        )

    /**
     * Returns once the chrome's destinations are decided ([ShellAvailability.decided]), so it shows them whole from its
     * first frame, and Home's chip row is known as well as it can be ([KnownLibraryRow.awaitKnown]), so Home's first
     * frame has its chips and its loading shelves' shapes; or once a PIN is asked, which shows over the app.
     */
    internal suspend fun awaitShellDecided() {
        combine(availability, onboarding.pin.request) { availability, pin -> availability.decided || pin != null }.first { it }
        libraryRow.awaitKnown()
    }

    /**
     * Entering the app from the sign-in or the required picker: returns once the active profile's screens are up, its
     * chrome's destinations decided and, its servers answered, its libraries in ([shortcutsSettled]), so the chrome and
     * Home's library row show whole from their first frame; or once a PIN is asked, which shows over the app.
     */
    private suspend fun awaitEntry() {
        val id = profiles.active.value?.id ?: return
        awaitScreensFor(id)
        combine(availability, servers.libraries.state, servers.store.state, profiles.bindState, onboarding.pin.request) { availability, libraries, servers, bind, pin ->
            val noServer = !bind.unsettled && !servers.hasConnectedServers
            pin != null || availability.decided && (noServer || shortcutsSettled(libraries, servers, bind))
        }.first { it }
    }

    /** The shell is offline ([ShellAvailability.offline]). */
    val offline: Boolean get() = availability.value.offline

    private val mutableProfileSession = MutableStateFlow(0)

    /**
     * Counts the active profile's changes: the UIs key the app's screens on it, so a switch starts every screen anew for
     * the new profile ([PlezyNavigator.restart]), as a fresh start would.
     */
    val profileSession: StateFlow<Int> = mutableProfileSession.asStateFlow()

    /** The profile whose screens are up: the session's first one, then each switched to once its screens restarted. */
    private val screensProfile = MutableStateFlow<String?>(null)

    /**
     * Returns once the screens are [profileId]'s. A switch's restart ([PlezyNavigator.restart]) comes after
     * [ProfileServices.switchProfile] returns, so a screen opened right after a switch waits here first, or the restart
     * takes it off again.
     */
    suspend fun awaitScreensFor(profileId: String) {
        screensProfile.first { it == profileId }
    }

    /** Plebz: pushed Explore pages' loaded content, for the way back from a detail page ([PlebzPageCache]). */
    val plebzPageCache = PlebzPageCache()

    init {
        scope.launch {
            // The first hydrated profile is the one the session starts with; each later one is a switch. A switch from
            // no profile (a first sign-in, a profile a later read found) leaves no profile's video behind: a video open
            // then (a URL's) plays on over the screens started anew.
            profiles.hydrated.first { it }
            var last = profiles.active.value?.id
            screensProfile.value = last
            profiles.active.map { it?.id }.distinctUntilChanged().drop(1).collect { id ->
                val fromNone = last == null
                last = id
                // One Plex Home user's cached answers never serve the next.
                graph.data.apiCache.clearVolatile()
                plebzPageCache.clear()
                // A play still opening was the last profile's: it opens nothing in this one's screens.
                if (!fromNone) playbacks.stop()
                // The new profile's chrome shows once its destinations are decided and its Home's chip row is known:
                // the screens restart for it then. The sign-in's or required picker's flow belongs to no profile: it
                // stays, to enter the app ([Onboarding]).
                availability.first { it.decided }
                libraryRow.awaitKnown()
                val gated = onboarding.gated
                navigator.restart { gated || it is Route.ProfilePicker || fromNone && it == Route.Player }
                mutableProfileSession.value++
                screensProfile.value = id
            }
        }
        scope.launch {
            // A rebind of the profile already bound settling: the screens load again.
            val settles = RebindSettles()
            combine(profiles.active.map { it?.id }, profiles.bindState.map { it.binding }, ::Pair).distinctUntilChanged().collect { (id, binding) ->
                if (settles.onState(id, binding)) invalidateScreens()
            }
        }
    }

    /**
     * Ctrl/Cmd+R: the shown destination's content loads again, keeping what shows meanwhile (Home, Libraries, Live TV,
     * Explore, Search). False when the shown screen has nothing to refresh.
     */
    fun manualRefresh(): Boolean = refreshContent(navigator.stacks.value.shown.route)

    /** Every content destination's screen loads again (a stale resume, a rebind). */
    private fun refreshContentTabs() {
        for (destination in TopLevelDestination.entries) refreshContent(destination.route)
    }

    private fun refreshContent(route: Route): Boolean {
        when (val store = navigator.retained(route, contentKey(route) ?: return false)) {
            is HomeStore -> store.refresh()
            is LibrariesScreenStore -> store.refresh()
            is LiveTvScreen -> store.screen.perform(LiveTvAction.REFRESH)
            is ExploreStore -> store.refresh()
            is SearchStore -> store.refresh()
            else -> return false
        }
        return true
    }

    private fun contentKey(route: Route): String? = when (route) {
        Route.Home -> HOME
        Route.Libraries -> LIBRARIES
        Route.LiveTv -> LIVE_TV
        Route.Explore -> EXPLORE
        Route.Search -> SEARCH
        else -> null
    }

    /** A same-profile rebind settled: cached answers, libraries, downloads' metadata and the content tabs load again. */
    private suspend fun invalidateScreens() {
        Log.i(TAG) { "the active profile was bound again: reloading the screens" }
        graph.data.apiCache.clearVolatile()
        plebzPageCache.clear()
        servers.hiddenLibraries.refresh()
        servers.libraries.clear()
        scope.launch { servers.libraries.loadLibraries() }
        downloads?.let { scope.launch { it.controller.refreshMetadataFromCache() } }
        // The settle already started Home's pass (Discover loads after each bind): a second one would only repeat it.
        for (destination in TopLevelDestination.entries) {
            if (destination.route != Route.Home || !mutableDiscover.value.isLoadInFlight) refreshContent(destination.route)
        }
    }

    /** Stops the video playing, if any, and closes the player (a link switching the profile, before the switch). */
    private fun stopVideo() {
        playbacks.stop()
        navigator.remove(Route.Player)
    }

    /** The navigation chrome: the destinations it shows, the selected one, back at a root. */
    val shell = ShellStore(
        navigator,
        availability,
        start ?: NavigationTabs.startupOf(storedAppearance.value.startupSection),
        platform.appleTv,
        downloads != null,
        scope,
    )

    /** Waits until [profileId]'s Seerr account and catalog sources are bound. */
    suspend fun awaitAccounts(profileId: String) {
        boundProfile.first { it == profileId }
    }

    /**
     * The Live TV destination's stores, kept while its route is on a stack; null for another route. [use24HourClock] is
     * the platform's clock setting when the screen first opens (the UI passes changes to [LiveTvScreen.setUse24HourClock]).
     */
    fun liveTv(route: Route, use24HourClock: Boolean): LiveTvScreen? {
        if (route != Route.LiveTv) return null
        liveTvVisited = true
        return navigator.retain(route, LIVE_TV, {
            LiveTvScreen(
                servers = liveTvServerStandIns(servers.store.liveTvServers()),
                serverSettings = graph.data.serverSettings,
                play = ::playLive,
                guideTune = ::tuneFromGuide,
                openShowSchedule = { title, serverId -> navigator.navigate(Route.LiveTvShowSchedule(title, serverId.value)) },
                appForeground = graph.foreground,
                favoritesOnly = liveTvDefaultFavorites.value,
                loadFavoriteOrder = ::liveTvFavoriteOrder,
                saveFavoriteOrder = { order ->
                    profiles.active.value?.let { graph.data.profileSettings.set(profileUserScope(it.id), ProfileSettings.liveTvFavoriteOrder, order) }
                },
                isTv = appearance.value.tv || platform.appleTv,
                use24HourClock = use24HourClock,
                parentScope = scope,
                // Plebz: per-profile channel & group layout (rename, hide, reorder) + management sheet.
                loadChannelLayout = ::liveTvChannelLayout,
                saveChannelLayout = { layout ->
                    profiles.active.value?.let {
                        graph.data.profileSettings.set(
                            profileUserScope(it.id),
                            ProfileSettings.liveTvChannelLayout,
                            if (layout.isEmpty) null else layout.encode(),
                        )
                    }
                },
                enableChannelManagement = true,
                reminders = reminders,
            )
        }, LiveTvScreen::close)
    }

    /** A show's upcoming airings ([Route.LiveTvShowSchedule]), kept while its route is on a stack; null for another route. */
    fun liveTvShowSchedule(route: Route, use24HourClock: Boolean): ShowScheduleStore? {
        if (route !is Route.LiveTvShowSchedule) return null
        val serverId = ServerId(route.serverId)
        val liveTvServers = liveTvServerStandIns(servers.store.liveTvServers())
        // The Live TV screen's channels, which What's On opens a schedule over; a schedule opened before them (or without
        // the screen) loads the server's own once its Live TV is known.
        val channels = flow {
            val shown = (navigator.retained(Route.LiveTv, LIVE_TV) as? LiveTvScreen)?.screen?.state?.value?.channels.orEmpty()
            if (shown.isNotEmpty()) {
                emit(shown)
                return@flow
            }
            withTimeoutOrNull(SCHEDULE_SERVER_WAIT) { servers.store.state.first { state -> state.liveTvServers.any { it.serverId == serverId } } }
            emit(liveTvServers.channelsOf(serverId))
        }
        return navigator.retain(route, LIVE_TV_SCHEDULE, {
            ShowScheduleStore(
                showTitle = route.showTitle,
                serverId = serverId,
                channels = channels,
                servers = liveTvServers,
                serverSettings = graph.data.serverSettings,
                play = ::playLive,
                use24HourClock = use24HourClock,
                parentScope = scope,
            )
        }, ShowScheduleStore::release)
    }

    /** Opens the player on a Live TV channel (a tab's tune, a `plezy://live` link). */
    fun playLive(launch: LiveTvLaunch) {
        play(PlayRequest.Live(launch, liveTvServerStandIns(servers.store.liveTvServers())))
    }

    /**
     * Plebz: the TV guide plays a channel in its preview box first (as TiviMate and Plebz 2.x); OK on the channel the
     * preview plays shows the player over that very playback. A phone's or a tablet's guide too, in the band above it
     * (Plebz 2.x, the user's call 2026-12-20). Elsewhere, and off the TV arrangement, it opens the player.
     */
    val guidePreview: Boolean
        get() = PlebzFork.tvArrangement && (appearance.value.tv || platform.formFactor == FormFactor.HANDHELD) &&
            platform.formFactor != FormFactor.DESKTOP && !platform.appleTv

    /** Plebz: the guide's tune ([guidePreview]). */
    fun tuneFromGuide(launch: LiveTvLaunch) {
        // Plebz: with no box on screen (a phone on its side) the tune opens the player.
        if (!guidePreview || cast.sender.casting || !playbacks.hasPreviewHost) return playLive(launch)
        val request = PlayRequest.Live(launch, liveTvServerStandIns(servers.store.liveTvServers()))
        if (playbacks.previewPlays(request)) playbacks.promotePreview(launch.group) else playbacks.play(request, preview = true)
    }

    /** Plebz: shows the player over the guide's preview (a phone's band tapped, the phone turned on its side). */
    fun promotePreview(): Boolean = playbacks.promotePreview(shownLiveTv()?.screen?.state?.value?.selectedGroup)

    /** Plebz: the Live TV destination's stores while its route is on a stack. */
    private fun shownLiveTv(): LiveTvScreen? = navigator.retained(Route.LiveTv, LIVE_TV) as? LiveTvScreen

    /** Plebz: the channel the guide's preview plays, or null. */
    fun previewChannel(): com.edde746.plezy.livetv.LiveTvChannel? = playbacks.previewChannel()

    /** Plebz: the playback is the guide's preview ([guidePreview]). */
    val previewing: StateFlow<Boolean> get() = playbacks.previewing

    /** Plebz: a guide preview box came on screen; call the result as it leaves. */
    fun attachPreviewHost(): () -> Unit = playbacks.attachPreviewHost()

    /** Plebz: Seerr's episode facts switched on or off while Seerr is Explore's source. */
    private fun plebzSeerrFactsChanges(): Flow<Unit> = graph.data.deviceSettings.observe(AppSettings.seerrCardEpisodeFacts)
        .distinctUntilChanged().drop(1).filter { catalog.state.value.active?.id == CatalogSourceId.SEERR }.map { }

    /** The Explore destination's store, kept while its route is on a stack; null for another route. */
    fun explore(route: Route): ExploreStore? {
        if (route != Route.Explore) return null
        return navigator.retain(route, EXPLORE, { ExploreStore(catalog.state, catalog::setActiveSource, scope, yearRanges = plebzYears, reloads = plebzSeerrFactsChanges()) }, ExploreStore::release)
    }

    /**
     * The catalog search screen's store, kept while its route is on a stack; null while the route's source is not
     * connected, or for a route on no stack.
     */
    fun catalogSearch(route: Route.CatalogSearch): CatalogSearchStore? {
        val source = catalog.state.value.connected.firstOrNull { it.id == route.source } ?: return null
        return navigator.retain(route, CATALOG_SEARCH, { CatalogSearchStore(source, scope) }, CatalogSearchStore::release)
    }

    /**
     * The View All grid's store of an Explore shelf, kept while its route is on a stack; null while Explore is on no
     * stack or no longer shows the shelf (its source was switched), or for a route on no stack.
     */
    fun exploreRow(route: Route.ExploreRow): ExploreRowStore? {
        val explore = explore(Route.Explore) ?: return null
        val row = (explore.state.value.body as? ExploreBody.Rows)?.rows?.firstOrNull { it.hub.id == route.hubId } ?: return null
        return navigator.retain(route, EXPLORE_ROW, { ExploreRowStore(row, explore::loadAll, scope) }, ExploreRowStore::release)
    }

    /**
     * The Libraries destination's store (the screen and the rail's Libraries section), kept while its route is on a
     * stack.
     */
    fun libraries(): LibrariesScreenStore? = navigator.retain(Route.Libraries, LIBRARIES, {
        LibrariesScreenStore(
            libraries = servers.libraries,
            hidden = servers.hiddenLibraries,
            prefs = graph.data.libraryPrefs,
            settings = graph.data.deviceSettings,
            clientFor = { library -> ServerId.tryParse(library.serverId)?.let(servers.manager::client)?.let(libraryClient) },
            libraryEvents = servers.libraryContent.events,
            watchStates = servers.watchStates.events,
            deletions = servers.deletions.events,
            removals = servers.removals.events,
            refreshes = servers.libraryRefresh.events,
            visible = navigator.covered(Route.Libraries).map { !it },
            navigate = navigator::navigate,
            activate = { mediaActions.open(it, playDirectly = false) },
            plebzVisible = servers.plebzHidden::visible,
            playback = { request ->
                when (request) {
                    is LibraryPlayRequest.ShuffleLibrary -> if (request.library.kind == MediaKind.ARTIST) {
                        musicScreens.shuffleLibrary(request.library)
                        null
                    } else {
                        playQueues.launchShuffledLibrary(request.library)
                    }
                    is LibraryPlayRequest.Folder -> playQueues.launchFolder(request.folder, request.shuffle)
                    is LibraryPlayRequest.Track -> {
                        scope.launch { music.playTrackWithAlbumContext(request.track, ServerId.tryParse(request.track.serverId)?.let(servers.manager::client)) }
                        null
                    }
                }
            },
            menu = mediaActions.menu,
            canAdminister = { library ->
                val server = ServerId.tryParse(library.serverId)
                server != null && isAdminActionAllowed(servers.manager.isOwnerOrAdmin(server), library.backend, profiles.active.value)
            },
            notify = mediaActions.menu::show,
            parentScope = scope,
        )
    }, LibrariesScreenStore::close)

    /**
     * The user picked the library [globalKey] (a sidebar's library row, Home's library shortcut): it is selected and
     * Libraries shows, its stack as it was left only while that stands for this library ([ShellStore.selectLibrary]).
     */
    fun pickLibrary(globalKey: String) {
        val store = libraries()
        val stacks = navigator.stacks.value
        val standsFor = stacks.stack(TopLevelDestination.LIBRARIES)?.let { stack ->
            val state = store?.state?.value
            TopLevelDestination.highlightedLibrary(stack, shell.state.value.destinations, state?.libraries.orEmpty(), stacks.libraries, state?.selected)
        }
        store?.selectLibrary(globalKey)
        shell.selectLibrary(globalKey, standsFor?.globalKey)
    }

    /**
     * The catalog detail screen's store, kept while its route is on a stack, around the [host] its first call gives; null
     * for a route on no stack. The connected trackers score the title, except the one whose catalog it came from.
     */
    fun catalogDetail(route: Route.CatalogDetail, host: CatalogDetailHost): CatalogDetailStore? = navigator.retain(
        route,
        CATALOG_DETAIL,
        { newCatalogDetailStore(route.item, host, scope) },
        CatalogDetailStore::release,
    )

    /** A catalog title's detail store under [parent]; Plebz: shared by the Explore detail and a library title's info sheet. */
    private fun newCatalogDetailStore(item: CatalogItem, host: CatalogDetailHost, parent: kotlinx.coroutines.CoroutineScope): CatalogDetailStore {
        val matcher = checkNotNull(matcher) { "No profile is bound yet" }
        return CatalogDetailStore(
            opening = item,
            sources = catalog.state,
            seerrPermissions = seerr.permissions,
            seerrRequestBlock = { kind, tmdbId -> seerr.client.value?.let { seerrRequestBlock(it, kind, tmdbId) } },
            seerrRequested = seerrRequested,
            matchLibrary = matcher::match,
            expectedServerIds = { matcher.expectedServerIds },
            clients = servers.manager,
            libraries = servers.libraries.state.map { it.libraries },
            communityRatings = { title -> titleRatings(title) },
            host = host,
            parentScope = parent,
            copyPreference = plebzBestCopy,
            dolbyVisionDisabled = { cardOptions.value.dolbyVisionDisabled },
            friendsWatched = ::plebzFriendsWatched,
        )
    }

    /**
     * Plebz: the Explore entry (Plex Discover's) of the movie or show a library detail [route] shows, for its info sheet,
     * which then carries what Explore's does; null where Discover isn't connected, doesn't know the title, or the route
     * names neither (an episode). A season stands for its show, as its page does.
     */
    suspend fun plebzCatalogItemOf(route: Route.MediaDetail): CatalogItem? {
        val source = catalog.state.value.connected.firstOrNull { it.id == com.edde746.plezy.catalog.CatalogSourceId.PLEX } ?: return null
        val client = servers.manager.client(route.serverId) ?: return null
        return try {
            var media = client.fetchItem(route.itemId) ?: return null
            if (media.kind == MediaKind.SEASON) media = media.parentId?.let { client.fetchItem(it) } ?: return null
            if (media.kind != MediaKind.MOVIE && media.kind != MediaKind.SHOW) return null
            val external = client.fetchExternalIds(media.id)
            val fromGuid = com.edde746.plezy.presentation.home.PlebzFriendsFeed.discoverIdFromGuid(media.guid)
            val ids = if (fromGuid != null) {
                com.edde746.plezy.catalog.CatalogItemIds(plex = fromGuid, imdb = external.imdb, tmdb = external.tmdb, tvdb = external.tvdb)
            } else {
                source.resolveItemIds(media.kind, external) ?: return null
            }
            if (ids.plex == null) return null
            CatalogItem(source = source.id, kind = media.kind, title = media.title.orEmpty(), ids = ids, year = media.year)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "No Explore entry for ${route.itemId}" }
            null
        }
    }

    /** Plebz: [item]'s detail store for a library title's info sheet, under [parent] (released with it). */
    fun plebzCatalogInfo(item: CatalogItem, host: CatalogDetailHost, parent: kotlinx.coroutines.CoroutineScope): CatalogDetailStore =
        newCatalogDetailStore(item, host, parent)

    /**
     * The connected trackers' community scores of a catalog [item], each tracker looking it up by the item's ids merged
     * with what its own catalog resolves them to.
     */
    private fun titleRatings(item: CatalogItem): Flow<List<MediaRatingSource>> {
        val profileId = profiles.active.value?.id ?: return flowOf(emptyList())
        return graph.trackers.ratings.forCatalogTitle(
            profileId,
            item.kind,
            item.ids.toTitleIds(),
            ownService = TrackerService.entries.firstOrNull { it.catalogSourceId == item.source },
            resolveIds = { service ->
                catalog.state.value.connected.firstOrNull { it.id == service.catalogSourceId }
                    ?.resolveItemIds(item.kind, item.ids.toExternalIds())?.toTitleIds()
            },
        )
    }

    /** A tracker account's catalog, over the library's account client so it shares the account's session. */
    private fun trackerCatalogSource(binding: TrackerBinding): CatalogSource {
        val provider = binding.provider
        val fribb = FribbIndexSource { graph.animeMappings.indexes().fribb }
        return when (provider) {
            is TraktProvider -> TraktCatalogSource(provider.client(binding.credentials))
            is SimklProvider -> SimklCatalogSource(provider.client(binding.credentials), provider::publicData)
            is MdblistProvider -> MdblistCatalogSource(provider.client(binding.credentials))
            is MalProvider -> MalCatalogSource(provider.client(binding.credentials), fribb)
            is AnilistProvider -> AnilistCatalogSource(provider.client(binding.credentials), fribb)
            else -> error("${binding.service.id} has no catalog source")
        }
    }

    /** A catalog card's menu around [host]; an entry's work runs in the session, outliving the menu it was picked in. */
    fun catalogMenu(host: CatalogDetailHost): CatalogItemMenu = CatalogItemMenu(catalog.state, host, scope)

    /** The TMDB ids of the requests sent from the request sheet: the details showing them ask Seerr again. */
    private val seerrRequested = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    /**
     * The request sheet's store for the connected Seerr account, kept while its route is on a stack; null while Seerr
     * is not connected, or for a route on no stack.
     */
    fun seerrRequest(route: Route.SeerrRequest): SeerrRequestStore? {
        val client = seerr.client.value ?: return null
        return navigator.retain(
            route,
            SEERR_REQUEST,
            {
                SeerrRequestStore(route.tmdbId, route.kind, route.title, client, seerr.client, seerr.permissions, scope) {
                    seerrRequested.tryEmit(route.tmdbId)
                }
            },
            SeerrRequestStore::release,
        )
    }

    /** Plebz: whether Explore offers its Friends page: a Plex account is connected and friends' activity is on. */
    val plebzFriendsOffered: StateFlow<Boolean> by lazy {
        combine(plebzFriendsOn, graph.data.deviceSettings.observe(AppSettings.showFriendsPage)) { feed, page -> feed != null && page }
            .stateIn(scope, SharingStarted.Eagerly, false)
    }

    /** Plebz: the Friends page's store, kept while its route is on a stack; null for a route on no stack. */
    fun plebzFriendsPage(route: Route): com.edde746.plezy.presentation.explore.PlebzFriendsPageStore? {
        if (route != Route.PlebzFriends) return null
        return navigator.retain(
            route,
            PLEBZ_FRIENDS,
            { com.edde746.plezy.presentation.explore.PlebzFriendsPageStore(plebzFriendsOn, scope) },
            com.edde746.plezy.presentation.explore.PlebzFriendsPageStore::release,
        )
    }

    /** Plebz: this run's answer to the trailer stage's questions; asked again on the next start (Plebz 2.x's). */
    private var plebzTrailerStageSelection: com.edde746.plezy.presentation.trailerstage.TrailerStageSelection? = null

    /**
     * Plebz: the trailer stage's store, kept while its route is on a stack; null for a route on no stack. It draws from
     * the shown film and series libraries and plays on the video plane under its own controls.
     */
    fun plebzTrailerStage(route: Route): com.edde746.plezy.presentation.trailerstage.PlebzTrailerStageStore? {
        if (route != Route.PlebzTrailerStage) return null
        return navigator.retain(
            route,
            PLEBZ_TRAILER_STAGE,
            {
                val libraries = combine(servers.libraries.state, servers.hiddenLibraries.state, servers.store.state) { libraries, hidden, _ ->
                    com.edde746.plezy.presentation.trailerstage.TrailerStageQueue.librariesFrom(libraries.libraries, hidden.hiddenLibraryKeys, ::plebzClientOf)
                }.distinctUntilChanged { old, new -> old.map { it.client to it.libraryId } == new.map { it.client to it.libraryId } }
                com.edde746.plezy.presentation.trailerstage.PlebzTrailerStageStore(
                    settings = graph.data.deviceSettings,
                    libraries = libraries,
                    player = plebzStagePlayer,
                    remembered = plebzTrailerStageSelection,
                    remember = { plebzTrailerStageSelection = it },
                    openDetail = { item -> com.edde746.plezy.presentation.browse.detailRouteOf(item)?.let(navigator::navigate) },
                    foreground = graph.foreground,
                    parentScope = scope,
                )
            },
            com.edde746.plezy.presentation.trailerstage.PlebzTrailerStageStore::release,
        )
    }

    /** Plebz: the trailer stage's way to the app's one player: URL plays on the video plane, never the player screen. */
    private val plebzStagePlayer = object : com.edde746.plezy.presentation.trailerstage.TrailerStagePlayer {
        override fun play(url: String) = playbacks.play(PlayRequest.Url(url), stage = true)

        override fun stop() = playbacks.stopStage()

        override fun setPaused(paused: Boolean) {
            playbacks.active.value?.takeIf { it.onStage }?.engine?.setPaused(paused)
        }

        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        override fun playback(url: String): Flow<com.edde746.plezy.presentation.trailerstage.TrailerStagePlayback?> =
            playbacks.active.flatMapLatest { active ->
                if (active == null || !active.onStage || (active.request as? PlayRequest.Url)?.url != url) return@flatMapLatest flowOf(null)
                combine(active.session.engineState, active.session.info) { engine, info ->
                    com.edde746.plezy.presentation.trailerstage.TrailerStagePlayback(
                        started = engine.loaded && engine.video != null,
                        playing = engine.loaded && !engine.paused,
                        ended = engine.eof,
                        failed = info.failure != null,
                        positionSeconds = engine.positionSeconds.takeIf { it.isFinite() } ?: 0.0,
                        durationSeconds = engine.durationSeconds?.takeIf { it.isFinite() && it > 0 },
                    )
                }
            }
    }

    /**
     * A Seerr person page's store, kept while its route is on a stack; null for a route on no stack. It loads from the
     * connected Seerr; with none connected the load fails, with Retry.
     */
    fun seerrPerson(route: Route.SeerrPerson): SeerrPersonStore? = navigator.retain(
        route,
        SEERR_PERSON,
        {
            SeerrPersonStore(
                route,
                { personId -> checkNotNull(catalog.state.value.seerr as? SeerrCatalogSource) { "Seerr is not connected" }.fetchPerson(personId) },
                ::localToday,
                scope,
            )
        },
        SeerrPersonStore::release,
    )

    /** The Seerr connect screen's store, kept while its route is on a stack; null for a route on no stack. */
    fun seerrConnect(route: Route.SeerrConnect): SeerrConnectStore? =
        navigator.retain(route, SEERR_CONNECT, { SeerrConnectStore(seerr, scope) }, SeerrConnectStore::release)

    /** The Seerr settings screen's store, kept while its route is on a stack; null for a route on no stack. */
    fun seerrSettings(route: Route.SeerrSettings): SeerrSettingsStore? =
        navigator.retain(route, SEERR_SETTINGS, { SeerrSettingsStore(seerr, scope) }, SeerrSettingsStore::release)

    /**
     * External players ([ExternalPlayerService]): plays hand off to the selected one while `use_external_player` is on;
     * null where the platform has none.
     */
    val externalPlayers: ExternalPlayerService? = platform.externalPlayers?.let {
        // A result reported after a restart or a profile switch waits for its launch's profile, and its server online.
        val online: suspend (String, String?) -> MediaBackend? = { id, profileId ->
            ServerId.tryParse(id)?.let { serverId ->
                combine(servers.profiles.active, servers.store.state) { profile, state ->
                    (profileId == null || profile?.id == profileId) && serverId in state.onlineServerIds
                }.first { it }
                servers.store.client(serverId)
            }
        }
        // Where each external playback stopped goes to its server (or the offline queue).
        val offlineQueue = OfflineProgressQueue { serverId, itemId, viewOffsetMs, durationMs ->
            servers.offlineWatchSync.queueProgressUpdate(serverId, itemId, viewOffsetMs, durationMs)
        }
        val trackerMarks = graph.trackers.watchMarks { servers.profiles.active.value?.id }
        val record: suspend (ExternalPlaybackEnded) -> Unit = { ended ->
            reportExternalPlayback(
                ended.result, ended.item, ended.backend, servers.watchStates, trackerMarks, scope, offlineQueue, ended.mediaSourceId, ended.partTimeline,
            )
        }
        ExternalPlayerService(it, graph.data.deviceSettings, scope, { servers.profiles.active.value?.id }, online, record, graph.clock)
    }

    /**
     * The active profile's server-stored account preferences: playback's track defaults (its languages, its subtitle
     * mode) and the Jellyfin account memory of track picks. Loaded again on every profile switch, and while unknown
     * whenever a server comes online (a Jellyfin account needs its client).
     */
    val accountPreferences = AccountPreferencesController(::playbackPreferencesAccount)

    /** The playbacks; internal for tests. */
    internal val playbacks = PlaybackController(
        graph, servers, downloads?.videoSource ?: NoDownloadedVideos, downloadedItems::downloadedEpisodesForShow, platform, navigator, scope, ::notify,
        externalPlayers,
        playExternally = externalPlayers?.let { players ->
            { item, request -> playExternally(players, item, request.mediaIndex, request.mediaSourceId, request.strictMediaSelection) }
        },
        car = { music.car },
        accountPreferences = accountPreferences,
    )

    init {
        scope.launch {
            merge(profiles.active.map { }, servers.manager.changes.filter { accountPreferences.activePreferences.value == null })
                .collectLatest { accountPreferences.bind() }
        }
    }

    /** The account the active profile plays as, with the source of its preferences. */
    private suspend fun playbackPreferencesAccount(): PreferencesAccount? {
        val (accounts, playbackRef) = preferenceAccounts()
        val account = accounts.firstOrNull { it.target.ref == playbackRef } ?: return null
        return PreferencesAccount(account.target.ref, account.source ?: return null)
    }

    /**
     * The accounts the active profile edits preferences of, in order, each with the source of its preferences (none for
     * a Jellyfin or Emby server without a client), and the one it plays as.
     */
    private suspend fun preferenceAccounts(): Pair<List<AccountPreferenceAccount>, AccountRef?> {
        val profile = profiles.active.value ?: return emptyList<AccountPreferenceAccount>() to null
        val connections = servers.connections.list().mapNotNull { it.plexAccount() ?: it.mediaBrowser() }
        val resolution = resolveAccountPreferenceAccounts(profile, servers.bindings.listForProfile(profile.id), connections)
        val accounts = resolution.accounts.map { account ->
            val source = when (val connection = account.connection) {
                is PlexAccountConnection -> PlexAccountPreferencesSource(servers.profiles.plexAuth(), checkNotNull(account.plexToken))
                is JellyfinConnection -> (servers.manager.client(connection.serverId) as? JellyfinClient)?.let(::JellyfinAccountPreferencesSource)
                else -> null
            }
            AccountPreferenceAccount(account.target, source)
        }
        return accounts to resolution.playbackRef
    }

    /** The playback [Route.Player] shows, or null: none, or between its route going and the next play. */
    val player: StateFlow<ActivePlayback?> get() = playbacks.active

    /** The global key (`serverId:itemId`) of the server item playing now; null while none is (or a URL's video plays). */
    val playingKey: StateFlow<String?> get() = playbacks.playingKey

    /**
     * Plays [request] in the player ([Route.Player]): the playback before it ends, and a play of what already plays
     * only shows the player ([PlaybackController]). A Watch Together host's play opens paused, for the room to start.
     * While this device casts, the cast target plays it instead ([castSender]).
     */
    fun play(request: PlayRequest) {
        if (cast.takes(request)) return
        playbacks.play(watch.roomOwned(request))
    }

    private val watch = AppWatchTogether(graph, platform, servers, playbacks.active, playbacks::play, navigator, scope, playbacks.heldForProfile) {
        music.vehicleRestricted
    }
        .also { playbacks.roomRelease = it::releasePlayer }
        // Plebz: Back from a live player over the guide returns its picture to the guide's preview box.
        .also { playbacks.keepAsPreview = { guidePreview && navigator.stacks.value.current.lastOrNull { it != Route.Player } == Route.LiveTv } }
        // Plebz: and the guide is on the channel and group the player was left on, as in Plebz 1.x.
        .also {
            playbacks.liveLeft = { channel, group ->
                if (navigator.stacks.value.current.lastOrNull { it != Route.Player } == Route.LiveTv) shownLiveTv()?.screen?.followPlayer(channel, group)
            }
        }

    /** The Watch Together screen's store ([Route.WatchTogether]), kept while its route is on a stack; null for another route. */
    fun watchTogether(route: Route): WatchTogetherStore? = watch.store(route)

    /** Home's Watch Together toolbar action. */
    val watchToolbar: StateFlow<WatchToolbarUi> get() = watch.toolbar

    /**
     * The room's notices ("Sam paused"), one snackbar each, the next replacing the one showing; the player shows them as
     * its own messages while it is on top.
     */
    val watchNotices: Flow<String> get() = watch.notices

    /**
     * Plays whole lists (a collection, a playlist, a folder, a shuffled show, season or library): the queue goes to the
     * player's queue and its first (or chosen) item to [play]. A shuffle that starts its items over is the session's
     * to apply, from the queue's shuffle and the setting.
     */
    val playQueues = PlayQueueLauncher(
        scope = scope,
        servers = servers.manager,
        playbackState = servers.playbackState,
        shuffleStartsFromBeginning = { graph.data.deviceSettings.value(AppSettings.shuffleStartsFromBeginning) },
        play = { item, _ ->
            val serverId = checkNotNull(item.serverId) { "${item.id} has no server" }
            play(PlayRequest.Item(ServerId(serverId), item.id, item = item))
        },
    )

    init {
        val hub = graph.trackers
        scope.launch { profiles.active.map { it?.id }.distinctUntilChanged().collect(hub::onActiveProfileChanged) }
        // Queued tracker writes replay when the app comes back to the front and when the network returns.
        scope.launch { graph.foreground.drop(1).filter { it }.collect { hub.onForeground() } }
        scope.launch { graph.network.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect { hub.onNetworkRestored() } }
        links.start(
            servers,
            downloadedItems,
            isOffline = { offline },
            plexCatalog = { catalogSources.value.connected.firstOrNull { it.id == CatalogSourceId.PLEX } },
            stopPlayback = ::stopVideo,
            screensFor = ::awaitScreensFor,
            launch = ::launchLink,
            externalPlayerReturn = { url -> externalPlayers?.handleCallbackUrl(url) },
        )
        // The interface language follows the setting at once: every screen redraws in it, Plex clients ask in it. A
        // language set in the system's settings instead ([InterfaceLocale.followSystemSetting]) is stored as the setting.
        val settings = graph.data.deviceSettings
        scope.launch { settings.observe(AppSettings.appLocale).collect(::applyInterfaceLanguage) }
        scope.launch {
            InterfaceLocale.chosen.drop(1).collect { tag ->
                val locale = tag?.let(AppLocale::forTag)
                if (AppLocale.fromStored(settings.value(AppSettings.appLocale)) != locale) settings.set(AppSettings.appLocale, locale?.storedName)
            }
        }
    }

    /**
     * The store of Settings > Services and the screens under it ([Route.Services], [Route.TrackerSettings],
     * [Route.TrackerLibraryFilter]), for the active profile: one store, kept while Services is on a stack; null for
     * another route, or without an active profile.
     */
    fun services(route: Route): TrackerServicesStore? {
        if (route != Route.Services && route !is Route.TrackerSettings && route !is Route.TrackerLibraryFilter) return null
        val profileId = profiles.active.value?.id ?: return null
        val libraries = servers.libraries.state.map { it.libraries }
        return navigator.retain(
            Route.Services,
            SERVICES,
            {
                TrackerServicesStore(
                    profileId, graph.trackers.accounts, graph.data.deviceSettings, libraries, scope,
                    discordOffered = platform.discordPresence != null,
                )
            },
            TrackerServicesStore::release,
        )
    }

    /** Settings' Services row subtitle: the active profile's connected trackers, or the row's description, worded again
     *  when the interface language changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val servicesSummary: StateFlow<String> = combine(
        profiles.active.flatMapLatest { profile -> profile?.let { graph.trackers.accounts.observe(it.id) } ?: flowOf(emptyList()) },
        InterfaceLocale.tag,
    ) { accounts, _ -> servicesRowSubtitle(accounts) }
        .stateIn(scope, SharingStarted.Eagerly, servicesRowSubtitle(emptyList()))

    /**
     * Whether the active profile has a tracker it rates at connected: without one, Rate on a server that keeps favorites
     * but no ratings is a favorite switch in the item's menu ([RateMenuEntries]).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ratingTrackerConnected: StateFlow<Boolean> =
        profiles.active.flatMapLatest { profile -> profile?.let { graph.trackers.accounts.bindings(it.id) } ?: flowOf(emptyList()) }
            .map { bindings -> bindings.any { it.tracker is Rating } }
            .stateIn(scope, SharingStarted.Eagerly, false)

    /** Whether the active profile has a tracker connected that scores titles: a detail's ratings strip keeps their line. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scoringTrackerConnected: StateFlow<Boolean> =
        profiles.active.flatMapLatest { profile -> profile?.let { graph.trackers.accounts.ratingsSources(it.id) } ?: flowOf(emptyList()) }
            .map { it.isNotEmpty() }
            .stateIn(scope, SharingStarted.Eagerly, false)

    private fun <T> setting(setting: DeviceSetting<T>): StateFlow<T> =
        graph.data.deviceSettings.observe(setting).stateIn(scope, SharingStarted.Eagerly, setting.default)

    // Plebz: the Explore detail page's copy order. The Dolby Vision switch it weighs DV by is in [cardOptions], read from
    // the start: read here at its first use, it said "off" to the first page.
    private val plebzBestCopy by lazy { setting(AppSettings.bestCopyPreference) }

    /** Plebz: the UltraBlur colours of the focused title's picture, for the TV ground of Home and Explore. */
    val ultraBlur: UltraBlurSource = UltraBlurSource { firstPlex(servers.store.state.value.onlineServerIds.mapNotNull(servers.store::client)) }

    /** How cards show items: the episode poster mode, spoilers, watched and unwatched badges. */
    val cardOptions: StateFlow<CardOptions> = combine(
        storedAppearance,
        graph.data.deviceSettings.observe(
            listOf(
                AppSettings.hideSpoilers, AppSettings.showEpisodeNumberOnCards, AppSettings.showWatchedIndicators, AppSettings.showUnwatchedCount,
                // Plebz
                AppSettings.continueWatchingPosterMode, AppSettings.disableDolbyVision,
            ),
        ),
    ) { appearance, values ->
        CardOptions(
            appearance.episodePosterMode, values[1] as Boolean, values[0] as Boolean, values[2] as Boolean, values[3] as Boolean,
            // Plebz: Continue Watching's own picture.
            continueWatchingPosterMode = (values[4] as ContinueWatchingPosterMode).resolve(appearance.episodePosterMode),
            dolbyVisionDisabled = values[5] as Boolean,
        )
    }.stateIn(scope, SharingStarted.Eagerly, CardOptions())

    private val useGlobalHubs = setting(AppSettings.useGlobalHubs)
    private val mutableDiscover = MutableStateFlow(newDiscover(profiles.active.value?.id))

    /** Home's data for the active profile: a new store for each profile, the last one closed. */
    val discover: StateFlow<DiscoverStore> = mutableDiscover.asStateFlow()

    init {
        // "Use Home Layout" switches between the servers' home hubs and per-library hubs: Home reloads its hubs.
        scope.launch {
            graph.data.deviceSettings.observe(AppSettings.useGlobalHubs).drop(1).collect { mutableDiscover.value.load() }
        }
        // A new interface language: Plex answers in it from then on, and Home's rows, titled in the last one (the
        // servers' hub titles, Jellyfin's "Recently Added in …"), load again in it.
        scope.launch {
            InterfaceLocale.tag.drop(1).collect {
                servers.manager.updatePlexLanguage(plexLanguageCode(it))
                mutableDiscover.value.load()
            }
        }
    }

    /**
     * Continue Watching for the system's shelves (the TV launcher, the Top Shelf), with the profile it belongs to: every
     * committed change; null before the first and while no profile is active.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val continueWatching: StateFlow<ContinueWatchingShelf?> = mutableDiscover
        .flatMapLatest { store -> store.shelf.map { items -> store.profileId?.let { id -> items?.let { ContinueWatchingShelf(id, it) } } } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Opening an item, the Continue Watching copy picker, items' and playlists' menus. */
    val mediaActions = MediaActions(
        navigator,
        setting(AppSettings.continueWatchingAction),
        setting(AppSettings.episodeAction),
        copiesOf = { mutableDiscover.value.continueWatchingCopiesOf(it) },
        play = { item -> ServerId.tryParse(item.serverId)?.let { play(PlayRequest.Item(it, item.id, item = item)) } },
        playTrack = { musicScreens.open(it) },
        openLibrary = { key ->
            libraries()?.selectLibrary(key)
            shell.openAtRoot(TopLevelDestination.LIBRARIES)
        },
        notify = { notify(it) },
        menu = MediaMenu(
            navigator = navigator,
            client = servers.manager::client,
            isOnline = { servers.manager.isClientOnline(it, null) },
            isOwnerOrAdmin = servers.manager::isOwnerOrAdmin,
            activeProfile = { profiles.active.value },
            isOffline = { servers.offlineMode.isOffline.value },
            hasMultipleProfiles = { profiles.profiles.value.size > 1 },
            fresh = servers.watchState::apply,
            watchStateChanges = servers.watchState.changes,
            watchActions = servers.watchActions,
            deletions = servers.deletions,
            libraryRefresh = servers.libraryRefresh,
            removals = servers.removals,
            addedToList = { serverId, listId -> downloads?.controller?.let { scope.launch { it.onAddedToList(serverId, listId) } } },
            play = ::play,
            launchQueue = { launch ->
                when (launch) {
                    is QueueLaunch.Playlist -> playQueues.launchPlaylist(launch.playlist, launch.shuffle, launch.startIndex)
                    is QueueLaunch.Collection -> playQueues.launchCollection(launch.collection, launch.shuffle)
                    is QueueLaunch.ShuffledShow -> playQueues.launchShuffledShow(launch.item)
                }
            },
            scope = scope,
            providers = listOf(MusicMenuEntries { musicScreens }) + downloads?.let { downloads ->
                listOf(MenuSlot.DOWNLOADS, MenuSlot.LIST_DOWNLOADS).map { DownloadMenuEntries(downloads.controller, downloads.detail, servers.manager::client, it) }
            }.orEmpty() + trackerMenuEntries() + MetadataMenuEntries { metadata },
            playAudioPlaylist = { playlist, shuffle, startIndex ->
                val client = ServerId.tryParse(playlist.serverId)?.let(servers.manager::client)
                    ?: error("No client for ${playlist.serverId}")
                val tracks = client.fetchAllPlaylistItems(playlist.id)
                if (tracks.isNotEmpty()) musicScreens.playTracks(tracks, MusicPlayContext(playlist.title, MusicPlayContextKind.PLAYLIST), startIndex, shuffle)
                tracks.isNotEmpty()
            },
            playExternal = if (externalPlayers == null) null else { item -> (playExternally(externalPlayers, item) as? ExternalLaunchOutcome.NotLaunched)?.message },
            savedVersion = { item -> versionPreferences.saved(item)?.resolveIndex(item.mediaVersions.orEmpty()) },
            currentQuality = { playbacks.defaultQuality() },
            continueWatchingCopiesOf = { mutableDiscover.value.continueWatchingCopiesOf(it) },
        ),
    )

    /**
     * Plays [item] in the selected external player: the active profile's download of it from the file holding its
     * resume point (with the subtitles saved beside it), else the stream its server resolves for version [mediaIndex]
     * ([mediaSourceId]). A download of another version than that plays unless [strictVersion].
     */
    private suspend fun playExternally(
        players: ExternalPlayerService,
        item: MediaItem,
        mediaIndex: Int = 0,
        mediaSourceId: String? = null,
        strictVersion: Boolean = false,
    ): ExternalLaunchOutcome {
        val serverId = ServerId.tryParse(item.serverId)
        val client = serverId?.let(servers.manager::client)
        if (serverId != null && downloads != null && downloads.controller.getCompletedDownload(buildGlobalKey(serverId, item.id)) != null) {
            val resolver = PlaybackSourceResolver(servers.manager.playbackServers(), downloads.videoSource, servers.cachedPlaybackMetadata)
            val resume = item.viewOffsetMs?.takeIf { it > 0 }?.milliseconds
            val download = resolver.externalPlayerDownload(
                item, client, mediaIndex.takeIf { strictVersion }, mediaSourceId.takeIf { strictVersion }, position = resume,
            )
            if (download != null) {
                val video = download.video
                return players.launch(
                    item, client, video.mediaIndex, video.mediaSourceId, fileUrl(video.path), download.subtitles.map { it.track }, download.partTimeline,
                )
            }
        }
        if (client == null) return ExternalLaunchOutcome.NotLaunched(T.messages.errorLoading(error = T.errors.reasonUnreachable))
        return players.launch(item, client, mediaIndex, mediaSourceId)
    }

    private val mutableRatingSheet = MutableStateFlow<OpenRatingSheet?>(null)

    /** The rating sheet an item menu's Rate opened, which the UIs draw over the app until [closeRatingSheet]; or null. */
    val ratingSheet: StateFlow<OpenRatingSheet?> = mutableRatingSheet.asStateFlow()

    /** Closes the rating sheet; its pending saves still go out. */
    fun closeRatingSheet() {
        mutableRatingSheet.value?.store?.release()
        mutableRatingSheet.value = null
    }

    /**
     * The watchlist button of [route]'s detail page, through the active profile's catalog sources (its state null: no
     * button); none for a page opened from the downloads. Kept with the page's [mediaDetail], whose item it waits for.
     */
    fun detailWatchlist(route: Route.MediaDetail): DetailWatchlistStore? {
        if (route.offline) return null
        val detail = mediaDetail(route) ?: return null
        return navigator.retain(route, DETAIL_WATCHLIST, {
            DetailWatchlistStore(
                {
                    detail.state.first { it.load != SectionLoad.LOADING }
                    detail.menuItem()
                },
                catalog.watchlistCandidates,
                catalog.state.map { it.watchlistCapableSources },
                servers.manager.client(route.serverId),
                scope,
                // Plebz: a title no connected source holds keeps its place too: the app keeps it itself.
                reserved = catalog.state.value.watchlistCapableSources.isNotEmpty(),
                local = plebzLocalWatchlist,
            )
        }, DetailWatchlistStore::release)
    }

    /** The trackers' entries in the item menus: Rate, and the watchlist through the profile's catalog sources. */
    private fun trackerMenuEntries(): List<MenuEntryProvider> {
        val online = { id: ServerId -> servers.manager.isClientOnline(id, null) }
        return listOf(
            RateMenuEntries(servers.manager::client, online, { ratingTrackerConnected.value }, ::itemUpdated) { item, backend ->
                val profileId = profiles.active.value?.id ?: return@RateMenuEntries
                val store = RatingSheetStore.open(
                    graph.trackers.userRatings, profileId, item, backend, graph.scope,
                    notifyError = { notify(it, isError = true) },
                    // The item's screens show the server's rating: they read it again.
                    onServerRatingChanged = { itemUpdated(item) },
                    onServerFavoriteChanged = { itemUpdated(item) },
                )
                closeRatingSheet()
                mutableRatingSheet.value = OpenRatingSheet(store, item.backend)
            },
            WatchlistMenuEntries(
                candidates = { catalog.watchlistCandidates },
                sources = { catalogSources.value.watchlistCapableSources },
                client = servers.manager::client,
                isOnline = online,
                isOffline = { servers.offlineMode.isOffline.value },
                choose = { mediaActions.menu.askOption(it) },
                scope = scope,
                local = plebzLocalWatchlist,
            ),
        )
    }

    /** Tells the screens showing [item] that it changed on its server, so they read it again. */
    private fun itemUpdated(item: MediaItem) {
        val serverId = ServerId.tryParse(item.serverId) ?: return
        servers.libraryContent.notifyChanged(LibraryChangeEvent(serverId, setOfNotNull(item.libraryId), itemsUpdated = true))
        metadata.onEdited(serverId, item.id)
    }

    /** A playlist's screen ([Route.PlaylistDetail]), kept while its route is on a stack; null for another route. */
    fun playlistDetail(route: Route): PlaylistDetailStore? {
        if (route !is Route.PlaylistDetail) return null
        val client = servers.manager.client(route.serverId) ?: return navigator.retained(route, PLAYLIST) as PlaylistDetailStore?
        val menu = mediaActions.menu
        return navigator.retain(route, PLAYLIST, {
            PlaylistDetailStore(
                client = client,
                playlistId = route.playlistId,
                cardOptions = { cardOptions.value },
                fresh = servers.watchState::freshWatchState,
                play = menu::play,
                delete = menu::delete,
                openMenu = { menu.open(it) },
                back = navigator::back,
                message = menu::show,
                parentScope = scope,
            )
        }, PlaylistDetailStore::close)
    }

    init {
        scope.launch {
            profiles.active.map { it?.id }.distinctUntilChanged().drop(1).collect { id ->
                val previous = mutableDiscover.value
                mutableDiscover.value = newDiscover(id)
                previous.close()
                // Another profile's search starts empty.
                (navigator.retained(Route.Search, SEARCH) as SearchStore?)?.clear()
            }
        }
        scope.launch {
            // The store loads once the first bind settles, and again after each later bind: before, the servers may still
            // answer as no profile or the previous one. Without a profile it stays loading (no server can answer yet) until
            // the profile's store replaces it or a server comes online.
            combine(mutableDiscover, profiles.bindState.map { !it.unsettled }.distinctUntilChanged()) { store, settled -> store to settled }
                .collect { (store, settled) -> if (settled) store.load() }
        }
        // The TV's home screen shows Home's Continue Watching.
        HomeScreenSync(
            SystemShelf(platform.homeScreen) { graph.clock.now().toEpochMilliseconds() },
            profiles.active,
            profiles.profiles,
            continueWatching,
            servers.store::client,
            graph.data.deviceSettings,
            scope,
        ).start()
        platform.launcherRows?.let(::startLauncherRows) // Plebz
        // Back at the front: stale hubs reload, else Continue Watching refreshes (not on the desktop, whose window comes
        // back on every focus).
        scope.launch {
            graph.foreground.drop(1).filter { it }.collect { mutableDiscover.value.onAppResumed(platform.formFactor != FormFactor.DESKTOP) }
        }
        // The player closed while the app is away (a TV leaving a video past its credits): Continue Watching refreshes
        // (once the playback's last reports are in), so the TV's home screen moves on before the app is back.
        scope.launch {
            playbacks.active.drop(1).filter { it == null && !graph.foreground.value }.collect {
                mutableDiscover.value.refreshContinueWatching()
            }
        }
    }

    /** Plebz: the rows a launcher with the app's key and the screensaver read ([com.edde746.plezy.launcher.LauncherFeed]). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startLauncherRows(rows: com.edde746.plezy.launcher.LauncherRows) {
        val settings = graph.data.deviceSettings
        scope.launch {
            // "Jetzt live" and Home's own rows load once made: not before Home has read its first row.
            withTimeoutOrNull(20.seconds) { continueWatching.first { it != null } }
            com.edde746.plezy.launcher.LauncherFeed(
                rows,
                com.edde746.plezy.launcher.LauncherSources(
                    profile = combine(profiles.hydrated, profiles.active, profiles.profiles, { hydrated, active, all -> com.edde746.plezy.launcher.LauncherProfile(hydrated, active, all) }),
                    settings = settings.observe(
                        listOf(AppSettings.requireProfileSelectionOnOpen, AppSettings.hideSpoilers, AppSettings.continueWatchingAction, AppSettings.sportFavouriteClub),
                    ).map { values ->
                        com.edde746.plezy.launcher.LauncherSettings(
                            askOnOpen = values[0] as Boolean,
                            hideSpoilers = values[1] as Boolean,
                            playDirectly = values[2] == com.edde746.plezy.settings.ContinueWatchingAction.PLAY,
                            favouriteClub = values[3] as Int,
                        )
                    }.distinctUntilChanged(),
                    continueWatching = continueWatching,
                    hubs = mutableDiscover.flatMapLatest { store -> store.state.map { com.edde746.plezy.launcher.LauncherHubs(store.profileId, it.hubs) } }.distinctUntilChanged(),
                    recommendations = homeRows.extras.map { it.recommendations }.distinctUntilChanged(),
                    liveNow = liveNow.snapshot,
                    reminders = reminders.entries,
                    watchlist = { plebzLauncherWatchlist.complete(plebzWatchlistRow().mapNotNull { it.catalogItem }).toMediaItems() },
                    matchdays = {
                        if (!settings.value(AppSettings.showSportTab)) {
                            emptyList()
                        } else {
                            com.edde746.plezy.sport.SportLeagueLayout.decode(settings.value(AppSettings.sportLeagueLayout)).visible.mapNotNull { league ->
                                sportRepository.current(league)?.let { now ->
                                    com.edde746.plezy.launcher.LauncherMatchday(
                                        league,
                                        com.edde746.plezy.presentation.sport.SportText.matchdayLabel(league, now.matchday, now.matches.firstOrNull()?.matchday?.name),
                                        now.matches,
                                    )
                                }
                            }
                        }
                    },
                    clientFor = servers.store::client,
                    liveArt = { serverId, path ->
                        if (path.startsWith("http://") || path.startsWith("https://")) path
                        else ServerId.tryParse(serverId)?.let(servers.store::client)?.thumbnailUrl(path, 1280, 720, cover = false)
                    },
                    refreshContinueWatching = { mutableDiscover.value.refreshContinueWatching() },
                    visible = graph.foreground,
                ),
                scope,
                now = { graph.clock.now() },
            ).start()
        }
    }

    /**
     * Plebz: a profile's own watch state on Simkl instead of the server account it shares (Plebz 2.x's tracker-led
     * profiles). The choice is read once at the start and then told by the Simkl settings page ([setPlebzSimklLed]),
     * not observed: every observer reruns a query on each settings write while a video plays.
     */
    val plebzTrackerProgress = com.edde746.plezy.trackerprogress.TrackerProgressController(scope, "${graph.filesDirectory}/tracker_watch")
    private val plebzSimklLed = MutableStateFlow<List<String>?>(null)

    /** Plebz: whether the active profile keeps its progress on Simkl. */
    val plebzSimklLedActive: StateFlow<Boolean> = combine(plebzSimklLed, profiles.active) { led, profile ->
        profile != null && led.orEmpty().contains(profile.id)
    }.stateIn(scope, SharingStarted.Eagerly, false)

    /** Plebz: the active profile keeps its progress on Simkl ([on]) or on the server again. */
    fun setPlebzSimklLed(on: Boolean) {
        val profileId = profiles.active.value?.id ?: return
        val led = plebzSimklLed.value.orEmpty().filter { it != profileId } + listOfNotNull(profileId.takeIf { on })
        plebzSimklLed.value = led
        scope.launch {
            graph.data.deviceSettings.set(AppSettings.simklLedProfiles, led)
            // The profile's progress reaches Simkl only through its scrobbles.
            if (on) graph.data.deviceSettings.set(AppSettings.scrobble(TrackerService.SIMKL), true)
        }
    }

    init {
        scope.launch { plebzSimklLed.value = graph.data.deviceSettings.value(AppSettings.simklLedProfiles) }
        // Its watchlist is Simkl's too: the Plex account's belongs to whoever shares it.
        scope.launch { plebzSimklLedActive.collect(catalog::setSimklLed) }
        @OptIn(ExperimentalCoroutinesApi::class)
        val simklBinding = profiles.active.flatMapLatest { profile ->
            profile?.let { graph.trackers.accounts.bindings(it.id) } ?: flowOf(emptyList())
        }.map { bindings -> bindings.firstOrNull { it.service == TrackerService.SIMKL } }
        scope.launch {
            combine(
                profiles.active.map { it?.id },
                plebzSimklLed,
                simklBinding,
                servers.store.state.map { it.onlineServerIds },
            ) { profileId, led, simkl, online -> PlebzTrackerBinding(profileId, led != null && profileId != null && profileId in led, simkl, online) }
                .distinctUntilChanged()
                .collect { binding ->
                    val api = binding.simkl?.let { b -> (b.provider as? SimklProvider)?.client(b.credentials) }
                        ?.let { com.edde746.plezy.trackerprogress.SimklClientSyncApi(it) }
                    val sources = binding.online.mapNotNull { serverId ->
                        (servers.manager.client(serverId) as? com.edde746.plezy.trackerprogress.ExternalIdIndexSource)?.let { serverId.value to it }
                    }.toMap()
                    plebzTrackerProgress.bind(binding.profileId, binding.trackerLed, api, sources)
                }
        }
        // Marks and positions made here stand until Simkl echoes them.
        scope.launch {
            servers.watchStates.events.collect { event ->
                when (event.changeType) {
                    com.edde746.plezy.servers.WatchStateChangeType.WATCHED, com.edde746.plezy.servers.WatchStateChangeType.UNWATCHED ->
                        plebzTrackerProgress.noteLocalChange(
                            event.serverId.value,
                            event.itemId,
                            watched = event.isNowWatched ?: (event.changeType == com.edde746.plezy.servers.WatchStateChangeType.WATCHED),
                            offsetMs = null,
                        )
                    com.edde746.plezy.servers.WatchStateChangeType.PROGRESS_UPDATE ->
                        if (event.isNowWatched == true) {
                            plebzTrackerProgress.noteLocalChange(event.serverId.value, event.itemId, watched = true, offsetMs = null)
                        } else {
                            event.viewOffset?.let { plebzTrackerProgress.noteLocalChange(event.serverId.value, event.itemId, watched = null, offsetMs = it) }
                        }
                    else -> Unit
                }
            }
        }
        // What Simkl said changed: Home and the libraries refetch in place, as after a server's own push. Back at the
        // front, Simkl is asked again.
        scope.launch {
            plebzTrackerProgress.revision.drop(1).collect {
                for (serverId in servers.store.state.value.onlineServerIds) {
                    servers.libraryContent.notifyChanged(com.edde746.plezy.model.LibraryChangeEvent(serverId, itemsUpdated = true))
                }
            }
        }
        scope.launch {
            graph.foreground.drop(1).filter { it }.collect { if (plebzTrackerProgress.isActive) plebzTrackerProgress.refresh() }
        }
    }

    /** Plebz: the friends' activity while a Plex account is connected (one for Home's row and the detail pages). */
    private val plebzFriends: StateFlow<com.edde746.plezy.presentation.home.PlebzFriendsFeed?> by lazy {
        catalogSources
            .map { state -> state.connected.filterIsInstance<com.edde746.plezy.catalog.plex.PlexCatalogSource>().firstOrNull() }
            .distinctUntilChanged()
            .map { source -> source?.let(::plebzFriendsFeed) }
            .stateIn(scope, SharingStarted.Eagerly, null)
    }

    /** Plebz: the feed while friends' activity is switched on, else null. */
    private val plebzFriendsOn: Flow<com.edde746.plezy.presentation.home.PlebzFriendsFeed?> by lazy {
        combine(graph.data.deviceSettings.observe(AppSettings.showFriendsActivity), plebzFriends) { on, feed -> feed.takeIf { on } }.distinctUntilChanged()
    }

    /**
     * Plebz: the home screen's own rows (recommendations, friends, brand rows), loaded while their switches are on. Made
     * with Home's store, so nothing loads before Home is there.
     */
    private val homeRows: com.edde746.plezy.presentation.home.PlebzHomeRows by lazy {
        val settings = graph.data.deviceSettings
        val visibleLibraries = combine(servers.libraries.state, servers.hiddenLibraries.state) { libraries, hidden ->
            libraries.libraries.filter { it.globalKey !in hidden.hiddenLibraryKeys && !it.hidden }
        }
        com.edde746.plezy.presentation.home.PlebzHomeRows(
            libraries = visibleLibraries,
            underWay = mutableDiscover.flatMapLatest { it.state }.map { it.onDeck },
            settings = com.edde746.plezy.presentation.home.PlebzHomeRowSettings(
                recommendations = settings.observe(AppSettings.showRecommendationsRow),
                source = settings.observe(AppSettings.recommendationsSource),
                brands = settings.observe(AppSettings.showBrandRows),
                brandLayout = settings.observe(AppSettings.brandRowsLayout),
                position = settings.observe(AppSettings.brandRowsPosition),
                friends = settings.observe(AppSettings.showFriendsActivity),
                season = settings.observe(AppSettings.showSeasonRow),
            ),
            visible = graph.foreground,
            recommendations = com.edde746.plezy.presentation.home.PlebzRecommendations(
                recentlyViewed = { library -> plebzRecentlyViewed(library) },
                related = { seed ->
                    ServerId.tryParse(seed.serverId)?.let(servers.store::client)?.fetchRelatedHubs(seed.id)?.flatMap { it.items }.orEmpty()
                },
            ),
            brandRows = com.edde746.plezy.presentation.home.PlebzBrandRows(tags = ::plebzBrandTags, page = ::plebzBrandPage),
            friendsFeed = plebzFriends,
            scope = scope,
            // Plebz: "Mehr davon" / "Weniger davon", the active profile's own.
            loadFeedback = {
                profiles.active.value?.let { graph.data.profileSettings.value(profileUserScope(it.id), com.edde746.plezy.presentation.home.PlebzRecommendationFeedback.setting) }
                    ?: com.edde746.plezy.presentation.home.PlebzRecommendationFeedback()
            },
            saveFeedback = { feedback ->
                profiles.active.value?.let { graph.data.profileSettings.set(profileUserScope(it.id), com.edde746.plezy.presentation.home.PlebzRecommendationFeedback.setting, feedback) }
            },
            feedbackScope = profiles.active.map { it?.id },
            seasonRow = com.edde746.plezy.presentation.home.PlebzSeasonRow(
                find = { title ->
                    val found = servers.aggregation.findByExternalIdsAcrossServers(title.ids, title.kind, servers.store.state.value.expectedServerIds.toSet(), title.names, title.year)
                    found.items.takeIf { it.isNotEmpty() || (found.failedServerIds.isEmpty() && found.cancelledServerIds.isEmpty() && found.unqueriedServerIds.isEmpty()) }
                },
                read = { copy -> ServerId.tryParse(copy.server)?.let(servers.store::client)?.fetchItem(copy.item) },
                news = ::plebzSeasonNews,
                memory = com.edde746.plezy.presentation.home.FilePlebzSeasonMemory(graph.filesDirectory),
                now = { kotlin.time.Clock.System.now().epochSeconds },
            ),
        )
    }

    /** Plebz: this year's and last year's well-rated films for [season], from TMDB with the user's key, else their Seerr. */
    private suspend fun plebzSeasonNews(
        season: com.edde746.plezy.presentation.home.PlebzSeason,
        since: com.edde746.plezy.model.CalendarDate,
        until: com.edde746.plezy.model.CalendarDate,
    ): List<com.edde746.plezy.presentation.home.PlebzSeasonTitle> {
        val wanted = com.edde746.plezy.presentation.home.PlebzSeasonNews.of(season) ?: return emptyList()
        val key = plebzTmdbKey.value.value.takeIf { plebzTmdbOn.value }
        if (key != null) {
            return com.edde746.plezy.tmdb.TmdbClient(graph.http, key)
                .discoverMovies(wanted.genre, wanted.keyword, wanted.without, "$since", "$until", wanted.votes, wanted.average, serviceLanguage())
                .orEmpty().map { com.edde746.plezy.presentation.home.PlebzSeasonNews.title(it.id, it.title, it.originalTitle, it.year) }
        }
        val client = seerr.client.value ?: return emptyList()
        return client.discoverMovies(
            genre = wanted.genre, keyword = wanted.keyword, sortBy = "popularity.desc", releaseDateGte = "$since", releaseDateLte = "$until",
            voteCountGte = wanted.votes, voteAverageGte = wanted.average,
        ).items.filter { wanted.without == null || wanted.without !in it.genreIds.orEmpty() }.mapNotNull { film ->
            com.edde746.plezy.presentation.home.PlebzSeasonNews.title(film.id, film.title ?: return@mapNotNull null, film.originalTitle, film.releaseDate?.take(4)?.toIntOrNull())
        }
    }

    /**
     * Plebz: the Merkliste place's store, kept while its route is on a stack. It reads its list again whenever the place
     * comes back into view or is picked again.
     */
    fun watchlist(route: Route): com.edde746.plezy.presentation.watchlist.PlebzWatchlistStore? {
        if (route != Route.Watchlist) return null
        return navigator.retain(route, PLEBZ_WATCHLIST, {
            val settings = graph.data.deviceSettings
            com.edde746.plezy.presentation.watchlist.PlebzWatchlistStore(
                sources = catalog.state,
                favourites = plebzFavourites(),
                storedTab = settings.observe(AppSettings.watchlistSource).stateIn(scope, SharingStarted.Eagerly, ""),
                storeTab = { id -> scope.launch { settings.set(AppSettings.watchlistSource, id) } },
                storedType = settings.observe(AppSettings.watchlistTypeFilter)
                    .stateIn(scope, SharingStarted.Eagerly, com.edde746.plezy.settings.WatchlistTypeFilter.ALL),
                storeType = { type -> scope.launch { settings.set(AppSettings.watchlistTypeFilter, type) } },
                cardOf = { item ->
                    if (item.catalogItem != null) {
                        item.toCatalogCard(PLEBZ_WATCHLIST_POSTER_PX, PLEBZ_WATCHLIST_BACKDROP_PX)
                    } else {
                        item.toCardUi(ServerId.tryParse(item.serverId)?.let(servers.store::client), cardOptions.value)
                    }
                },
                openItem = { item ->
                    val catalogItem = item.catalogItem
                    if (catalogItem != null) navigator.navigate(Route.CatalogDetail(catalogItem)) else mediaActions.open(item, playDirectly = false)
                },
                parentScope = scope,
                // Plebz: the panel's summary and credits come with the title's detail (2026-12-18).
                detailCardOf = { item ->
                    val catalogItem = item.catalogItem
                    val source = catalogItem?.let { c -> catalog.state.value.connected.firstOrNull { it.id == c.source } }
                    if (catalogItem == null || source == null) {
                        null
                    } else {
                        try {
                            val detail = source.fetchDetail(catalogItem, castLimit = 3, relatedLimit = 0)
                            detail.item.copy(cast = detail.item.cast ?: detail.cast)
                                .toMediaItem()
                                .toCatalogCard(PLEBZ_WATCHLIST_POSTER_PX, PLEBZ_WATCHLIST_BACKDROP_PX)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.d(TAG, e) { "Merkliste: detail failed for ${catalogItem.identityKey}" }
                            null
                        }
                    }
                },
                local = plebzLocalWatchlist,
                clientFor = servers.manager::client,
            ).also { store ->
                scope.launch { navigator.covered(Route.Watchlist).drop(1).filter { !it }.collect { store.refresh() } }
                scope.launch {
                    navigator.reselected.filter { it == com.edde746.plezy.presentation.navigation.TopLevelDestination.WATCHLIST }.collect { store.refresh() }
                }
            }
        }, com.edde746.plezy.presentation.watchlist.PlebzWatchlistStore::release)
    }

    /**
     * Plebz: the servers' favourites as a list of the Merkliste place: films and series marked as favourites in the
     * shown libraries of servers that keep favourites (Jellyfin, Emby), named after their product while only one kind
     * of server has them.
     */
    private fun plebzFavourites(): kotlinx.coroutines.flow.Flow<com.edde746.plezy.presentation.watchlist.PlebzWatchlistFavourites?> =
        combine(servers.libraries.state, servers.hiddenLibraries.state) { libraries, hidden ->
            libraries.libraries.filter {
                it.globalKey !in hidden.hiddenLibraryKeys && !it.hidden &&
                    (it.kind == MediaKind.MOVIE || it.kind == MediaKind.SHOW) &&
                    // The kind of server decides, not its client: the libraries (kept from the last run) come before
                    // the servers connect, and this list isn't read again when a client arrives.
                    com.edde746.plezy.model.ServerCapabilities.forBackend(it.backend).userFavorites
            }
        }.distinctUntilChanged().map { libraries ->
            if (libraries.isEmpty()) return@map null
            val kinds = libraries.map { it.backend }.distinct()
            val label = when (kinds.singleOrNull()) {
                com.edde746.plezy.model.BackendKind.JELLYFIN -> "Jellyfin"
                com.edde746.plezy.model.BackendKind.EMBY -> "Emby"
                else -> T.libraries.filterCategories.favorites
            }
            com.edde746.plezy.presentation.watchlist.PlebzWatchlistFavourites(label) {
                coroutineScope {
                    libraries.map { library ->
                        async {
                            val client = plebzClientOf(library) ?: return@async emptyList()
                            val query = com.edde746.plezy.model.LibraryQuery(
                                kind = library.kind,
                                limit = PLEBZ_FAVOURITES_LIMIT,
                                filters = listOf(com.edde746.plezy.model.LibraryFilter(com.edde746.plezy.model.MediaFilterField.FAVORITE, listOf("1"))),
                            )
                            client.fetchLibraryPagedContent(library.id, query, library.kind).items
                        }
                    }.awaitAll().flatten()
                }
            }
        }

    /** Plebz: the client of [library]'s server. */
    private fun plebzClientOf(library: com.edde746.plezy.model.MediaLibrary) = ServerId.tryParse(library.serverId)?.let(servers.store::client)

    /** Plebz: what [library] holds of films and series, by when it was last watched (the recommendation seeds). */
    private suspend fun plebzRecentlyViewed(library: com.edde746.plezy.model.MediaLibrary): List<MediaItem> {
        val client = plebzClientOf(library) ?: return emptyList()
        // A profile that keeps its progress on Simkl reasons from what Simkl says it watched last, not a library read whole.
        com.edde746.plezy.trackerprogress.PlebzProgressRouting.provider?.let { tracker ->
            return tracker.recentlyWatched(client).filter { it.libraryId == null || it.libraryId == library.id }
        }
        val query = com.edde746.plezy.model.LibraryQuery(
            kind = library.kind.takeIf { it == MediaKind.MOVIE || it == MediaKind.SHOW },
            includeKinds = if (library.kind == MediaKind.MOVIE || library.kind == MediaKind.SHOW) emptyList() else listOf(MediaKind.MOVIE, MediaKind.SHOW),
            limit = com.edde746.plezy.presentation.home.PlebzRecommendations.SEED_SCAN_LIMIT,
            sort = com.edde746.plezy.model.LibrarySort("lastViewedAt"),
        )
        return client.fetchLibraryPagedContent(library.id, query, library.kind).items
    }

    /** Plebz: the studios (and, for a Plex series library, networks) [library] lists, for the brand rows. */
    private suspend fun plebzBrandTags(library: com.edde746.plezy.model.MediaLibrary): List<com.edde746.plezy.presentation.home.PlebzBrandTag> {
        return when (val client = plebzClientOf(library)) {
            is com.edde746.plezy.plex.PlexClient -> {
                // A series names its network in `network` and often in `studio` too, a film only in `studio`.
                val fields = if (library.kind == MediaKind.SHOW) listOf("network", "studio") else listOf("studio")
                val type = com.edde746.plezy.plex.PlexMetadataType.forKind(library.kind)
                fields.flatMap { field ->
                    val values = try {
                        client.getFilterValues("/library/sections/${library.id}/$field" + (type?.let { "?type=$it" } ?: ""))
                    } catch (e: com.edde746.plezy.backend.MediaServerHttpException) {
                        // A section without the field answers 404, which is an answer.
                        if (e.statusCode == 404) emptyList() else throw e
                    }
                    values.map { com.edde746.plezy.presentation.home.PlebzBrandTag(field, com.edde746.plezy.model.libraryFilterValueId(it.key, field), it.title) }
                }
            }
            is com.edde746.plezy.jellyfin.JellyfinClient -> client.fetchLibraryStudios(library.id).map { name ->
                com.edde746.plezy.presentation.home.PlebzBrandTag(com.edde746.plezy.jellyfin.JellyfinLibraryQueryTranslator.PLEBZ_STUDIO_FIELD, name, name)
            }
            else -> emptyList()
        }
    }

    /** Plebz: a page of [library]'s titles whose [field] is any of [ids], at random or by title. */
    private suspend fun plebzBrandPage(
        library: com.edde746.plezy.model.MediaLibrary,
        field: String,
        ids: List<String>,
        offset: Int,
        limit: Int,
        random: Boolean,
    ): com.edde746.plezy.model.LibraryPage<MediaItem> {
        val client = plebzClientOf(library) ?: return com.edde746.plezy.model.LibraryPage(emptyList(), 0, offset)
        val plex = client is com.edde746.plezy.plex.PlexClient
        val query = com.edde746.plezy.model.LibraryQuery(
            kind = library.kind.takeIf { it == MediaKind.MOVIE || it == MediaKind.SHOW },
            includeKinds = if (library.kind == MediaKind.MOVIE || library.kind == MediaKind.SHOW) emptyList() else listOf(MediaKind.MOVIE, MediaKind.SHOW),
            offset = offset,
            limit = limit,
            sort = com.edde746.plezy.model.LibrarySort(
                if (random) "random" else if (plex) "titleSort" else "title",
                com.edde746.plezy.model.LibrarySortDirection.ASCENDING,
            ),
            filters = listOf(com.edde746.plezy.model.LibraryFilter(field, ids)),
        )
        return client.fetchLibraryPagedContent(library.id, query, library.kind)
    }

    /** Plebz: what the active Plex account's friends watched, their titles read from [source] (Discover). */
    private fun plebzFriendsFeed(source: com.edde746.plezy.catalog.plex.PlexCatalogSource): com.edde746.plezy.presentation.home.PlebzFriendsFeed {
        suspend fun community() = plexDiscoverSession()?.let { com.edde746.plezy.plex.tv.PlexCommunityClient(it, graph.http) }
        return com.edde746.plezy.presentation.home.PlebzFriendsFeed(
            friends = { community()?.friends().orEmpty() },
            activity = { community()?.recentActivity().orEmpty() },
            resolve = source::fetchItem,
            activityFor = { id -> community()?.activityFor(id).orEmpty() },
            discoverIds = { kind, external -> source.resolveItemIds(kind, external)?.plex },
        )
    }

    /** Plebz: the friends who watched a library title ("Geschaut"); a movie or show only, empty when off. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun plebzFriendsWatched(item: MediaItem, client: MediaBackend): Flow<List<com.edde746.plezy.presentation.home.PlebzFriendWatch>> =
        plebzFriendsOn.mapLatest { feed ->
            val id = feed?.discoverIdOf(item) { client.fetchExternalIds(item.id) } ?: return@mapLatest emptyList()
            feed.watchersOf(id)
        }

    /** Plebz: the friends who watched the catalog title [discoverId] names ("Geschaut"); empty when off. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun plebzFriendsWatched(discoverId: String): Flow<List<com.edde746.plezy.presentation.home.PlebzFriendWatch>> =
        plebzFriendsOn.mapLatest { feed -> feed?.watchersOf(discoverId).orEmpty() }

    /** Plebz: the year filter's ranges (Plebz 2.x's), for Home and Explore when they reach beyond the libraries. */
    private val plebzYears: StateFlow<com.edde746.plezy.presentation.libraries.PlebzYearRanges> by lazy {
        com.edde746.plezy.presentation.libraries.plebzYearRanges(graph.data.deviceSettings)
            .stateIn(scope, SharingStarted.Eagerly, com.edde746.plezy.presentation.libraries.PlebzYearRanges())
    }

    /** Plebz: the full backup's steps and dialog (Plebz 2.x's), over Settings. */
    val plebzBackup: com.edde746.plezy.presentation.settings.PlebzFullBackupStore by lazy {
        com.edde746.plezy.presentation.settings.PlebzFullBackupStore(
            backup = servers.plebzBackup,
            activeProfileId = { servers.profiles.active.value?.id },
            profileScope = { servers.profiles.active.value?.id?.let(::profileUserScope) },
            appVersion = graph.appVersion,
            afterRestore = {
                servers.iptvSources.load()
                servers.hiddenLibraries.refresh()
                scope.launch { servers.libraries.refresh() }
            },
            scope = scope,
            unlock = {
                val guardian = servers.profiles.guardian()
                if (guardian == null) {
                    com.edde746.plezy.profiles.PinCheck.RIGHT
                } else {
                    servers.profiles.checkPin(guardian, onboarding.pin::ask)
                }
            },
            clock = graph.clock,
            localDate = com.edde746.plezy.presentation.settings.PlebzLocalDate::of,
        )
    }

    /** Plebz: set while the bound profile has no media server, reachable or not, but Live TV (IPTV alone). */
    private val plebzLiveOnly: StateFlow<com.edde746.plezy.presentation.home.PlebzLiveOnly?> by lazy {
        fun of(state: com.edde746.plezy.servers.MultiServerState, unsettled: Boolean, row: Boolean) =
            com.edde746.plezy.presentation.home.PlebzLiveOnly(row).takeIf { !unsettled && state.hasLiveTv && !state.hasMediaServers }
        val row = setting(AppSettings.showLiveNowRow)
        combine(servers.store.state, servers.profiles.bindState, row) { state, bind, on -> of(state, bind.unsettled, on) }
            .stateIn(scope, SharingStarted.Eagerly, of(servers.store.state.value, servers.profiles.bindState.value.unsettled, row.value))
    }

    /** Home's store, kept while its route is on a stack; null for another route. */
    fun home(route: Route): HomeStore? {
        if (route != Route.Home) return null
        return navigator.retain(route, HOME, {
            HomeStore(
                discover,
                servers.store::client,
                cardOptions,
                setting(AppSettings.showServerNameOnHubs),
                servers.watchState,
                mediaActions,
                navigator,
                libraryRow.state,
                // As the sidebar's library rows.
                selectLibrary = ::pickLibrary,
                scope = scope,
                liveNow = liveNow.snapshot,
                liveNowArtwork = ::liveTvArtwork,
                tuneLiveNow = { channel, channels -> tuneLiveNow(channel, channels) },
                openLiveNowGame = { game -> sport.openFromLiveNow(game.match, game.league) { navigator.select(com.edde746.plezy.presentation.navigation.TopLevelDestination.SPORT) } },
                extras = homeRows.extras,
                yearRanges = plebzYears,
                recommendationFeedback = homeRows.feedbackActions,
                friendsPage = { plebzFriendsOffered.value },
                plexCurated = setting(AppSettings.showPlexCuratedRows),
                liveOnly = plebzLiveOnly,
                reloadLiveNow = liveNow::invalidate,
            ).also { home ->
                // Plebz: back on Home after Live TV, the row takes its favourites and layout again.
                scope.launch {
                    navigator.covered(Route.Home).collect { covered ->
                        if (!covered && liveTvVisited) {
                            liveTvVisited = false
                            liveNow.invalidate()
                        }
                    }
                }
            }
        }, { })
    }

    /**
     * A hub's View all ([Route.HubDetail]), kept while its route is on a stack: a hub of Home, else of the Libraries
     * Recommended tab; null for another route, or a hub neither shows any longer.
     */
    fun hubDetail(route: Route): HubDetailStore? {
        if (route !is Route.HubDetail) return null
        val discover = mutableDiscover.value
        val data = discover.state.value
        val toCard = { item: MediaItem -> item.toCardUi(ServerId.tryParse(item.serverId)?.let(servers.store::client), cardOptions.value) }
        val create: () -> HubDetailStore = if (route.hubId == HomeStore.CONTINUE_WATCHING_ID) {
            {
                HubDetailStore(
                    HomeStore.continueWatchingHub(data.onDeck, data.hasMoreContinueWatching),
                    client = null,
                    loadItems = discover::loadAllContinueWatching,
                    // Plebz: Continue Watching's own picture.
                    toCard = { item -> item.toCardUi(ServerId.tryParse(item.serverId)?.let(servers.store::client), cardOptions.value.forContinueWatching()) },
                    parentScope = scope,
                    watchStates = servers.watchStates.events,
                    edited = metadata.edited,
                    clientOf = { item -> ServerId.tryParse(item.serverId)?.let(servers.store::client) },
                    removals = servers.removals.events,
                )
            }
        } else if (com.edde746.plezy.presentation.home.PlebzHomeRows.brandOf(route.hubId) != null) {
            // Plebz: a brand row's View all: everything of the brand across the libraries, by title.
            val brand = com.edde746.plezy.presentation.home.PlebzHomeRows.brandOf(route.hubId)!!
            {
                val shown = homeRows.extras.value.brands.firstOrNull { it.brand == brand }?.items.orEmpty()
                HubDetailStore(
                    MediaHub(id = route.hubId, title = brand.displayName, type = "mixed", items = shown, size = shown.size),
                    client = null,
                    loadItems = { homeRows.brandRows.all(brand, homeRows.brandLibraries) },
                    toCard = toCard,
                    parentScope = scope,
                    watchStates = servers.watchStates.events,
                    edited = metadata.edited,
                    clientOf = { item -> ServerId.tryParse(item.serverId)?.let(servers.store::client) },
                    removals = servers.removals.events,
                )
            }
        } else if (route.hubId == com.edde746.plezy.presentation.home.PlebzHomeRows.RECOMMENDATIONS_ID || route.hubId == com.edde746.plezy.presentation.home.PlebzHomeRows.SEASON_ID) {
            // Plebz: "Empfehlungen für Dich" and the season's row are the app's own: their View all is the row's titles as a grid (it opened
            // an empty page, no server knowing the row).
            val shown = homeRows.extras.value.let { if (route.hubId == com.edde746.plezy.presentation.home.PlebzHomeRows.SEASON_ID) it.season?.items.orEmpty() else it.recommendations }
            if (shown.isEmpty()) return navigator.retained(route, HUB_DETAIL) as HubDetailStore?
            {
                HubDetailStore(
                    MediaHub(id = route.hubId, title = route.title, type = "mixed", items = shown, size = shown.size),
                    client = null,
                    loadItems = null,
                    toCard = toCard,
                    parentScope = scope,
                    watchStates = servers.watchStates.events,
                    edited = metadata.edited,
                    clientOf = { item -> ServerId.tryParse(item.serverId)?.let(servers.store::client) },
                    removals = servers.removals.events,
                )
            }
        } else {
            val hub = data.hubs.firstOrNull { hubKey(it.serverId, it.id) == route.hubId } ?: libraries()?.recommended()?.hub(route.hubId)
                ?: detailRelatedHub(route.hubId)
            if (hub == null) return navigator.retained(route, HUB_DETAIL) as HubDetailStore?
            {
                HubDetailStore(
                    hub,
                    hub.serverId?.let { ServerId.tryParse(it) }?.let(servers.store::client),
                    null,
                    toCard,
                    scope,
                    watchStates = servers.watchStates.events,
                    edited = metadata.edited,
                    removals = servers.removals.events,
                )
            }
        }
        return navigator.retain(route, HUB_DETAIL, create, HubDetailStore::close)
    }

    /** The related hub [key] of a detail on the shown stack (its View all opens over it). */
    private fun detailRelatedHub(key: String): MediaHub? = navigator.backStack.value.asReversed()
        .filterIsInstance<Route.MediaDetail>()
        .firstNotNullOfOrNull { (navigator.retained(it, DETAIL) as MediaDetailStore?)?.relatedHub(key) }

    private fun newDiscover(profileId: String?) = DiscoverStore(
        servers = servers.manager,
        aggregation = servers.aggregation,
        hiddenLibraries = servers.hiddenLibraries,
        libraries = servers.libraries.state.map { it.libraries }.stateIn(scope, SharingStarted.Eagerly, servers.libraries.libraries),
        onlineServerChanges = servers.store.onlineServersChanges,
        watchStates = servers.watchStates,
        deletions = servers.deletions,
        removals = servers.removals.events,
        libraryContent = servers.libraryContent,
        profileId = profileId,
        isProfileBinding = { profiles.bindState.value.unsettled },
        useGlobalHubs = { useGlobalHubs.value },
        // A server's push waits while video plays: the playback path stays quiet.
        isRefreshBlocked = { Route.Player in navigator.stacks.value },
        parentScope = scope,
        watchState = servers.watchState,
        awaitPlaybackReports = playbacks::awaitEnded,
    )

    /** Where the sign-in, profile and connection screens lead, and the PIN they ask for ([Onboarding.pin]). */
    val onboarding = Onboarding(
        navigator,
        platform::openUrl,
        platform::closeInAppBrowser,
        platform::exit,
        { appearance.value.tv },
        activeProfileId = { servers.profiles.active.value?.id },
        awaitEntry = ::awaitEntry,
    )

    /** Plebz: whether the active profile has a source: a server, or an IPTV playlist (the setup's "Fertig"). */
    private val plebzHasSource: StateFlow<Boolean> =
        combine(servers.store.state, servers.iptvSources.sources) { state, iptv -> state.serverIds.isNotEmpty() || iptv.isNotEmpty() }
            .stateIn(scope, SharingStarted.Eagerly, false)

    /** Plebz: Plebz 2.x's setup assistant. */
    val plebzSetup = com.edde746.plezy.presentation.onboarding.PlebzSetup(graph.data.deviceSettings, navigator, scope, plebzHasSource)

    /**
     * Plebz: where the app starts. Without any server connection, an active profile with an IPTV playlist goes into the
     * app ("Nur IPTV", as Plebz 2.x), not to the sign-in.
     */
    internal suspend fun plebzBootRoute(): BootRoute {
        val entry = profiles.bootRoute()
        if (entry != BootRoute.SIGN_IN || servers.connections.list().isNotEmpty()) return entry
        val active = profiles.active.value ?: return entry
        return if (servers.iptvSources.storedFor(active.id).isNotEmpty()) BootRoute.MAIN else entry
    }

    /** Plebz: a device's very first start (no connection, no profile, the setup never walked): the welcome shows. */
    internal suspend fun plebzFirstRun(): Boolean = try {
        servers.connections.list().isEmpty() && profiles.profiles.value.isEmpty() && !graph.data.deviceSettings.value(AppSettings.plebzSetupSeen)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        // Whatever failed to load, the sign-in it goes to is the safe start.
        false
    }

    /** Plebz: whether the app runs without any server, on IPTV alone. */
    internal suspend fun plebzIptvOnly(): Boolean = servers.connections.list().isEmpty()

    /**
     * Plebz: the sign-in's "Nur IPTV": a local profile without a server (an existing one without a PIN is reused rather
     * than a second one made), made active, and into the app on the setup's "Fast fertig", which asks for the playlist.
     * False when the switch didn't happen.
     */
    suspend fun startIptvOnly(): Boolean {
        val existing = profiles.profiles.value.filterIsInstance<com.edde746.plezy.profiles.LocalProfile>().firstOrNull { it.pinHash == null }
        val profile = existing ?: profiles.createLocalProfile(T.plebzSetup.defaultProfileName)
        if (profiles.active.value?.id != profile.id) {
            if (profiles.switchProfile(profile, onboarding.pin::ask) != com.edde746.plezy.profiles.ProfileSwitchResult.SWITCHED) return false
        }
        graph.data.deviceSettings.set(AppSettings.plebzSetupPending, true)
        onboarding.enterIptvOnly()
        return true
    }

    /** The profile menu's Reconnect. */
    val reconnect = ReconnectStore(servers.profiles, servers.manager, servers.store, servers.connectivity, scope)

    init {
        servers.profiles.pinPrompt = onboarding.pin::ask
        servers.profiles.pinAccepted = onboarding.pin::accepted
        platform.reminderNotifications?.let { notifications ->
            scope.launch { com.edde746.plezy.livetv.reminders.keepReminderNotices(reminders, notifications, platform.notificationPermission) }
        }
    }

    /**
     * Shows Settings (the user menu, the desktop's Settings chord): its tab, so a second Settings never stacks. Refused
     * while the player shows: false then.
     */
    fun openSettings(): Boolean {
        if (Route.Player in navigator.stacks.value) return false
        shell.select(TopLevelDestination.SETTINGS)
        return true
    }

    private val plebzSimklReconnect = com.edde746.plezy.trackers.PlebzSimklReconnect(graph.trackers.accounts, graph.data.deviceSettings)

    /**
     * Plebz: the active profile while it still has to be told to connect Simkl again, else null; never over the player,
     * the profile picker or the first run.
     */
    val plebzSimklReconnectDue: Flow<String?> = plebzSimklReconnect.due(
        combine(profiles.active, navigator.stacks) { profile, stacks ->
            profile?.id?.takeIf { Route.Player !in stacks && stacks.current.none { it.isAccountGate } }
        },
    )

    /**
     * Plebz: [profileId] answered the hint to connect Simkl again. With [connect], Services opens with the sign-in's code
     * ([pointer]: in the browser too).
     */
    fun plebzSimklReconnectAnswered(profileId: String, connect: Boolean, pointer: Boolean) {
        scope.launch { plebzSimklReconnect.told(profileId) }
        if (!connect || !openSettings()) return
        navigator.navigate(Route.Services)
        services(Route.Services)?.plebzReconnectWhenRead(TrackerService.SIMKL, pointer)
    }

    /** Home's user menu: the other profiles to switch to, Manage profiles, Settings, Log out. */
    val userMenu = UserMenuStore(profiles, removal, servers.connections, servers.bindings, onboarding.pin, onboarding, { openSettings() }, scope)

    /** Home's Server Tasks button and panel, over the online Plex servers' tasks. */
    val serverTasks = ServerTasksStore(serverTaskServers ?: PlexServerTasks(servers.manager, servers.store), appearance.map { it.formFactor }, scope)

    /** The sign-in [signInAgain] opened last, and the server it signs in again to. */
    private val reauth = MutableStateFlow<Pair<Route, ServerId>?>(null)

    /**
     * The banner over the app's screens while a server refuses the account; null while none does. While Sign in again is
     * open for an expired server, the banner above it doesn't offer it again for that server.
     */
    val authErrorBanner: StateFlow<AuthErrorBannerUi?> = run {
        fun banner() = authErrorBanner(servers.store.state.value, reauthOpenFor())
        combine(servers.store.state, navigator.stacks, reauth) { _, _, _ -> banner() }
            .stateIn(scope, SharingStarted.Eagerly, banner())
    }

    private fun reauthOpenFor(): Set<ServerId> =
        reauth.value?.takeIf { (route, _) -> route in navigator.stacks.value }?.let { setOf(it.second) }.orEmpty()

    /**
     * The banner's Sign in again, for the first server that refused the account's token: a Jellyfin or Emby server's
     * sign-in with its address and user filled in; a Plex server's account by PIN. Done, it closes back to this screen.
     */
    fun signInAgain() {
        val serverId = servers.store.state.value.authErrorServerIds.firstOrNull()
        val connection = serverId?.let { (servers.manager.client(it) as? MediaBrowserServerClient)?.connection as? JellyfinConnection }
        val route = when {
            connection != null -> Route.AddMediaBrowser(connection.dialect, profileId = null, url = connection.baseUrl, username = connection.userName)
            serverId != null -> Route.AddPlexAccount(profileId = null)
            else -> Route.AddConnection(profileId = null)
        }
        reauth.value = serverId?.let { route to it }
        navigator.navigate(route)
    }

    /** The first sign-in's store, kept while [route] is on a stack; null for another route. */
    fun signIn(route: Route): SignInStore? = (route as? Route.SignIn)?.let {
        // Plebz: with "Nur IPTV".
        navigator.retain(it, ACCOUNTS, { SignInStore(profiles, onboarding, onboarding.recoveryRequired, scope, iptvOnly = ::startIptvOnly) }, SignInStore::close)
    }

    fun profilePicker(route: Route): ProfilePickerStore? = (route as? Route.ProfilePicker)?.let {
        navigator.retain(it, ACCOUNTS, {
            ProfilePickerStore(it, profiles, removal, servers.connections, servers.bindings, onboarding.pin, onboarding, scope)
        }, ProfilePickerStore::close)
    }

    fun addProfile(route: Route): AddProfileStore? = (route as? Route.AddProfile)?.let {
        navigator.retain(it, ACCOUNTS, { AddProfileStore(profiles, onboarding.pin, onboarding, scope) }, AddProfileStore::close)
    }

    fun profileDetail(route: Route): ProfileDetailStore? = (route as? Route.ProfileDetail)?.let {
        navigator.retain(it, ACCOUNTS, {
            ProfileDetailStore(it, profiles, removal, servers.connections, servers.bindings, onboarding.pin, onboarding, scope)
        }, ProfileDetailStore::close)
    }

    /** Add connection's title and cards; null for another route. */
    fun addConnection(route: Route): Pair<String, List<AddConnectionOption>>? = (route as? Route.AddConnection)?.let { add ->
        addConnectionOptions(add, add.profileId?.let { id -> profiles.profiles.value.firstOrNull { it.id == id }?.displayName })
    }

    fun addPlexAccount(route: Route): AddPlexAccountStore? = (route as? Route.AddPlexAccount)?.let {
        navigator.retain(it, ACCOUNTS, { AddPlexAccountStore(it, profiles, onboarding, scope) }, AddPlexAccountStore::close)
    }

    fun addMediaBrowser(route: Route): AddMediaBrowserStore? = (route as? Route.AddMediaBrowser)?.let {
        navigator.retain(it, ACCOUNTS, { AddMediaBrowserStore(it, profiles, servers.connections, onboarding, scope) }, AddMediaBrowserStore::close)
    }

    fun editConnection(route: Route): EditConnectionStore? = (route as? Route.EditConnection)?.let {
        navigator.retain(it, ACCOUNTS, {
            EditConnectionStore(it, profiles, servers.connections, graph.http, onboarding, scope)
        }, EditConnectionStore::close)
    }

    fun borrowConnection(route: Route): BorrowStore? = (route as? Route.BorrowConnection)?.let {
        navigator.retain(it, ACCOUNTS, { BorrowStore(it, profiles, onboarding.pin, onboarding, scope) }, BorrowStore::close)
    }

    /** The server a music cast to this device plays from ([AppCast]): in memory only, found before the registered ones. */
    private var castMusicServer: MediaBackend? = null

    private fun castMusicServer(serverId: ServerId): MediaBackend? = castMusicServer?.takeIf { it.serverId == serverId }

    /**
     * The music session: its own audio player, queue and OS media controls, over the servers' clients and the shared
     * source resolver and progress reports. It follows the active profile: a switch saves and ends the previous
     * profile's session and brings back the new one's, parked paused.
     */
    val music: MusicPlaybackService = run {
        val registered = servers.manager.playbackServers()
        val playbackServers = object : PlaybackServers by registered {
            override fun client(serverId: ServerId): MediaBackend? = castMusicServer(serverId) ?: registered.client(serverId)

            override fun isServerVisible(serverId: ServerId): Boolean = castMusicServer(serverId) != null || registered.isServerVisible(serverId)

            override fun isClientOnline(serverId: ServerId): Boolean = castMusicServer(serverId) != null || registered.isClientOnline(serverId)
        }
        MusicPlaybackService(
            scope = graph.scope,
            audioPlayerFactory = platform::createMusicAudioPlayer,
            resolver = musicSources ?: PlaybackMusicSourceResolver(
                PlaybackSourceResolver(playbackServers, downloads?.videoSource ?: NoDownloadedVideos, servers.cachedPlaybackMetadata),
                { graph.data.deviceSettings.value(AppSettings.musicQualityPreset) },
            ),
            clients = { castMusicServer(it) ?: servers.manager.client(it) },
            settings = graph.data.deviceSettings,
            coordinator = graph.playbackCoordinator,
            foreground = graph.foreground,
            formFactor = platform.formFactor,
            appleAudioOutput = appleAudioOutput,
            system = platform.musicSystem,
            controls = platform.musicControls,
            discord = platform.discordPresence,
            discordPosters = graph.discordPosters,
            notifier = servers.watchStates,
            offlineQueue = OfflineProgressQueue { serverId, itemId, viewOffsetMs, durationMs ->
                servers.offlineWatchSync.queueProgressUpdate(serverId, itemId, viewOffsetMs, durationMs)
            },
        )
    }

    init {
        scope.launch {
            profiles.hydrated.first { it }
            profiles.active.map { it?.id }.distinctUntilChanged().collect { profileId ->
                music.switchProfile(profileId?.let { MusicSessionStore(graph.data.musicSessions, it) })
            }
        }
    }

    /** Plebz: the title paused in the player, for the screensaver to begin with; null for none, and for live TV. */
    fun saverPaused(): SaverPaused? {
        val active = playbacks.active.value?.takeIf { !playbacks.previewing.value } ?: return null
        val state = active.store.state.value
        val key = playbacks.playingKey.value ?: return null
        if (!state.paused || state.mode != PlaybackMode.VIDEO) return null
        val left = (active.store.timeline.value.durationSeconds - active.store.timeline.value.positionSeconds) * 1000
        return SaverPaused(key, state.title, left.toLong().takeIf { it > 0 })
    }

    /** Plebz: what [saverPaused] named plays on. */
    fun saverResume() {
        playbacks.active.value?.store?.dispatch(PlayerCommand.Play)
    }

    /** Plebz: no screensaver now: a video plays or opens, or a reminder asks. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val saverHeld: Flow<Boolean> = combine(
        playbacks.active.flatMapLatest { active -> active?.store?.state?.map { it.keepAwake } ?: flowOf(false) },
        reminderHost.shown,
    ) { playing, reminder -> playing || reminder != null }.distinctUntilChanged()

    /**
     * Plebz: a tile of the "Jetzt live" row opened from outside: its channel, or its game as the row opens it. The row
     * may still be loading (the link started the app): waited for a while, then the Live TV or Sport page.
     */
    private suspend fun openLiveNowCard(card: String) {
        if (card.startsWith(CARD_REMINDER)) reminders.find { launcherCardKey(CARD_REMINDER, it.key) == card }?.let { return tuneReminder(it) }
        fun com.edde746.plezy.livetv.LiveNowSnapshot.channel() =
            entries.firstOrNull { launcherCardKey(CARD_CHANNEL, com.edde746.plezy.presentation.home.liveNowCardId(it.channel)) == card }
        fun com.edde746.plezy.livetv.LiveNowSnapshot.game() =
            games.firstOrNull { launcherCardKey(CARD_GAME, com.edde746.plezy.presentation.home.liveNowGameCardId(it)) == card }
        val shown = if (card.startsWith(CARD_REMINDER)) null else withTimeoutOrNull(20.seconds) { liveNow.snapshot.first { it.channel() != null || it.game() != null } }
        val channel = shown?.channel()
        val game = shown?.game()
        when {
            channel != null -> tuneLiveNow(channel.channel, shown.channels)
            game != null -> sport.openFromLiveNow(game.match, game.league) {
                stopVideo()
                navigator.select(TopLevelDestination.SPORT)
            }
            else -> {
                stopVideo()
                shell.openAtRoot(if (card.startsWith(CARD_GAME)) TopLevelDestination.SPORT else TopLevelDestination.LIVE_TV)
            }
        }
    }

    /** Plebz: the first page of the watchlist the Merkliste place shows, as Plebz 2.x's home rows read it. */
    private suspend fun plebzWatchlistRow(): List<MediaItem> {
        val capable = catalogSources.value.watchlistCapableSources
        val chosen = graph.data.deviceSettings.value(AppSettings.watchlistSource)
        val source = capable.firstOrNull { it.id.id == chosen } ?: capable.firstOrNull() ?: return emptyList()
        return source.fetchRow(com.edde746.plezy.catalog.CatalogRowId.WATCHLIST, limit = 20).items.toMediaItems()
    }

    /** Plebz: summaries and logos for the watchlist's row on a launcher: the title's own page, then the user's TMDB. */
    private val plebzLauncherWatchlist = com.edde746.plezy.launcher.LauncherWatchlist(::serviceLanguage) { item ->
        val source = catalogSources.value.watchlistCapableSources.firstOrNull { it.id == item.source }
        val detail = source?.fetchDetail(item, castLimit = 0, relatedLimit = 0)?.item ?: item
        val lacking = detail.overview.isNullOrBlank() || detail.logoUrl.isNullOrEmpty()
        val added = if (lacking) com.edde746.plezy.tmdb.TmdbSubject.forCatalog(detail)?.let { plebzTmdb.resolve(it) } else null
        val filled = detail.copy(overview = detail.overview?.ifBlank { null } ?: added?.summary, logoUrl = detail.logoUrl ?: added?.logoUrl)
        // Nothing to say is no answer: the source may only have been away.
        filled.takeIf { !it.overview.isNullOrBlank() || it.logoUrl != null }
    }

    /** Plebz: the watchlist's title [target] names: no server has it, its page is the catalogue's. */
    private suspend fun plebzWatchlistTitle(target: com.edde746.plezy.links.PlayTarget.Catalog): CatalogItem? = runCatching { plebzWatchlistRow() }
        .getOrDefault(emptyList())
        .mapNotNull { it.catalogItem }
        .firstOrNull { item ->
            item.kind == target.kind && (
                item.ids.imdb != null && item.ids.imdb == target.ids.imdb || item.ids.tmdb != null && item.ids.tmdb == target.ids.tmdb ||
                    item.ids.tvdb != null && item.ids.tvdb == target.ids.tvdb || item.ids.plex != null && item.ids.plex == target.plexHash
                )
        }

    /** Acts on [link] in the active profile, its profile already applied. */
    private suspend fun launchLink(link: DeepLink, resolver: PlayLinkResolver) {
        when (link) {
            is DeepLink.Open, is DeepLink.ExternalPlayerReturn -> Unit
            // Plebz: a launcher's tile opens its title's page, on Home's stack so Back leads to the start page.
            is DeepLink.Details -> {
                val found = resolver.find(link.target)
                val route = when (found) {
                    is PlayLinkResolution.Item -> com.edde746.plezy.presentation.browse.detailRouteOf(found.item)
                    else -> (link.target as? com.edde746.plezy.links.PlayTarget.Catalog)?.let { plebzWatchlistTitle(it) }?.let(Route::CatalogDetail)
                }
                if (route == null) {
                    links.report((found as? PlayLinkResolution.Failure)?.reason ?: com.edde746.plezy.links.PlayLinkFailure.NOT_FOUND)
                } else {
                    stopVideo()
                    navigator.select(TopLevelDestination.HOME, route)
                }
            }
            is DeepLink.Place -> {
                stopVideo()
                when (link.place) {
                    com.edde746.plezy.links.LinkPlace.WATCHLIST -> shell.openAtRoot(TopLevelDestination.WATCHLIST)
                    com.edde746.plezy.links.LinkPlace.SPORT -> shell.openAtRoot(TopLevelDestination.SPORT)
                    com.edde746.plezy.links.LinkPlace.PROFILES -> navigator.navigate(Route.ProfilePicker(required = false))
                }
            }
            is DeepLink.Now -> openLiveNowCard(link.card)
            is DeepLink.Play -> when (val resolution = resolver.resolve(link)) {
                is PlayLinkResolution.Failure -> links.report(resolution.reason)
                // Replaces whatever plays.
                is PlayLinkResolution.Item -> resolution.item.let { item ->
                    play(PlayRequest.Item(ServerId(item.serverId!!), item.id, item, startPosition = if (link.fromStart) kotlin.time.Duration.ZERO else null /* Plebz */, offline = resolution.offline, showPlay = resolution.showPlay))
                }
                // The queue reports its own failures, as a shuffle from the show's page does.
                is PlayLinkResolution.Shuffle -> playQueues.launchShuffledShow(resolution.item).await().message?.let(links::report)
            }
            // Replaces whatever plays, as tuning from the guide does.
            is DeepLink.Live -> when (val result = link.channelLink.resolve(servers.store, isOffline = offline)) {
                is LiveTvLaunchResult.Ready -> playLive(result.launch)
                is LiveTvLaunchResult.Failed -> links.report(result.message)
            }
        }
    }

    /**
     * The music screens' ground: the [music] session, the servers, the navigator. Their stores come from
     * [musicNowPlaying], [musicAlbum], [musicArtist] and [musicPlaylist] (kept while their routes are on a stack) and
     * [musicMiniPlayer] (the app's).
     */
    val musicScreens = MusicScreens(
        playback = music,
        navigator = navigator,
        clients = servers.manager::client,
        serverOnline = servers.manager::isServerOnline,
        tv = platform.formFactor == FormFactor.TV,
        offline = combine(availability, servers.offlineMode.isOffline) { shown, noServer -> shown.offline || noServer }
            .stateIn(scope, SharingStarted.Eagerly, availability.value.offline || servers.offlineMode.isOffline.value),
        sleepTimerMinutes = setting(AppSettings.sleepTimerDuration),
        parentScope = scope,
        downloads = downloads?.let { ControllerMusicDownloads(it.controller, it.detail) },
    )

    /** The mini-player and the TV rail's Now Playing item. */
    val musicMiniPlayer: MiniPlayerStore = musicScreens.miniPlayer()

    fun musicNowPlaying(): NowPlayingStore? = navigator.retain(Route.NowPlaying, MUSIC, musicScreens::nowPlaying, NowPlayingStore::close)

    fun musicAlbum(route: Route.MusicAlbum): AlbumStore? = navigator.retain(route, MUSIC, { musicScreens.album(route) }, AlbumStore::close)

    fun musicArtist(route: Route.MusicArtist): ArtistStore? = navigator.retain(route, MUSIC, { musicScreens.artist(route) }, ArtistStore::close)

    fun musicPlaylist(route: Route.MusicPlaylist): MusicPlaylistStore? =
        navigator.retain(route, MUSIC, { musicScreens.playlist(route, mediaActions.menu::delete) }, MusicPlaylistStore::close)

    /**
     * Plays a library copy's own [trailer] (an item of a bound server) in the player: what a catalog title's Watch
     * trailer plays first. False when the item has no server.
     */
    fun playLibraryTrailer(trailer: MediaItem): Boolean {
        val serverId = trailer.serverId ?: return false
        play(PlayRequest.Item(ServerId(serverId), trailer.id, trailer))
        return true
    }

    /** Casting: allowed here as the setting says, its default following the layout (a phone in Force TV mode is a TV). */
    private val cast = AppCast(
        graph, platform, servers, playbacks, music, navigator,
        allowed = combine(graph.data.deviceSettings.observe(AppSettings.allowCasting), appearance) { stored, shown ->
            AppSettings.castingAllowed(stored, shown.formFactor)
        },
        setMusicServer = { server ->
            castMusicServer = server
            music.persistsSession = server == null
        },
        parentScope = scope,
    )

    /** This device as a cast sender: the picker, the target and its controls. */
    val castSender: CastSender get() = cast.sender

    /** This device as a cast receiver: its pairing prompt and the player's "Casting from" line. */
    val castReceiver: CastReceiver get() = cast.receiver

    /**
     * A cast receiver that isn't this device, living as long as this session: [device], playing through [playback],
     * announced through [discovery]. Development tools stand one in for a second device.
     */
    fun castPeerReceiver(device: CastPeerInfo, playback: CastPlayback, discovery: CastDiscovery): CastReceiver =
        cast.peerReceiver(device, playback, discovery)

    /** A cast sender that isn't this device, casting with this session's server access: as [castPeerReceiver]. */
    fun castPeerSender(device: CastPeerInfo, discovery: CastDiscovery): CastSender = cast.peerSender(device, discovery)

    /** The settings pages' stores. */
    val settings: SettingsStores = SettingsStores(graph, platform, SessionSettings(), scope, externalPlayers = externalPlayers, plebzTmdb = com.edde746.plezy.presentation.settings.PlebzTmdbParts(plebzTmdb, plebzTmdbKey) { plebzTmdbOn.value = it })

    /** Opens the web link [url] outside the app ([AppPlatform.openUrl]); any other link is dropped. */
    fun openUrl(url: String) {
        if (WebUrl.isWeb(url)) platform.openUrl(url)
    }

    private val mutableNotice = MutableStateFlow<MenuMessage?>(null)

    /**
     * A message over the app (an edit saved or failed, a sheet's parting word), outliving the screen that showed it;
     * null while none shows. [MenuMessage.isError] ones read as errors.
     */
    val notice: StateFlow<MenuMessage?> = mutableNotice.asStateFlow()

    /** Shows [text] over the app ([notice]), as an error when [isError]. */
    fun notify(text: String, isError: Boolean = false) {
        mutableNotice.value = MenuMessage(text, isError)
    }

    /** The [notice] showed: the UI clears it. */
    fun noticeShown() {
        mutableNotice.value = null
    }

    init {
        // The downloads' own messages: watched downloads removed ("Auto-removed: …") and episodes a sync rule queued.
        downloads?.controller?.let { controller ->
            scope.launch { merge(controller.autoRemovedMessages, controller.syncMessages).collect(::notify) }
        }
    }

    private val recentTags = RecentTags(graph.data.profileSettings)

    /** Metadata editing: an item's Edit, Quick Tag, Match and Unmatch, the editor's and the match screen's stores. */
    val metadata: MetadataEditing = MetadataEditing(
        deps = MetadataEditDeps(
            client = servers.manager::client,
            recentTags = { serverId, fieldId ->
                profiles.active.value?.id?.ifEmpty { null }?.let { recentTags.recentTags(it, serverId, fieldId) }.orEmpty()
            },
            addRecentTags = { tags, serverId, fieldId ->
                profiles.active.value?.id?.ifEmpty { null }?.let { recentTags.addRecentTags(tags, it, serverId, fieldId) }
            },
            notify = ::notify,
            close = { navigator.pop(it) },
            edited = { serverId, itemId -> metadata.onEdited(serverId, itemId) },
        ),
        navigator = navigator,
        isOwnerOrAdmin = servers.manager::isOwnerOrAdmin,
        activeProfile = { profiles.active.value },
        scope = scope,
    )

    init {
        scope.launch { metadata.edited.collect { mutableDiscover.value.refreshEdited(it.serverId, it.itemId) } }
    }

    /**
     * Ends the app for a quit (the window closed, the app told to quit), before [close]: the playback stops and its last
     * reports go out, then the trackers hear the stop, each waited for up to [EXIT_STEP_TIMEOUT].
     */
    suspend fun shutdownForExit(): Unit = withContext(Dispatchers.Main.immediate) {
        if (withTimeoutOrNull(EXIT_STEP_TIMEOUT) { playbacks.shutdownVideo() } == null) {
            Log.w(TAG) { "the playback's last reports didn't finish within $EXIT_STEP_TIMEOUT of the quit" }
        }
        // The hub bounds its own stop by the same time.
        trackersStopped = true
        graph.trackers.shutdown()
    }

    /** [shutdownForExit] stopped the trackers: [close] leaves them be. */
    private var trackersStopped = false

    /**
     * Ends the playback (the trackers' too), releases the screens' stores, the music session, the profile's accounts,
     * the downloads and the servers. Later calls do nothing.
     */
    fun close() {
        watch.close()
        playbacks.close()
        closeRatingSheet()

        reconnect.close()
        shell.close()
        musicMiniPlayer.close()
        navigator.close()
        music.close()
        downloads?.close()
        cast.close()
        mutableDiscover.value.close()
        settings.close()
        servers.close()
        // The open playback's stop goes out, within the hub's own time limit, in the app's scope.
        if (!trackersStopped) graph.scope.launch { graph.trackers.shutdown() }
        supporter.close()
        scope.cancel()
        matcher?.dispose()
        catalog.release()
        seerr.close()
    }

    /** The active profile's Plex identity and token, the Home user's own when it holds one. */
    private suspend fun activePlexToken(): ActivePlexToken? {
        val active = profiles.active.value
        val bindings = active?.let { servers.bindings.listForProfile(it.id) }.orEmpty()
        val identity = resolveActivePlexIdentity(active, bindings, servers.connections.list()) ?: return null
        return resolveActivePlexToken(identity, active, bindings, allowAccountTokenForHomeUser = true)?.takeIf { it.token.isNotEmpty() }
    }

    private suspend fun plexDiscoverSession(): PlexDiscoverSession? {
        val token = activePlexToken() ?: return null
        return PlexDiscoverSession(token.token, servers.identity.getOrCreateClientIdentifier()).takeIf { it.isUsable }
    }

    /** The interface language as Plex Discover and Seerr take it: `zh-TW` for Traditional Chinese, else its language code. */
    private fun serviceLanguage(): String {
        val shown = Locales.resolve(T.locale)
        return if (shown == "zh-Hant") "zh-TW" else shown.substringBefore('-')
    }

    private fun detailDeps() = DetailDeps(
        client = { servers.manager.client(it)?.let(detailClientStandIn) },
        watchActions = servers.watchActions,
        watchState = servers.watchState,
        watchEvents = servers.watchStates.events,
        deletions = servers.deletions.events,
        removals = servers.removals.events,
        play = ::play,
        cardOptions = { cardOptions.value },
        tv = appearance.value.tv,
        communityRatings = { item, client ->
            profiles.active.value?.id?.let { profileId ->
                graph.trackers.ratings.forLibraryItem(profileId, item, client)
            } ?: emptyFlow()
        },
        scoringTrackers = { scoringTrackerConnected.value },
        downloads = downloads?.let { ControllerDetailDownloads(it.controller, it.detail) },
        shuffle = playQueues::launchShuffledShow,
        previewTracks = { item, client, fetched ->
            previewDetailTracks(item, client, versionPreferences, fetched, cardOptions.value.dolbyVisionDisabled)
        },
        savedVersion = { item -> versionPreferences.saved(item)?.resolveIndex(item.mediaVersions.orEmpty()) },
        currentQuality = { playbacks.defaultQuality() },
        trackInvalidations = graph.data.deviceSettings.observe(AppSettings.mediaVersionPreferences).drop(1),
        offline = downloads?.let { DownloadsOfflineDetail(it.controller, servers.offlineWatch) },
        edited = metadata.edited,
        deviceOffline = { !servers.offlineMode.state.value.connectivity.hasNetwork },
        pruneDistantSeasons = appearance.value.tv && platform.lowEndHardware,
        seasonPostersOnTabs = { seasonPostersOnTabs.value },
        playingKey = playingKey,
        awaitPlaybackReports = playbacks::awaitEnded,
        placeIn = navigator::placeIn,
        plexPeople = ::plexPeople,
        // Plebz: "Geschaut".
        friendsWatched = ::plebzFriendsWatched,
        requests = graph.requestDispatcher,
        // Plebz: the Fassungen button's copies.
        copies = ::plebzCopiesOf,
    )

    /**
     * Plebz: every library copy of [item] (a movie or show) on the visible servers, by its catalogue ids; without any,
     * only the server's own guid, never the title alone (two films may share it).
     */
    private suspend fun plebzCopiesOf(item: MediaItem, client: MediaBackend): List<MediaItem> {
        val ids = client.fetchExternalIds(item.id)
        if (!ids.hasCatalogIds && item.guid.isNullOrBlank()) return emptyList()
        val titles = listOfNotNull(item.title?.takeIf { it.isNotBlank() }, item.originalTitle?.takeIf { it.isNotBlank() }).distinct()
        val serverIds = servers.store.state.value.expectedServerIds.toSet()
        return servers.aggregation.findByExternalIdsAcrossServers(ids, item.kind, serverIds, titles, item.year, item.guid).items
    }

    private val seasonPostersOnTabs = graph.data.deviceSettings.observe(AppSettings.showSeasonPostersOnTabs)
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val versionPreferences = MediaVersionPreferences(graph.data.deviceSettings)

    /** The detail store of [route], kept while the route is on a stack. */
    fun mediaDetail(route: Route.MediaDetail): MediaDetailStore? =
        navigator.retain(route, DETAIL, { MediaDetailStore(route, detailDeps(), scope) }, MediaDetailStore::close)

    /** The actor screen's store of [route]. */
    fun person(route: Route.Person): PersonStore? = navigator.retain(
        route,
        DETAIL,
        { PersonStore(route, servers.manager.client(route.serverId), { cardOptions.value }, ::localToday, scope) },
        PersonStore::close,
    )

    /** Plebz: a Plex Discover account is connected, so cast members and people open their Plex person page. */
    private fun plexPeople(): Boolean = catalog.state.value.connected.any { it is PlexCatalogSource }

    /** Plebz: the Plex person page's store of [route] (Plebz 2.x's person stage). */
    fun plexPerson(route: Route.PlexPerson): PlexPersonStore? = navigator.retain(
        route,
        DETAIL,
        {
            PlexPersonStore(
                route,
                plexSource = { catalog.state.value.connected.firstOrNull { it is PlexCatalogSource } as? PlexCatalogSource },
                findOwned = { name ->
                    servers.hiddenLibraries.ensureInitialized()
                    servers.aggregation.findPersonTitlesAcrossServers(name, servers.hiddenLibraries.hiddenLibraryKeys)
                },
                clientFor = servers.manager::client,
                cardOptions = { cardOptions.value },
                parentScope = scope,
            )
        },
        PlexPersonStore::close,
    )

    /** The collection screen's store of [route]. */
    fun collection(route: Route.CollectionDetail): CollectionStore? = navigator.retain(
        route,
        DETAIL,
        {
            CollectionStore(
                route,
                servers.manager.client(route.serverId),
                { cardOptions.value },
                playQueues::launchCollection,
                servers.libraryRefresh.collectionsChanged,
                scope,
                offline = downloads?.let { DownloadsOfflineCollection(it.controller, servers.watchActions) { servers.offlineMode.isOffline.value } },
                removals = servers.removals.events,
            )
        },
        CollectionStore::close,
    )

    /** The Search destination's store. */
    fun search(route: Route): SearchStore? {
        if (route != Route.Search) return null
        val deps = SearchDeps(
            search = { query, hidden ->
                servers.aggregation.searchAcrossServers(query, hiddenLibraryKeys = hidden, serverOrder = servers.libraries.librariesServerOrder)
            },
            hiddenLibrariesReady = { servers.hiddenLibraries.ensureInitialized() },
            hiddenLibraryKeys = { servers.hiddenLibraries.hiddenLibraryKeys },
            hiddenLibraryChanges = servers.hiddenLibraries.state.map { it.hiddenLibraryKeys },
            client = servers.manager::client,
            serverCount = { servers.store.state.value.totalServerCount },
            libraryLabel = servers.libraries::libraryLabelFor,
            cardOptions = { cardOptions.value },
            open = { mediaActions.open(it, playDirectly = false) },
            menu = { mediaActions.menu.open(it) },
            watchStates = servers.watchStates.events,
            edited = metadata.edited,
            fetchItem = { serverId, id -> servers.manager.client(serverId)?.fetchItem(id) },
            sessionExpired = servers.store.state.map { state -> state.authErrorServers.map { it.displayName } },
            plexPeople = ::plexPeople,
            // Plebz: Explore's catalogue answers too ("Nicht in deinen Mediatheken", Plebz 2.x).
            catalogSearch = { query -> catalog.state.value.active?.search(query).orEmpty() },
            openCatalog = { navigator.navigate(Route.CatalogDetail(it)) },
        )
        return navigator.retain(route, SEARCH, { SearchStore(deps, scope) }, SearchStore::close)
    }

    /** What the settings pages read of this session: the libraries, the profiles and their accounts. */
    private inner class SessionSettings : SettingsSession {
        // Plebz: the favourite club's choice, from the German leagues' tables (in table order, as Plebz 2.x).
        override suspend fun sportClubs() = com.edde746.plezy.sport.SportLeague.entries.filter { it.isDomestic }.mapNotNull { league ->
            val season = sportRepository.current(league)?.season ?: return@mapNotNull null
            val teams = sportRepository.table(league, season)?.map { it.team }?.sortedBy { it.name.lowercase() }.orEmpty()
            teams.takeIf { it.isNotEmpty() }?.let { league to it }
        }

        override val perks: StateFlow<ThemePerks> = supporter.unlocked
            .map { ThemePerks(available = supporter.available, unlocked = it) }
            .stateIn(scope, SharingStarted.Eagerly, ThemePerks(available = supporter.available, unlocked = supporter.unlocked.value))
        override val servicesSummary: StateFlow<String> get() = this@AppSession.servicesSummary
        override val hasLibraries: StateFlow<Boolean> = run {
            fun shown() = manageLibrariesShown(
                servers.libraries.state.value, servers.profiles.active.value != null,
                servers.profiles.bindState.value.unsettled, servers.store.state.value.totalServerCount,
            )
            combine(servers.libraries.state, servers.profiles.active, servers.profiles.bindState, servers.store.state) { _, _, _, _ -> shown() }
                .stateIn(scope, SharingStarted.Eagerly, shown())
        }
        override val hasCatalog: StateFlow<Boolean> =
            catalog.state.map { it.hasAnySource }.stateIn(scope, SharingStarted.Eagerly, catalog.state.value.hasAnySource)
        override val hasSeerr: StateFlow<Boolean> = seerr.client.map { it != null }.stateIn(scope, SharingStarted.Eagerly, seerr.client.value != null)
        override val profiles: StateFlow<List<Profile>> get() = servers.profiles.profiles
        override val activeProfile: StateFlow<Profile?> get() = servers.profiles.active
        override val profileBinding: StateFlow<Boolean> = run {
            val profiles = servers.profiles
            fun binding() = !profiles.hydrated.value || (profiles.active.value != null && profiles.bindState.value.unsettled)
            combine(profiles.hydrated, profiles.active, profiles.bindState) { _, _, _ -> binding() }
                .stateIn(scope, SharingStarted.Eagerly, binding())
        }

        override val accountPreferences: AccountPreferencesController get() = this@AppSession.accountPreferences

        override suspend fun accountPreferenceAccounts(): List<AccountPreferenceAccount> = preferenceAccounts().first

        override suspend fun reloadLibraries() {
            servers.hiddenLibraries.refresh()
            scope.launch { servers.libraries.refresh() }
        }

        // Plebz: the full backup's dialog runs over Settings ([plebzBackup]).
        override fun startPlebzBackup(platform: String) = plebzBackup.create(platform)

        override fun plebzBackupOpened(bytes: ByteArray): Boolean = plebzBackup.opened(bytes)

        // Plebz: "Empfehlungen zurücksetzen" on Settings > Startseite.
        override suspend fun resetRecommendationFeedback() = homeRows.resetFeedback()

        override suspend fun resetDownloadLocation() {
            downloads?.controller?.resetDownloadLocation()
        }

        override val castSenders: Flow<List<CastPeerInfo>> get() = cast.senders.peers.map { peers -> peers.map { it.device } }

        override suspend fun forgetCastSender(id: String) = cast.senders.forget(id)

        override fun notifyError(text: String) = notify(text, isError = true)
    }

    /**
     * The start is over and the main screen shows (set by [RootSession] as it shows the main screen; a development
     * session is primed from the start): returns from the background act only then.
     */
    internal var primed = true

    private val resumeGate = ResumeGate(graph.timeSource)

    init {
        scope.launch {
            // Visibility, not activation: a Mac window left in sight while another app is in front was never away.
            graph.visible.drop(1).collect { foreground ->
                if (!foreground) return@collect resumeGate.backgrounded(videoInSight = playbacks.videoStaysInSight)
                val resume = resumeGate.resumed() ?: return@collect
                if (!primed) return@collect
                scope.launch { seerr.refreshUser() }
                if (resume.staleRefresh && !offline && playbacks.active.value == null && servers.store.state.value.hasConnectedServers) {
                    Log.i(TAG) { "back after a long background: reloading the content" }
                    scope.launch { servers.libraries.refresh() }
                    refreshContentTabs()
                }
                val prompt = shouldPromptProfileOnResume(
                    resumedFromBackground = resume.prompt,
                    offline = offline,
                    pickerShown = navigator.backStack.value.any { it is Route.ProfilePicker },
                    desktop = platform.formFactor == FormFactor.DESKTOP,
                    castReceiving = castReceiver.state.value.castingFrom != null,
                )
                // The picker shows over an open player, which stays paused until a profile is chosen.
                if (prompt && !links.selectsProfile && profiles.requiresSelectionOnOpen()) {
                    scope.launch { playbacks.holdForProfilePick { onboarding.pickProfile() } }
                }
            }
        }
    }

    private companion object {
        const val TAG = "AppSession"

        /** How long a quit waits for each of its steps: the playback's last reports, the trackers' stop. */
        val EXIT_STEP_TIMEOUT = 3.seconds

        const val DETAIL = "detail"
        const val DETAIL_WATCHLIST = "detailWatchlist"
        const val SEARCH = "search"
        const val MUSIC = "music"
        const val SERVICES = "services"
        const val ACCOUNTS = "accounts"
        const val EXPLORE = "explore"
        const val CATALOG_SEARCH = "catalogSearch"
        const val EXPLORE_ROW = "exploreRow"
        const val PLEBZ_FRIENDS = "plebzFriends"
        const val PLEBZ_TRAILER_STAGE = "plebzTrailerStage"
        const val PLEBZ_WATCHLIST = "plebzWatchlist"

        /** Plebz: the most favourites one library adds to the Merkliste place. */
        const val PLEBZ_FAVOURITES_LIMIT = 500

        /** Plebz: the artwork sizes of the Merkliste place's catalog cards (as the friends row's). */
        const val PLEBZ_WATCHLIST_POSTER_PX = 480
        const val PLEBZ_WATCHLIST_BACKDROP_PX = 1280
        const val CATALOG_DETAIL = "catalogDetail"
        const val SEERR_REQUEST = "seerrRequest"
        const val SEERR_PERSON = "seerrPerson"
        const val SEERR_CONNECT = "seerrConnect"
        const val SEERR_SETTINGS = "seerrSettings"
        const val LIVE_TV = "liveTv"
        const val LIVE_TV_SCHEDULE = "liveTvSchedule"

        /** How long a show schedule opened without the Live TV screen's channels waits for its server's Live TV. */
        val SCHEDULE_SERVER_WAIT = 20.seconds
        const val HOME = "home"
        const val HUB_DETAIL = "hubDetail"
        const val PLAYLIST = "playlist"
        const val LIBRARIES = "libraries"

    }
}

/**
 * Shows the interface in the language [stored] in [AppSettings.appLocale]: none follows the device's languages
 * ([InterfaceLocale.setSystemLanguages]), a name this build doesn't know is English ([AppLocale.fromStored]). Where
 * the system keeps the app's language ([InterfaceLocale.systemSetting]), a language set there wins: it was picked in
 * the system's settings while the app wasn't running (every pick in the app is written there).
 */
internal fun applyInterfaceLanguage(stored: String?) {
    InterfaceLocale.setChosen(InterfaceLocale.systemSetting?.tag ?: AppLocale.fromStored(stored)?.tag)
}

/** A device without downloads (Apple TV): offline watch state finds nothing downloaded. */
internal object NothingDownloaded : OfflineWatchDownloads {
    override suspend fun downloadedClientScopeId(globalKey: String): String? = null

    override suspend fun ownedDownloads(profileId: String): List<DownloadedWatchItem> = emptyList()

    override suspend fun downloadedEpisodesForShow(showGlobalKey: String): List<MediaItem> = emptyList()

    override suspend fun metadata(globalKey: String): MediaItem? = null

    override suspend fun deleteWatchedDownload(globalKey: String) = Unit
}

private const val TAG = "AppSession"

/** Plebz: what the tracker-led progress is bound to; one value per change of any part. */
private data class PlebzTrackerBinding(
    val profileId: String?,
    val trackerLed: Boolean,
    val simkl: com.edde746.plezy.trackers.TrackerBinding?,
    val online: List<ServerId>,
)
