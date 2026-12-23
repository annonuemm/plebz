package com.edde746.plezy.presentation.home

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.presentation.browse.CardOptions
import com.edde746.plezy.presentation.browse.HubUi
import com.edde746.plezy.presentation.browse.MenuExtra
import com.edde746.plezy.presentation.browse.MenuIcon
import com.edde746.plezy.presentation.browse.MenuPlace
import com.edde746.plezy.presentation.browse.LoadState
import com.edde746.plezy.presentation.browse.MediaActions
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.browse.toCardUi
import com.edde746.plezy.presentation.browse.toHubUi
import com.edde746.plezy.presentation.browse.isMixedHub
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.image.ImageKind
import com.edde746.plezy.livetv.LiveNowSnapshot
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.presentation.browse.HubIcon
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.PlaceholderKind
import kotlin.time.Clock
import kotlin.time.Instant
import com.edde746.plezy.presentation.layout.hubShape
import com.edde746.plezy.presentation.navigation.PlezyNavigator
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.servers.DEFAULT_HUB_LIBRARY_KINDS
import com.edde746.plezy.servers.WatchStateStore
import com.edde746.plezy.strings.T
import com.edde746.plezy.model.EpisodePosterMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.edde746.plezy.presentation.libraries.PlebzYearRanges
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Home as the UIs draw it ([HomeStore]).
 *
 * @param load LOADING while Continue Watching is on its way and nothing shows (a spinner), ERROR when the first load
 *   failed (with [error], the failure's own text, and Retry), EMPTY when both halves loaded nothing.
 * @param continueWatching Continue Watching's row (Home's first shelf), null while empty.
 * @param hubsLoading the hubs are on their way with none shown: loading shelves.
 * @param failedServers the servers Home shows without, as a notice with Retry above the hubs ([DiscoverState.failedServerIds],
 *   coming with the rows that leave them out); null when none failed or outside CONTENT.
 * @param retrying a pass is under way while [failedServers] shows: its Retry's spinner.
 * @param message a one-off message to show (a failed Refresh), until [HomeStore.messageShown].
 * @param libraries the visible libraries' shortcuts, after Home's own in its chip row ([libraryShortcuts]).
 * @param loadingShape the shape Continue Watching's loading shelf takes: its cards' usual shape under the card
 *   settings (wide with episode thumbnails), so the row keeps its height as the cards arrive.
 * @param shortcutsShown the chip row shows: it has been whole ([LibraryRow.settled], as the profile's servers answered,
 *   now or the last time, [KnownLibraryRow]) while this Home lived, so the row shows at once rather than change in
 *   steps, and stays while the libraries load again.
 * @param loadingHubs the shapes of the hubs' loading shelves while [hubsLoading], one per shelf: the shapes of the rows
 *   to come as the chip row's libraries tell them ([homeLoadingShelves]), none until the row is whole, so no shelf
 *   changes shape under the user.
 */
data class HomeUiState(
    val load: LoadState,
    val continueWatching: HubUi?,
    val hubs: List<HubUi>,
    val hubsLoading: Boolean,
    val error: String?,
    val failedServers: String? = null,
    val retrying: Boolean = false,
    val message: String? = null,
    val libraries: List<LibraryShortcutUi> = emptyList(),
    val loadingShape: CardShape = CardShape.POSTER,
    val shortcutsShown: Boolean = true,
    val loadingHubs: List<CardShape> = emptyList(),
    // Plebz: nothing to show and no media server to ask, only Live TV: Home says how it fills ([LoadState.EMPTY]).
    val liveOnly: PlebzLiveOnly? = null,
) {
    /** Every row in order: Continue Watching, then the hubs. */
    val rows: List<HubUi> get() = listOfNotNull(continueWatching) + hubs
}

/** Plebz: the profile has Live TV but no media server; [favouritesShow] while the "Jetzt live" row is switched on. */
data class PlebzLiveOnly(val favouritesShow: Boolean)

/** The hubs' loading shelves where the libraries tell nothing of the rows to come. */
private val GENERIC_LOADING_SHELVES = List(3) { CardShape.POSTER }

