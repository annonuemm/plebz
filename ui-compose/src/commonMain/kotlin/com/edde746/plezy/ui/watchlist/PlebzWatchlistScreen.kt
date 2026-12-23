package com.edde746.plezy.ui.watchlist

import com.edde746.plezy.ui.libraries.PlebzTabPill
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.libraries.LibraryTab
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.presentation.watchlist.PlebzWatchlistBody
import com.edde746.plezy.presentation.watchlist.PlebzWatchlistStore
import com.edde746.plezy.presentation.watchlist.PlebzWatchlistUiState
import com.edde746.plezy.settings.WatchlistTypeFilter
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.PLEBZ_TV_MARGIN
import com.edde746.plezy.ui.adaptive.plebzTvArrangement
import com.edde746.plezy.ui.catalog.CatalogMenuHost
import com.edde746.plezy.ui.catalog.CatalogMenuState
import com.edde746.plezy.ui.catalog.rememberCatalogCardActions
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.MediaGrid
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.navigation.statusBarOverlap
import com.edde746.plezy.ui.components.SortChip
import com.edde746.plezy.ui.components.SystemBackHandler
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.components.gridTop
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.libraries.LibrariesFocus
import com.edde746.plezy.ui.libraries.PLEBZ_BAND_GAP
import com.edde746.plezy.ui.libraries.PLEBZ_CONTENT_TOP
import com.edde746.plezy.ui.libraries.PLEBZ_GRID_BLEED
import com.edde746.plezy.ui.libraries.PLEBZ_PANEL_GUTTER
import com.edde746.plezy.ui.libraries.PLEBZ_TRACK_HEIGHT
import com.edde746.plezy.ui.libraries.PLEBZ_TRACK_PAD
import com.edde746.plezy.ui.libraries.PagedItemsGrid
import com.edde746.plezy.ui.libraries.PlebzBandSort
import com.edde746.plezy.ui.libraries.PlebzDetailPanel
import com.edde746.plezy.ui.libraries.PlebzGridConfig
import com.edde746.plezy.ui.libraries.PlebzPanelSelection
import com.edde746.plezy.ui.libraries.PlebzLibraryTop
import com.edde746.plezy.ui.libraries.LocalPlebzLibraryTop
import com.edde746.plezy.ui.libraries.bandKeyHandler
import com.edde746.plezy.ui.libraries.itemKey
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import com.edde746.plezy.ui.navigation.PlebzPlaceShown
import com.edde746.plezy.ui.navigation.PlebzRailEntry
import com.edde746.plezy.ui.navigation.PlebzRailSubmenu
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory

/**
 * Plebz: the Merkliste place (Plebz 2.x's watchlist tab): one list at a time — a service's watchlist (Plex, Trakt,
 * Simkl, …) or the servers' favourites — its titles as a grid, narrowed to films or series and sorted on the device.
 * On TV the lists are the island's card, the type and the order a band over the grid, the focused title described
 * in the panel at the right, as a library's grid; elsewhere a header with the lists, the type and the order as chips.
 * A catalog title opens its catalog page and long-pressed its menu; a server's title opens its detail page.
 * Harness names: `watchlist.*`.
 */
