package com.edde746.plezy.presentation.watchlist

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.catalog.matching.PlebzLocalWatchlist
import com.edde746.plezy.catalog.CatalogRowId
import com.edde746.plezy.catalog.CatalogSource
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaSort
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.SortMenu
import com.edde746.plezy.presentation.explore.CatalogSourcesState
import com.edde746.plezy.presentation.home.HubDetailStore
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.settings.WatchlistTypeFilter
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Plebz: one list the Merkliste place offers: a catalog source's watchlist ([sourceId] its id), or the media servers'
 * own favourites ([FAVOURITES_ID]). [id] is what [com.edde746.plezy.settings.AppSettings.watchlistSource] stores.
 */
data class PlebzWatchlistTab(val id: String, val label: String, val sourceId: String?)

/** Plebz: the media servers' favourites as a list of the Merkliste place: their [label] and how to read them. */
class PlebzWatchlistFavourites(val label: String, val load: suspend () -> List<MediaItem>)

/** Plebz: what the Merkliste place shows under its band. */
sealed interface PlebzWatchlistBody {
    data object Loading : PlebzWatchlistBody

    /** [text]: the list couldn't be read; [PlebzWatchlistStore.retry] tries again. */
    data class Failed(val text: String) : PlebzWatchlistBody

    /** [text]: the list is empty, or nothing of it is of the type picked. */
    data class Empty(val text: String) : PlebzWatchlistBody

    /** [items]: the list's titles of the type picked, in the order picked; [cards] theirs, in the same order. */
    data class Items(val items: List<MediaItem>, val cards: List<MediaCardUi>) : PlebzWatchlistBody
}

/**
 * Plebz: the Merkliste place (Plebz 2.x's watchlist tab).
 *
 * @param tabs the lists on offer, in order: every connected watchlist, then the servers' favourites while a server has them.
 * @param selected the list on show (a [PlebzWatchlistTab.id]); null with no list at all.
 * @param type the films/series choice; [sortMenu] the order, the list's own while none is picked.
 */
data class PlebzWatchlistUiState(
    val tabs: List<PlebzWatchlistTab> = emptyList(),
    val selected: String? = null,
    val type: WatchlistTypeFilter = WatchlistTypeFilter.ALL,
    val sortMenu: SortMenu = SortMenu(HubDetailStore.defaultSorts()),
    val body: PlebzWatchlistBody = PlebzWatchlistBody.Loading,
) {
    val selectedTab: PlebzWatchlistTab? get() = tabs.firstOrNull { it.id == selected }
}

/**
 * Plebz: the Merkliste place's store. The list on show is its own choice ([storedTab], persisted), deliberately not
 * Explore's source: flipping Explore from Plex to Trakt must not swap the watchlist as well (2.x learnt this). The
 * whole list is read at once (at most [MAX_PAGES] pages of [PAGE_SIZE]), then narrowed and sorted on the device, so the
 * type and the order change without a request. A change to the list on show (added or removed anywhere in the app)
 * reads it again; so does [refresh] (the place shown again). Call on the main thread; [release] ends it.
 */