/**
 * The shapes of Home's loading shelves under the chips once its [libraries] (the visible ones, in the hubs' order) are
 * known: a Jellyfin or Emby library of a kind Home lists has one row there, its Recently Added (Latest Albums for music),
 * whose shape its kind decides: wide for home and music videos, square for music, a poster for movies and shows. A Plex
 * library's rows are its server's hubs, as many as it sends, so from the first Plex library on the shelves stay posters.
 */
fun homeLoadingShelves(libraries: List<LibraryShortcutUi>): List<CardShape> {
    val known = libraries.asSequence()
        .takeWhile { it.backend.usesMediaBrowserApi }
        .filter { it.kind in DEFAULT_HUB_LIBRARY_KINDS }
        .map {
            when (it.kind) {
                MediaKind.CLIP -> CardShape.WIDE
                MediaKind.ARTIST -> CardShape.SQUARE
                else -> CardShape.POSTER
            }
        }
        .take(GENERIC_LOADING_SHELVES.size)
        .toList()
    return known + GENERIC_LOADING_SHELVES.drop(known.size)
}

/**
 * Home's screen state over the active profile's [DiscoverStore] ([discover] follows profile switches): the rows as
 * cards under the card settings ([cardOptions]), the server's name after a hub's title when [showServerName] is on or
 * the hubs come from several servers, the chip row's libraries ([libraryRow]), and what the screen does: open a card
 * ([open], Continue Watching's play directly), View all ([openHub]), Refresh ([refresh], a failure as
 * [HomeUiState.message], [refreshing] until it ends), the card's menu ([menu]), a library's shortcut ([openLibrary], as
 * the sidebar's library rows: [selectLibrary]). Its [state] starts from its sources' current values, so Home's first
 * frame is as whole as they are. Main thread only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeStore(
    private val discover: StateFlow<DiscoverStore>,
    private val clients: (ServerId) -> MediaBackend?,
    private val cardOptions: StateFlow<CardOptions>,
    showServerName: StateFlow<Boolean>,
    watchState: WatchStateStore?,
    private val actions: MediaActions,
    private val navigator: PlezyNavigator,
    libraryRow: StateFlow<LibraryRow>,
    private val selectLibrary: (globalKey: String) -> Unit,
    private val scope: CoroutineScope,
    // Plebz: the "Jetzt live" row under Continue Watching, its channels' artwork, and a tune from it.
    private val liveNow: StateFlow<LiveNowSnapshot> = MutableStateFlow(LiveNowSnapshot()),
    private val liveNowArtwork: (serverId: String?, path: String?, kind: ImageKind) -> Artwork? = { _, _, _ -> null },
    // Plebz: a game of the "Jetzt live" row opened.
    private val openLiveNowGame: (com.edde746.plezy.livetv.LiveNowGame) -> Unit = {},
    private val tuneLiveNow: (channel: LiveTvChannel, channels: List<LiveTvChannel>) -> Unit = { _, _ -> },
    private val now: () -> Instant = { Clock.System.now() },
    // Plebz: the home screen's own rows (recommendations, friends, brand rows), placed by [withLiveNow].
    private val extras: StateFlow<PlebzHomeExtras> = MutableStateFlow(PlebzHomeExtras()),
    // Plebz: the year filter (Plebz 2.x's), on the rows when it reaches beyond the libraries; Continue Watching stays whole.
    private val yearRanges: StateFlow<PlebzYearRanges> = MutableStateFlow(PlebzYearRanges()),
    // Plebz: "Mehr davon" / "Weniger davon" on a recommendation's menu (Plebz 2.x's); null offers neither.
    private val recommendationFeedback: PlebzRecommendationFeedbackActions? = null,
    // Plebz: Explore's Friends page is offered (its switch on): the friends' row's View all opens it.
    private val friendsPage: () -> Boolean = { false },
    // Plebz: Plex's own themed rows ([isPlexCurated]) show; off, they leave without a reload.
    private val plexCurated: StateFlow<Boolean> = MutableStateFlow(true),
    // Plebz: the profile has no media server, only Live TV ("Nur IPTV"); no server to load from is no failure then.
    private val liveOnly: StateFlow<PlebzLiveOnly?> = MutableStateFlow(null),
    private val reloadLiveNow: () -> Unit = {},
) {
    private val data: Flow<DiscoverState> = combine(
        discover.flatMapLatest { store ->
            store.state.flatMapLatest { state ->
                // Continue Watching's and the hubs' progress and watched marks follow the watch-state overlay between fetches.
                watchState?.freshWatchState(state.onDeck + state.hubs.flatMap { it.items })?.map(state::withItems) ?: flowOf(state)
            }
        },
        yearRanges,
        plexCurated,
        ::arranged,
    )

    /** Plebz: [state]'s rows as the viewer wants them: Plex's themed ones only when [curated], the titles within [years]. */
    private fun arranged(state: DiscoverState, years: PlebzYearRanges, curated: Boolean): DiscoverState =
        withYears(if (curated) state else state.copy(hubs = state.hubs.filterNot { it.isPlexCurated }), years)

    /** Plebz: [state]'s rows without the titles [years] leave out; a row left empty drops out ([uiState]). */
    private fun withYears(state: DiscoverState, years: PlebzYearRanges): DiscoverState =
        if (!years.beyondLibraries || years.isEmpty) state else state.copy(hubs = state.hubs.map(years::filter))
    private val mutableMessage = MutableStateFlow<String?>(null)
    private val mutableRefreshing = MutableStateFlow(false)

    /** The most recent [refresh] is still running; the rows keep showing meanwhile. */
    val refreshing: StateFlow<Boolean> = mutableRefreshing.asStateFlow()

    /** Bumped by every [refresh]; only the latest one ends [refreshing]. */
    private var refreshes = 0

    /** The chip row has been whole ([HomeUiState.shortcutsShown]). */
    private var shortcutsShown = false

    // Plebz: the clock the "Jetzt live" row's times are in, the platform's ([setUse24HourClock]).
    private val clock24 = MutableStateFlow(true)

    val state: StateFlow<HomeUiState> = combine(
        combine(data, cardOptions, showServerName, mutableMessage, libraryRow, ::uiState),
        liveNow,
        clock24,
        extras,
        liveOnly,
        ::withLiveNow,
    ).stateIn(
        scope,
        SharingStarted.Eagerly,
        withLiveNow(uiState(arranged(discover.value.state.value, yearRanges.value, plexCurated.value), cardOptions.value, showServerName.value, null, libraryRow.value), liveNow.value, clock24.value, extras.value, liveOnly.value),
    )

    /** Plebz: the platform's clock setting, for the "Jetzt live" row's times. */
    fun setUse24HourClock(use24HourClock: Boolean) {
        clock24.value = use24HourClock
    }

    /**
     * Plebz: [state] with the "Jetzt live" row ([liveNowHub]) first among the hubs, under Continue Watching, and the
     * home screen's own rows ([extras]) after it, placed among the servers' rows ([plebzHomeOrder]).
     */
    private fun withLiveNow(state: HomeUiState, snapshot: LiveNowSnapshot, clock24: Boolean, extras: PlebzHomeExtras, liveOnly: PlebzLiveOnly?): HomeUiState {
        if (liveOnly == null && (state.load == LoadState.ERROR || state.load == LoadState.LOADING)) return state
        val row = liveNowHub(snapshot, liveNowArtwork, clock24, now().epochSeconds)
        val options = cardOptions.value
        val years = yearRanges.value
        val recommendations = ownHub(PlebzHomeRows.RECOMMENDATIONS_ID, T.plebzHome.recommendedForYou, years.filter(extras.recommendations), more = false, options)
        val friends = friendsHub(extras.friends.filter { years.allows(it.item.toMediaItem()) })
        val brands = extras.brands.mapNotNull { ownHub(PlebzHomeRows.BRAND_PREFIX + it.brand.shortcut, it.brand.displayName, years.filter(it.items), it.more, options) }
        val season = extras.season?.let { ownHub(PlebzHomeRows.SEASON_ID, seasonTitle(it.season), years.filter(it.items), more = false, options) }
        if (row == null && recommendations == null && friends == null && season == null && brands.isEmpty()) {
            if (liveOnly == null || state.rows.isNotEmpty()) return state
            val waiting = liveOnly.favouritesShow && !snapshot.asked
            return state.copy(load = if (waiting) LoadState.LOADING else LoadState.EMPTY, hubsLoading = false, error = null, liveOnly = liveOnly.takeUnless { waiting })
        }
        val hubs = listOfNotNull(row) + plebzHomeOrder(extras.position, recommendations, friends, brands, state.hubs, season)
        if (liveOnly != null) return state.copy(load = LoadState.CONTENT, hubs = hubs, hubsLoading = false, error = null)
        return state.copy(load = LoadState.CONTENT, hubs = hubs)
    }

    private fun seasonTitle(season: PlebzSeason): String = when (season) {
        PlebzSeason.CHRISTMAS -> T.plebzHome.seasonChristmas
        PlebzSeason.HALLOWEEN -> T.plebzHome.seasonHalloween
        PlebzSeason.VALENTINE -> T.plebzHome.seasonValentine
        PlebzSeason.EASTER -> T.plebzHome.seasonEaster
        PlebzSeason.FESTIVAL -> T.plebzHome.seasonFestival
    }

    /** Plebz: one of the home screen's own rows of server titles, each card drawn by its own server; null when empty. */
    private fun ownHub(id: String, title: String, items: List<MediaItem>, more: Boolean, options: CardOptions): HubUi? {
        if (items.isEmpty()) return null
        val mixed = options.copy(mixedHub = isMixedHub(items, options.episodePosterMode))
        val cards = items.map { it.toCardUi(client(it), mixed) }
        return HubUi(id = id, title = title, items = cards, shape = hubShape(cards.map { it.shape }, mixed.episodePosterMode == EpisodePosterMode.EPISODE_THUMBNAIL), more = more)
    }

    /** Plebz: "Was Freunde schauen": catalog titles, each card naming who watched it last and when. */
    private fun friendsHub(titles: List<PlebzFriendTitle>): HubUi? {
        val at = now()
        val cards = titles.take(PlebzFriendsFeed.ROW_LIMIT).mapNotNull { title ->
            val card = title.item.toMediaItem().toCatalogCard(at, FRIENDS_POSTER_PX, FRIENDS_BACKDROP_PX) ?: return@mapNotNull null
            card.copy(caption = "${title.latest.friend.name} · ${PlebzFriendsFeed.whenLabel(title.latest.at, at)}")
        }
        if (cards.isEmpty()) return null
        // More than it shows: View all opens the Friends page ([openHub]).
        return HubUi(id = PlebzHomeRows.FRIENDS_ID, title = T.plebzHome.friendsRow, items = cards, shape = CardShape.POSTER, more = friendsPage() && titles.size > cards.size)
    }

    init {
        // Home in view again (its tab, the player or a screen over it closing), or picked again while it shows: stale
        // hubs reload, else Continue Watching takes what was played.
        scope.launch { navigator.covered(Route.Home).filter { !it }.collect { discover.value.onShown() } }
        scope.launch { navigator.reselected.filter { it == TopLevelDestination.HOME }.collect { discover.value.onShown() } }
    }

    /** The item behind the card [cardId] (its global key). */
    fun item(cardId: String): MediaItem? {
        val current = discover.value.state.value
        return current.onDeck.firstOrNull { it.globalKey == cardId } ?: current.hubs.firstNotNullOfOrNull { hub -> hub.items.firstOrNull { it.globalKey == cardId } }
            ?: plebzItem(cardId)
    }

    /** Plebz: the item behind a card of the home screen's own rows. */
    private fun plebzItem(cardId: String): MediaItem? {
        val own = extras.value
        return own.recommendations.firstOrNull { it.globalKey == cardId }
            ?: own.season?.items?.firstOrNull { it.globalKey == cardId }
            ?: own.brands.firstNotNullOfOrNull { row -> row.items.firstOrNull { it.globalKey == cardId } }
            ?: own.friends.firstNotNullOfOrNull { title -> title.item.toMediaItem().takeIf { it.id == cardId } }
    }

    /** Opens the card [cardId] of the row [hubId]; Continue Watching's play directly. */
    fun open(hubId: String, cardId: String) {
        if (hubId == LIVE_NOW_ID) {
            // Plebz: a channel of the "Jetzt live" row tunes, zapping through the arranged channel list.
            val snapshot = liveNow.value
            // Plebz: a game opens where it is on, or its match window.
            snapshot.games.firstOrNull { liveNowGameCardId(it) == cardId }?.let {
                openLiveNowGame(it)
                return
            }
            val entry = snapshot.entries.firstOrNull { liveNowCardId(it.channel) == cardId } ?: return
            tuneLiveNow(entry.channel, snapshot.channels)
            return
        }
        val item = item(cardId) ?: return
        // Plebz: a friend's title is a catalog title: it opens as Explore opens one.
        item.catalogItem?.let {
            navigator.navigate(Route.CatalogDetail(it))
            return
        }
        actions.open(item, playDirectly = hubId == CONTINUE_WATCHING_ID)
    }

    /** Opens the row [hubId]'s View all. */
    fun openHub(hubId: String) {
        val hub = state.value.rows.firstOrNull { it.id == hubId } ?: return
        // Plebz: the friends' row goes on to Explore's Friends page.
        if (hubId == PlebzHomeRows.FRIENDS_ID) {
            if (friendsPage()) navigator.navigate(Route.PlebzFriends)
            return
        }
        navigator.navigate(Route.HubDetail(hubId, hub.title))
    }

    /** Opens the menu of the card [cardId] of the row [hubId] ([MediaActions.menu]). */
    fun menu(hubId: String, cardId: String) {
        val item = item(cardId)?.takeIf { it.catalogItem == null } ?: return
        actions.menu.open(item, MenuPlace(continueWatching = hubId == CONTINUE_WATCHING_ID), extras = plebzFeedbackEntries(hubId, item))
    }

    /** Plebz: a recommendation's "Mehr davon" and "Weniger davon", first in its menu (Plebz 2.x's). */
    private fun plebzFeedbackEntries(hubId: String, item: MediaItem): List<MenuExtra> {
        val feedback = recommendationFeedback ?: return emptyList()
        if (hubId != PlebzHomeRows.RECOMMENDATIONS_ID) return emptyList()
        val title = item.displayTitle
        return listOf(
            MenuExtra(MORE_OF_THIS, T.plebzHome.moreOfThis, MenuIcon.THUMB_UP, leading = true) {
                scope.launch {
                    feedback.more(item)
                    mutableMessage.value = T.plebzHome.moreOfThisDone(title)
                }
            },
            MenuExtra(LESS_OF_THIS, T.plebzHome.lessOfThis, MenuIcon.THUMB_DOWN, leading = true) {
                scope.launch {
                    feedback.less(item)
                    mutableMessage.value = T.plebzHome.lessOfThisDone(title)
                }
            },
        )
    }

    /** Opens the library [globalKey] in Libraries, as the sidebar's row of it does. */
    fun openLibrary(globalKey: String) {
        if (state.value.libraries.none { it.globalKey == globalKey }) return
        selectLibrary(globalKey)
    }

    /** Plebz: from the hint of a Home with Live TV alone ([PlebzLiveOnly]). */
    fun openLiveTv() {
        navigator.select(TopLevelDestination.LIVE_TV)
    }

    /** Loads again after an error, or with the servers Home shows without ([HomeUiState.failedServers]). */
    fun retry() {
        discover.value.load()
    }

    /** The toolbar's Refresh: everything again; a pass that reached no server says so ([message]). */
    fun refresh() {
        // Plebz: with Live TV alone its row is all there is to refresh.
        if (liveOnly.value != null) return reloadLiveNow()
        val ticket = ++refreshes
        mutableRefreshing.value = true
        scope.launch {
            try {
                val outcome = discover.value.refreshNow()
                if (outcome == DiscoverRefreshOutcome.FAILED) mutableMessage.value = T.errors.unableToLoad(T.discover.title)
                if (outcome == DiscoverRefreshOutcome.DEGRADED) Log.i(TAG) { "Refresh reached only some servers" }
            } finally {
                if (ticket == refreshes) mutableRefreshing.value = false
            }
        }
    }

    fun messageShown() {
        mutableMessage.value = null
    }

    private fun uiState(data: DiscoverState, options: CardOptions, showServerName: Boolean, message: String?, row: LibraryRow): HomeUiState {
        if (row.settled) shortcutsShown = true
        val continueWatching = continueWatchingRow(data.onDeck, data.hasMoreContinueWatching, options)
        val spansServers = data.hubs.mapNotNull { it.serverId }.toSet().size > 1
        val hubs = data.hubs.map { hub ->
            val ui = hub.toHubUi(hub.serverId?.let { ServerId.tryParse(it) }?.let(clients), options)
            if ((showServerName || spansServers) && hub.serverName != null) ui.copy(serverName = hub.serverName) else ui
        }.filter { it.items.isNotEmpty() }
        val nothing = data.onDeck.isEmpty() && data.hubs.isEmpty()
        val load = when {
            data.onDeckLoad == DiscoverLoad.ERROR -> LoadState.ERROR
            data.isLoading && nothing -> LoadState.LOADING
            !data.isLoading && !data.areHubsLoading && nothing -> LoadState.EMPTY
            else -> LoadState.CONTENT
        }
        val failedServers = data.failedServerIds.takeIf { load == LoadState.CONTENT && it.isNotEmpty() }
            ?.joinToString(", ") { id -> clients(id)?.serverName ?: id.value }
            ?.let { T.discover.serversFailed(it) }
        return HomeUiState(
            load = load,
            continueWatching = continueWatching,
            hubs = hubs,
            hubsLoading = data.areHubsLoading && hubs.isEmpty(),
            error = if (load == LoadState.ERROR) data.error ?: T.errors.unableToLoad(T.discover.title) else null,
            failedServers = failedServers,
            retrying = failedServers != null && (data.isLoading || data.areHubsLoading),
            message = message,
            libraries = row.libraries,
            // Plebz: Continue Watching's own picture.
            loadingShape = if (options.forContinueWatching().episodePosterMode == EpisodePosterMode.EPISODE_THUMBNAIL) CardShape.WIDE else CardShape.POSTER,
            shortcutsShown = shortcutsShown,
            loadingHubs = if (row.settled) homeLoadingShelves(row.libraries) else emptyList(),
        )
    }

    /**
     * Continue Watching is a mixed row whatever it holds now: with episode thumbnails every card is wide (movies and shows
     * in their wide art), so the row has its loading shelf's shape ([HomeUiState.loadingShape]) and keeps it as its kinds
     * change.
     */
    private fun continueWatchingRow(onDeck: List<MediaItem>, more: Boolean, options: CardOptions): HubUi? {
        if (onDeck.isEmpty()) return null
        // Plebz: Continue Watching's own picture.
        val mixed = options.forContinueWatching()
        val cards = onDeck.map { it.toCardUi(client(it), mixed) }
        return HubUi(
            id = CONTINUE_WATCHING_ID,
            title = T.discover.continueWatching,
            items = cards,
            shape = hubShape(cards.map { it.shape }, mixed.episodePosterMode == EpisodePosterMode.EPISODE_THUMBNAIL),
            more = more,
            continueWatching = true,
        )
    }

    private fun client(item: MediaItem): MediaBackend? = ServerId.tryParse(item.serverId)?.let(clients)

    companion object {
        /** Continue Watching's row id: its View all route and focus memory. */
        const val CONTINUE_WATCHING_ID = "continue_watching"

        /** Plebz: the "Jetzt live" row's id (Plebz 2.x's `live_now`). */
        const val LIVE_NOW_ID = "live_now"

        /** Plebz: a recommendation's menu entries "Mehr davon" and "Weniger davon". */
        const val MORE_OF_THIS = "plebz_more_of_this"
        const val LESS_OF_THIS = "plebz_less_of_this"

        /** Plebz: the poster and backdrop widths a friend's catalog title is drawn at. */
        private const val FRIENDS_POSTER_PX = 480
        private const val FRIENDS_BACKDROP_PX = 1280

        private const val TAG = "Home"

        /** Continue Watching as a hub ([HubDetailStore]'s preview): mixed kinds, more when the row had more. */
        fun continueWatchingHub(onDeck: List<MediaItem>, more: Boolean): MediaHub = MediaHub(
            id = CONTINUE_WATCHING_ID,
            title = T.discover.continueWatching,
            type = "mixed",
            items = onDeck,
            identifier = "_continue_watching_",
            size = onDeck.size + if (more) 1 else 0,
            more = more,
        )
    }
}