@Composable
fun PlebzWatchlistScreen(app: AppSession, modifier: Modifier = Modifier) {
    val store = remember(app) { app.watchlist(Route.Watchlist) } ?: return
    val state by store.state.collectAsState()
    val actions = rememberCatalogCardActions(app)
    val menu = remember { CatalogMenuState() }
    var message by remember { mutableStateOf<String?>(null) }
    val tv = plebzTvArrangement

    PlebzPlaceShown(TopLevelDestination.WATCHLIST)
    PlebzRailSubmenu(
        TopLevelDestination.WATCHLIST,
        state.tabs.map { tab ->
            PlebzRailEntry(
                id = tab.id,
                label = tab.label,
                selected = tab.id == state.selected,
                icon = if (tab.sourceId == null) PlezyIcons.FavoriteBorder else PlezyIcons.BookmarkBorder,
                onSelect = { store.select(tab.id) },
            )
        },
        subtitle = T.plebzWatchlist.listCount(state.tabs.size.toString()),
    )
    val longPress: (MediaCardUi) -> Unit = { card -> store.item(card.id)?.catalogItem?.let { menu.open(it, card.id) } }
    CatalogMenuHost(menu, actions, onMessage = { message = it }, modifier.fillMaxSize().layoutProbe("watchlist", reportsFocus = false)) {
        if (tv) PlebzWatchlistTvPage(state, store, menu, longPress) else PlebzWatchlistHandheldPage(app, state, store, menu, longPress)
        message?.let { text ->
            TimedToast(text, "watchlist.message", onShown = { message = null }, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
        }
    }
}

/** The TV arrangement: the band (type, order) over a library's 5-column grid, the panel at the right. */
@Composable
internal fun PlebzWatchlistTvPage(
    state: PlebzWatchlistUiState,
    store: PlebzWatchlistStore,
    menu: CatalogMenuState,
    onLongClick: (MediaCardUi) -> Unit,
) {
    val appearance = LocalAppearance.current
    val places = LocalPlebzPlaces.current
    val memory = rememberFocusMemory()
    val focus = remember(memory, state.selected) { LibrariesFocus(memory) }
    val typeFocus = remember { FocusRequester() }
    val selection = remember(state.selected, state.type, state.sortMenu) { PlebzPanelSelection() }
    val detailCards = remember(state.selected) { mutableStateMapOf<String, MediaCardUi>() }
    var gridFocused by remember { mutableStateOf(false) }
    val body = state.body
    val toBand = { typeFocus.requestFocus() }
    val toGrid: () -> Unit = { focus.firstItem(TAB) }
    val toIsland = { places?.openNavigation?.invoke() }
    // Back on a card goes up to the band, the grid back to its start, then (Back again) to the island, as in a library.
    val top = remember { PlebzLibraryTop() }
    SystemBackHandler(enabled = gridFocused) {
        top.toStart++
        toBand()
    }
    val config = remember(selection, focus) {
        PlebzGridConfig(
            onFocused = { card -> selection.focused = card },
            onInitialCard = { card -> if (selection.initial?.id != card?.id) selection.initial = card },
            onExitLeft = { toIsland() },
            onExitUp = { toBand() },
        )
    }
    CompositionLocalProvider(LocalPlebzLibraryTop provides top) {
    Row(
        Modifier
            .fillMaxSize()
            // Coming back from the island: to the card focus left from, not the band's first type.
            .focusProperties {
                onEnter = {
                    val last = memory.lastFocused
                    if (last != null && last.startsWith(ITEM_PREFIX)) memory.focus(last)
                }
            }
            .focusGroup()
            .padding(start = PLEBZ_TV_MARGIN - PLEBZ_GRID_BLEED, top = PLEBZ_CONTENT_TOP),
    ) {
        Column(Modifier.weight(1f).fillMaxSize()) {
            PlebzWatchlistBand(
                state = state,
                store = store,
                typeFocus = typeFocus,
                memory = memory,
                onDown = { toGrid() },
                onLeft = { toIsland() },
                modifier = Modifier.padding(start = PLEBZ_GRID_BLEED, bottom = PLEBZ_BAND_GAP),
            )
            Box(Modifier.weight(1f).fillMaxWidth().onFocusChanged { gridFocused = it.hasFocus }) {
                when (body) {
                    PlebzWatchlistBody.Loading -> LoadingState()
                    is PlebzWatchlistBody.Failed -> ErrorState(body.text, onRetry = store::retry)
                    is PlebzWatchlistBody.Empty -> EmptyState(body.text, icon = PlezyIcons.BookmarkBorder)
                    is PlebzWatchlistBody.Items -> PagedItemsGrid(
                        tab = TAB,
                        focus = focus,
                        total = body.cards.size,
                        card = body.cards::getOrNull,
                        shape = CardShape.POSTER,
                        appearance = appearance,
                        onMissing = {},
                        onClick = { store.open(it.id) },
                        onLongClick = onLongClick,
                        plebz = config,
                    )
                }
            }
        }
        Spacer(Modifier.width(PLEBZ_PANEL_GUTTER))
        // Plebz: a catalog row carries no summary or credits; the panel takes them from the title's detail once focus
        // rests a moment (the user's report 2026-12-18: unlike the libraries' panel).
        val shown = selection.shown
        LaunchedEffect(shown?.id) {
            val id = shown?.id ?: return@LaunchedEffect
            if (id in detailCards) return@LaunchedEffect
            delay(PANEL_DETAIL_DELAY_MS)
            store.panelCard(id)?.let { detailCards[id] = it }
        }
        PlebzDetailPanel(card = shown?.let { detailCards[it.id] ?: it })
    }
    }
    // Focus starts on the type the list shows; once in the grid, it comes back where it was.
    RestoreFocus(memory, ready = body !is PlebzWatchlistBody.Loading, fallback = typeKey(state.type))
}

/**
 * The band over the TV grid: the three types written out ("Alle", "Filme", "Serien"), the one on show in the place
 * fill as a library's tabs, then the order as the band's round glyph. Left from the first goes to the island, Down
 * into the grid.
 */
@Composable
private fun PlebzWatchlistBand(
    state: PlebzWatchlistUiState,
    store: PlebzWatchlistStore,
    typeFocus: FocusRequester,
    memory: FocusMemory,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier
            .fillMaxWidth()
            .height(PLEBZ_TRACK_HEIGHT)
            .padding(vertical = PLEBZ_TRACK_PAD)
            .focusGroup()
            .testTag("watchlist.band")
            .layoutProbe("watchlist.band", reportsFocus = false),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((index, type) in WatchlistTypeFilter.entries.withIndex()) {
            val current = type == state.type
            PlebzTabPill(
                type.label,
                current = current,
                onClick = { store.setType(type) },
                modifier = Modifier
                    .then(if (current) Modifier.focusRequester(typeFocus) else Modifier)
                    .rememberFocus(memory, typeKey(type))
                    .bandKeyHandler(rtl = rtl, isFirst = index == 0, onDown = onDown, onLeft = onLeft)
                    .testTag("watchlist.type.${type.name.lowercase()}")
                    .layoutProbe("watchlist.type.${type.name.lowercase()}"),
            )
        }
        Spacer(Modifier.width(8.dp))
        PlebzBandSort(
            menu = state.sortMenu,
            onPick = store::pickSort,
            modifier = Modifier.bandKeyHandler(rtl = rtl, isFirst = false, onDown = onDown, onLeft = onLeft),
        )
    }
}