@OptIn(FlowPreview::class)
class PlebzWatchlistStore(
    sources: StateFlow<CatalogSourcesState>,
    /** Must emit at once (a `flowOf(null)` without favourites): the lists wait for it. */
    favourites: Flow<PlebzWatchlistFavourites?>,
    private val storedTab: StateFlow<String>,
    private val storeTab: (String) -> Unit,
    private val storedType: StateFlow<WatchlistTypeFilter>,
    private val storeType: (WatchlistTypeFilter) -> Unit,
    /** A title's card: a catalog title's as Explore draws it, a server's as its library does; null leaves it out. */
    private val cardOf: (MediaItem) -> MediaCardUi?,
    /** Opens a title: a catalog title's catalog page, a server's its detail page. */
    private val openItem: (MediaItem) -> Unit,
    parentScope: CoroutineScope,
    /**
     * Plebz: a catalog title's card from its detail (summary, cast, the detail's backdrop): a watchlist row carries
     * none of them; null where there is nothing to add or it failed.
     */
    private val detailCardOf: suspend (MediaItem) -> MediaCardUi? = { null },
    /** The titles the app keeps itself for a provider that doesn't know them, first on its list; and their servers. */
    private val local: PlebzLocalWatchlist? = null,
    private val clientFor: (ServerId) -> MediaBackend? = { null },
) {
    private val detailCards = HashMap<String, MediaCardUi?>()
    private val scope = parentScope.childScope()
    private val mutableState = MutableStateFlow(PlebzWatchlistUiState(type = storedType.value))
    private var sourcesNow: List<CatalogSource> = emptyList()
    private var favouritesNow: PlebzWatchlistFavourites? = null
    private var items: List<MediaItem>? = null
    private var failed: String? = null
    private var loadJob: Job? = null
    private var changesJob: Job? = null
    private var loadedTab: String? = null

    val state: StateFlow<PlebzWatchlistUiState> = mutableState.asStateFlow()

    init {
        scope.launch {
            combine(sources, favourites, storedTab) { s, f, stored -> Triple(s.watchlistCapableSources, f, stored) }
                .distinctUntilChanged()
                .collect { (watchlists, favs, stored) ->
                    sourcesNow = watchlists
                    favouritesNow = favs
                    val tabs = tabsOf(watchlists, favs)
                    val selected = tabs.firstOrNull { it.id == stored }?.id ?: tabs.firstOrNull()?.id
                    mutableState.value = mutableState.value.copy(tabs = tabs, selected = selected)
                    if (selected != loadedTab) load(selected)
                }
        }
        scope.launch { storedType.collect { type -> mutableState.value = mutableState.value.copy(type = type); publish() } }
    }

    /** Shows the list [id] (a [PlebzWatchlistTab.id]) and keeps it as the place's choice. */
    fun select(id: String) {
        if (mutableState.value.tabs.none { it.id == id } || id == mutableState.value.selected) return
        storeTab(id)
        mutableState.value = mutableState.value.copy(selected = id)
        load(id)
    }

    /** Narrows the list to [type]; kept as the place's choice. */
    fun setType(type: WatchlistTypeFilter) {
        if (type == mutableState.value.type) return
        mutableState.value = mutableState.value.copy(type = type)
        storeType(type)
        publish()
    }

    /** Applies the Sort menu's row at [index] ([PlebzWatchlistUiState.sortMenu], [SortMenu.pick]). */
    fun pickSort(index: Int) {
        val pick = mutableState.value.sortMenu.pick(index) ?: return
        setSort(pick.sort, pick.descending)
    }

    /** Orders by [sort] ([descending]), or by the list's own order with null. */
    fun setSort(sort: MediaSort?, descending: Boolean) {
        val menu = mutableState.value.sortMenu
        mutableState.value = mutableState.value.copy(sortMenu = menu.copy(sort = sort, descending = sort != null && descending))
        publish()
    }

    /** Reads the list on show again, keeping what it shows meanwhile (the place shown again). */
    fun refresh() = load(mutableState.value.selected, keep = true)

    /** Reads the list on show again after [PlebzWatchlistBody.Failed]. */
    fun retry() = load(mutableState.value.selected)

    /** The title behind the card [id], on the list on show. */
    fun item(id: String): MediaItem? {
        val body = mutableState.value.body as? PlebzWatchlistBody.Items ?: return null
        val index = body.cards.indexOfFirst { it.id == id }
        return body.items.getOrNull(index)
    }

    /**
     * Plebz: the card [id] as the right-hand panel shows it: with the summary, credits and backdrop from the title's
     * detail, asked for once per title and session; null where there is nothing better than the list's card.
     */
    suspend fun panelCard(id: String): MediaCardUi? {
        if (id in detailCards) return detailCards[id]
        val item = item(id)?.takeIf { it.catalogItem != null } ?: return null
        val base = (mutableState.value.body as? PlebzWatchlistBody.Items)?.cards?.firstOrNull { it.id == id } ?: return null
        val detail = detailCardOf(item) ?: return null
        val merged = base.copy(
            summary = base.summary ?: detail.summary,
            logo = base.logo ?: detail.logo,
            backdrops = detail.backdrops.ifEmpty { base.backdrops },
            plebzPanel = detail.plebzPanel ?: base.plebzPanel,
        )
        detailCards[id] = merged
        return merged
    }

    /** Opens the title behind the card [id]. */
    fun open(id: String) {
        item(id)?.let(openItem)
    }

    fun release() {
        scope.cancel()
    }

    private fun load(tabId: String?, keep: Boolean = false) {
        loadJob?.cancel()
        changesJob?.cancel()
        loadedTab = tabId
        if (!keep || tabId == null) {
            items = null
            failed = null
            publish()
        }
        if (tabId == null) return
        val source = sourcesNow.firstOrNull { it.id.id == tabId }
        val favourites = favouritesNow.takeIf { tabId == FAVOURITES_ID }
        if (source == null && favourites == null) return
        loadJob = scope.launch {
            try {
                items = source?.let { readWatchlist(it) } ?: favourites!!.load()
                failed = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "Merkliste $tabId failed to load" }
                if (!keep || items == null) {
                    items = null
                    failed = T.errors.unableToLoad(T.plebzWatchlist.title)
                }
            }
            publish()
        }
        // Added or removed anywhere in the app: read again once the changes settle.
        if (source != null) {
            changesJob = scope.launch {
                merge(source.watchlistChanges, keptChanges(source)).debounce(CHANGE_SETTLE_MS).collect { if (loadedTab == tabId) load(tabId, keep = true) }
            }
        }
    }

    private suspend fun readWatchlist(source: CatalogSource): List<MediaItem> {
        val all = mutableListOf<MediaItem>()
        var page = 1
        while (true) {
            val result = source.fetchRow(CatalogRowId.WATCHLIST, page = page, limit = PAGE_SIZE)
            result.items.mapTo(all) { it.toMediaItem() }
            if (!result.hasMore || page >= MAX_PAGES) break
            page++
        }
        return keptTitles(source, all) + all.distinctBy { it.id }
    }

    /**
     * The titles the app keeps itself for [source], as their servers have them now; one whose server doesn't answer is
     * left out, as its page couldn't open either. Whether [source] knows one by now is asked beside, not waited for.
     */
    private suspend fun keptTitles(source: CatalogSource, listed: List<MediaItem>): List<MediaItem> {
        val local = local ?: return emptyList()
        scope.launch { local.promoteDue(source, clientFor) }
        return coroutineScope {
            local.shownBeside(source.id, listed).map { entry ->
                async {
                    try {
                        ServerId.tryParse(entry.serverId)?.let(clientFor)?.fetchItem(entry.itemId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(TAG, e) { "Merkliste: a kept title is unavailable" }
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** Emits when the titles kept for [source] change. */
    private fun keptChanges(source: CatalogSource): Flow<Unit> =
        local?.entries?.map { entries -> entries.filter { it.source == source.id }.map { it.key } }?.distinctUntilChanged()?.drop(1)?.map { } ?: emptyFlow()

    private fun publish() {
        val current = mutableState.value
        val body = when {
            current.selected == null -> PlebzWatchlistBody.Empty(T.plebzWatchlist.noLists)
            failed != null -> PlebzWatchlistBody.Failed(failed!!)
            items == null -> PlebzWatchlistBody.Loading
            else -> {
                val all = items!!
                val shown = filterByType(all, current.type)
                when {
                    all.isEmpty() -> PlebzWatchlistBody.Empty(T.plebzWatchlist.empty)
                    shown.isEmpty() -> PlebzWatchlistBody.Empty(T.plebzWatchlist.emptyForType)
                    else -> {
                        val pairs = HubDetailStore.sorted(shown, current.sortMenu.sort, current.sortMenu.descending)
                            .mapNotNull { item -> cardOf(item)?.let { item to it } }
                        PlebzWatchlistBody.Items(pairs.map { it.first }, pairs.map { it.second })
                    }
                }
            }
        }
        mutableState.value = current.copy(body = body)
    }

    companion object {
        /** The servers' favourites' [PlebzWatchlistTab.id]; never a catalog source's id. */
        const val FAVOURITES_ID = "server_favorites"

        internal const val PAGE_SIZE = 100
        internal const val MAX_PAGES = 5
        internal const val CHANGE_SETTLE_MS = 1_500L
        private const val TAG = "PlebzWatchlist"

        /** The lists on offer: every [watchlists] source in its order, then the servers' [favourites] while there are any. */
        fun tabsOf(watchlists: List<CatalogSource>, favourites: PlebzWatchlistFavourites?): List<PlebzWatchlistTab> =
            watchlists.map { PlebzWatchlistTab(it.id.id, it.displayName, it.id.id) } +
                listOfNotNull(favourites?.let { PlebzWatchlistTab(FAVOURITES_ID, it.label, null) })

        /** [items] of [type]: films only, series only, or all of them. */
        fun filterByType(items: List<MediaItem>, type: WatchlistTypeFilter): List<MediaItem> = when (type) {
            WatchlistTypeFilter.ALL -> items
            WatchlistTypeFilter.MOVIES -> items.filter { it.kind == MediaKind.MOVIE }
            WatchlistTypeFilter.SHOWS -> items.filter { it.kind == MediaKind.SHOW }
        }
    }
}