/** This state with [items] in its rows' places: Continue Watching's first, then each hub's in turn. */
private fun DiscoverState.withItems(items: List<MediaItem>): DiscoverState {
    var start = onDeck.size
    return copy(
        onDeck = items.subList(0, start),
        hubs = hubs.map { hub -> hub.copy(items = items.subList(start, start + hub.items.size)).also { start += hub.items.size } },
    )
}

/** Plebz: the "Jetzt live" row's card id of [channel] (Plebz 2.x's `live_now:channel:<scope>`). */
internal fun liveNowCardId(channel: LiveTvChannel): String = "live_now:channel:" + channel.scopeKey

/** Plebz: the "Jetzt live" row's card id of a game (Plebz 2.x's `live_now:game:<league>:<id>`). */
internal fun liveNowGameCardId(game: com.edde746.plezy.livetv.LiveNowGame): String = "live_now:game:${game.league.shortcut}:${game.match.id}"

/** Plebz: a game of the "Jetzt live" row as a card drawn as its tile ([MediaCardUi.sportGame]). */
internal fun liveNowGameCard(game: com.edde746.plezy.livetv.LiveNowGame, clock24: Boolean, now: Long): MediaCardUi {
    val match = game.match
    val live = match.isLive(now)
    val score = com.edde746.plezy.presentation.sport.SportText.scoreOrKickoff(match, now, clock24)
    // Plebz: a game being played says which half ("LIVE · 2. Halbzeit"), as the Sport page's stage does.
    val state = if (live) "${T.plebzSport.live} · ${com.edde746.plezy.presentation.sport.SportText.phase(match, now)}" else score
    val line = listOf(state, com.edde746.plezy.sport.sportLeagueName(game.league)).joinToString(" · ")
    return MediaCardUi(
        id = liveNowGameCardId(game),
        title = "${match.home.shortName} – ${match.away.shortName}",
        caption = line,
        shape = CardShape.WIDE,
        placeholder = PlaceholderKind.CHANNEL,
        artwork = null,
        metadata = line,
        sportGame = com.edde746.plezy.presentation.browse.SportCardGame(
            homeName = match.home.shortName,
            awayName = match.away.shortName,
            homeCrest = match.home.iconUrl,
            awayCrest = match.away.iconUrl,
            homeColour = com.edde746.plezy.sport.clubColourFor(match.home),
            awayColour = com.edde746.plezy.sport.clubColourFor(match.away),
            score = score,
            live = live,
            under = if (match.isFinished) com.edde746.plezy.presentation.sport.SportText.decidedLine(match) ?: T.plebzSport.ended else null,
            started = live || match.isFinished || now >= match.kickoff,
            goalAt = game.goal?.at,
            goalHome = game.goal?.home ?: true,
        ),
    )
}