/** Phones and tablets: the header (the order), the lists and the types as chips, then the grid. */
@Composable
private fun PlebzWatchlistHandheldPage(
    app: AppSession,
    state: PlebzWatchlistUiState,
    store: PlebzWatchlistStore,
    menu: CatalogMenuState,
    onLongClick: (MediaCardUi) -> Unit,
) {
    val memory = rememberFocusMemory()
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val grid = rememberLazyGridState()
    Column(Modifier.fillMaxSize()) {
        // Plebz: a phone's top-level screen lies under the status bar; the header starts below it.
        ScreenHeader(T.plebzWatchlist.title, Modifier.padding(top = statusBarOverlap), scrolled = { grid.canScrollBackward }) {
            SortChip(state.sortMenu, store::pickSort, "watchlist.sort", rows = "watchlist.sort")
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = dimens.screenPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.tabs.size >= 2) {
                for (tab in state.tabs) {
                    PlebzTabPill(tab.label, current = tab.id == state.selected, onClick = { store.select(tab.id) }, modifier = Modifier.layoutProbe("watchlist.list.${tab.id}"))
                }
                Spacer(Modifier.width(8.dp))
            }
            for (type in WatchlistTypeFilter.entries) {
                PlebzTabPill(type.label, current = type == state.type, onClick = { store.setType(type) }, modifier = Modifier.layoutProbe("watchlist.type.${type.name.lowercase()}"))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val body = state.body) {
                PlebzWatchlistBody.Loading -> LoadingState()
                is PlebzWatchlistBody.Failed -> ErrorState(body.text, onRetry = store::retry)
                is PlebzWatchlistBody.Empty -> EmptyState(body.text, icon = PlezyIcons.BookmarkBorder)
                is PlebzWatchlistBody.Items -> {
                    MediaGrid(
                        body.cards.size,
                        body.cards::getOrNull,
                        CardShape.POSTER,
                        PaddingValues(start = dimens.screenPadding, end = dimens.screenPadding, top = dimens.gridTop, bottom = dimens.sectionSpacing),
                        state = grid,
                        onClick = { card -> store.open(card.id) },
                        cardModifier = { _, card -> Modifier.rememberFocus(memory, card.id).then(menu.cardModifier(card.id)) },
                        onLongClick = onLongClick,
                    )
                    RestoreFocus(memory, ready = true, fallback = body.cards.firstOrNull()?.id?.takeIf { appearance.tv || !touch })
                }
            }
        }
    }
}

private val WatchlistTypeFilter.label: String
    get() = when (this) {
        WatchlistTypeFilter.ALL -> T.plebzWatchlist.typeAll
        WatchlistTypeFilter.MOVIES -> T.plebzWatchlist.typeMovies
        WatchlistTypeFilter.SHOWS -> T.plebzWatchlist.typeShows
    }

private fun typeKey(type: WatchlistTypeFilter) = "type/${type.name}"

/** How the grid's cards' keys begin in the focus memory ([itemKey]). */
private val ITEM_PREFIX = itemKey("")

/** The grid's place in [LibrariesFocus], which keys its first card by a library tab. */
private val TAB = LibraryTab.BROWSE

/** Plebz: how long focus rests on a title before the panel asks for its detail. */
private const val PANEL_DETAIL_DELAY_MS = 250L