/**
 * Plebz: the "Jetzt live" row as Plebz 2.x draws it, null without favourites: each favourite channel a wide card, its logo
 * whole ([MediaCardUi.artworkFits]), the programme on at [now] as its title (the channel's name without one), the
 * channel and the programme's times as its caption and the spotlight's line, the programme's picture behind the
 * spotlight and how far it has run as the bar at the card's foot.
 */
internal fun liveNowHub(
    snapshot: LiveNowSnapshot,
    artwork: (serverId: String?, path: String?, kind: ImageKind) -> Artwork?,
    clock24: Boolean,
    now: Long,
): HubUi? {
    if (snapshot.entries.isEmpty() && snapshot.games.isEmpty()) return null
    // Plebz: today's games first, as Plebz 2.x.
    val games = snapshot.games.map { liveNowGameCard(it, clock24, now) }
    val cards = games + snapshot.entries.map { entry ->
        val channel = entry.channel
        val program = entry.program
        val begins = program?.beginsAt
        val ends = program?.endsAt
        val times = if (begins != null && ends != null) "${clockTime(begins, clock24)} – ${clockTime(ends, clock24)}" else null
        val line = listOfNotNull(channel.displayName, times).joinToString(" · ")
        MediaCardUi(
            id = liveNowCardId(channel),
            title = program?.title ?: channel.displayName,
            caption = if (program != null) line else null,
            shape = CardShape.WIDE,
            placeholder = PlaceholderKind.CHANNEL,
            artwork = artwork(channel.serverId, channel.thumb, ImageKind.THUMB),
            artworkFits = true,
            backdrops = listOfNotNull(program?.let { artwork(channel.serverId, it.art ?: it.thumb, ImageKind.ART) }),
            summary = program?.summary,
            metadata = line,
            progress = if (begins != null && ends != null && ends > begins) ((now - begins).toDouble() / (ends - begins)).coerceIn(0.0, 1.0) else null,
        )
    }
    return HubUi(id = HomeStore.LIVE_NOW_ID, title = T.plebzLiveTv.liveNowRow, items = cards, shape = CardShape.WIDE, icon = HubIcon.TV)
}
