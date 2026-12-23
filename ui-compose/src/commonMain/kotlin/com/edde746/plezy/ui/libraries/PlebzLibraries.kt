package com.edde746.plezy.ui.libraries

import com.edde746.plezy.ui.components.PlebzButtonLook
import com.edde746.plezy.ui.focus.LocalPlebzScrollSpec
import com.edde746.plezy.ui.focus.plebzScrollToItem
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import com.edde746.plezy.ui.theme.LocalAppearance
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.edde746.plezy.ui.components.SystemBackHandler
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.presentation.libraries.LibraryListEntry
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.presentation.browse.LoadState
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.SortMenu
import com.edde746.plezy.presentation.libraries.BrowseGrouping
import com.edde746.plezy.presentation.libraries.BrowseUiState
import com.edde746.plezy.presentation.libraries.LibrariesLoad
import com.edde746.plezy.presentation.libraries.LibrariesScreenStore
import com.edde746.plezy.presentation.libraries.LibrariesUiState
import com.edde746.plezy.presentation.libraries.LibraryBrowseStore
import com.edde746.plezy.presentation.libraries.LibraryTab
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.presentation.theme.Appearance
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.PLEBZ_TV_MARGIN
import com.edde746.plezy.ui.components.ChoiceMenu
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.HubRow
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.LocalCardText
import com.edde746.plezy.ui.components.MenuChoice
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.rememberCardText
import com.edde746.plezy.ui.home.PinnedRows
import com.edde746.plezy.ui.home.PlebzSpotlightBackdrop
import com.edde746.plezy.ui.home.PlebzSpotlightInfo
import com.edde746.plezy.ui.home.SpotlightRows
import com.edde746.plezy.ui.home.rememberSpotlightCard
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.menu.vector
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import com.edde746.plezy.ui.navigation.PlebzPlaceShown
import com.edde746.plezy.ui.navigation.PlebzRailEntry
import com.edde746.plezy.ui.navigation.PlebzRailSubmenu
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import kotlinx.coroutines.launch

/*
 * Plebz: Libraries in the TV arrangement of Plebz 2.x.
 * - The place capsule ("‹ Mediatheken") sits at top left via [PlebzPlaceShown].
 * - The libraries are the Mediatheken card of the navigation island ([PlebzRailSubmenu]); Left from the start edge of
 *   the band, the grid or Recommended's shelves opens the island.
 * - The views (Empfohlen, Durchsuchen, Sammlungen, Playlists) sit as the leading capsule ("Durchsuchen ⌄") on the
 *   filter band.
 * - Grid views (Browse, Collections, Playlists, Genres) pair a 5-column bare poster grid and the filter band (with the
 *   library's name right-aligned over the last poster) beside the non-focusable right-hand glass detail panel
 *   ([PlebzDetailPanel]).
 * - Recommended takes the full-bleed Home spotlight ([PlebzSpotlightBackdrop], [PlebzSpotlightInfo], pinned shelves)
 *   with the view chooser anchored at the exact same spot as on the grid views.
 */

/** Hooks passed into [PagedItemsGrid] when laid out in Plebz's TV arrangement. */
internal class PlebzGridConfig(
    val onFocused: (MediaCardUi) -> Unit,
    val onInitialCard: (MediaCardUi?) -> Unit,
    val onExitLeft: () -> Unit,
    val onExitUp: () -> Unit,
)

@Composable
internal fun PlebzTvLibrariesScreen(
    state: LibrariesUiState,
    store: LibrariesScreenStore,
    focus: LibrariesFocus,
    appearance: Appearance,
    tabStates: SaveableStateHolder,
    onManage: () -> Unit,
    onSheet: (LibrarySheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Leave room for "< Mediatheken" at the top left.
    PlebzPlaceShown(TopLevelDestination.LIBRARIES)

    val places = LocalPlebzPlaces.current
    val viewChooserFocus = remember { FocusRequester() }
    val bandFocus = remember { FocusRequester() }
    var bandReturnKey by remember(state.selected?.globalKey, state.tab) { mutableStateOf<String?>(null) }

    val focusContent = {
        val target = bandReturnKey?.takeIf { focus.memory.focus(it) }
        if (target == null && !focus.firstItem(state.tab)) {
            if (state.tabs.size >= 2) viewChooserFocus.requestFocus() else bandFocus.requestFocus()
        }
    }
    // Plebz: Left from the page's start goes straight into the navigation island (Monochrom, design audit 2026-12-17);
    // the libraries are its Mediatheken card.
    val openLibraries: (returnTo: () -> Unit) -> Unit = { _ -> places?.openNavigation?.invoke() }
    val selectedKey = state.selected?.globalKey
    val railEntries = remember(state.entries, selectedKey) { plebzLibraryCard(state.entries, selectedKey, store::selectLibrary) }
    PlebzRailSubmenu(TopLevelDestination.LIBRARIES, railEntries, subtitle = plebzLibraryCardSubtitle(state.entries))

    // Plebz: Back on the page's cards goes up to the tab row first, then (Back again) to the island (the user's call
    // 2026-12-17).
    val top = remember { PlebzLibraryTop() }
    var pageFocused by remember { mutableStateOf(false) }
    SystemBackHandler(enabled = pageFocused && !top.focused && state.load == LibrariesLoad.CONTENT) {
        top.toStart++
        if (state.tabs.size >= 2) viewChooserFocus.requestFocus() else bandFocus.requestFocus()
    }
    CompositionLocalProvider(LocalPlebzLibraryTop provides top) {
    Box(modifier.fillMaxSize().onFocusChanged { pageFocused = it.hasFocus }.layoutProbe("libraries", reportsFocus = false)) {
        when (state.load) {
            LibrariesLoad.LOADING -> LoadingState()
            LibrariesLoad.ERROR -> ErrorState(state.error ?: T.errors.unableToLoad(T.libraries.title), onRetry = store::refresh)
            LibrariesLoad.NO_LIBRARIES -> EmptyState(T.libraries.noLibrariesFound, icon = PlezyIcons.VideoLibrary)
            LibrariesLoad.ALL_HIDDEN -> EmptyState(T.libraries.allLibrariesHidden, icon = PlezyIcons.VisibilityOff) {
                PlezyButton(T.libraries.manageLibraries, onClick = onManage, icon = PlezyIcons.Edit)
            }
            LibrariesLoad.CONTENT -> {
                val selected = state.selected ?: return@Box
                val isRecommended = state.tab == LibraryTab.RECOMMENDED
                if (isRecommended) {
                    PlebzRecommendedPage(
                        state = state,
                        store = store,
                        focus = focus,
                        appearance = appearance,
                        viewChooserFocus = viewChooserFocus,
                        onOpenLibraryColumn = { openLibraries { focusContent() } },
                        onOpenLibraryColumnFromChooser = { openLibraries { viewChooserFocus.requestFocus() } },
                    )
                } else {
                    PlebzGridPanelPage(
                        state = state,
                        selectedKey = selected.globalKey,
                        libraryTitle = selected.title,
                        store = store,
                        focus = focus,
                        appearance = appearance,
                        tabStates = tabStates,
                        viewChooserFocus = viewChooserFocus,
                        bandFocus = bandFocus,
                        onRememberGridKey = { bandReturnKey = it },
                        onFocusGridFromBand = { focusContent() },
                        onOpenLibraryColumnFromGrid = { key ->
                            openLibraries {
                                if (key == null || !focus.memory.focus(key)) focusContent()
                            }
                        },
                        onOpenLibraryColumnFromBand = {
                            openLibraries {
                                if (state.tabs.size >= 2) viewChooserFocus.requestFocus() else bandFocus.requestFocus()
                            }
                        },
                        onSheet = onSheet,
                    )
                }
            }
        }
    }
    }

    // Place initial focus on the first item of the active tab once loaded; if empty or still loading, keep focus on the view chooser.
    val firstKey = focus.first[state.tab]
    val fallback = firstKey ?: chipKey(state.tab).takeIf { state.load == LibrariesLoad.CONTENT && state.tabs.size >= 2 }
    RestoreFocus(
        focus.memory,
        ready = state.load == LibrariesLoad.CONTENT && fallback != null,
        fallback = fallback,
    )
}

/**
 * Plebz: the Mediatheken card's rows: the libraries (shown ones, in their order), under their server's name where they
 * span several servers, else under their kind (Filme, Serien, Musik, …), [selectedKey] the one on show.
 */
internal fun plebzLibraryCard(entries: List<LibraryListEntry>, selectedKey: String?, onSelect: (String) -> Unit): List<PlebzRailEntry> {
    val rows = entries.filterIsInstance<LibraryListEntry.Row>()
    val servers = rows.mapNotNull { it.library.serverId }.distinct().size > 1
    return rows.map { row ->
        val library = row.library
        PlebzRailEntry(
            id = library.globalKey,
            label = library.title,
            selected = library.globalKey == selectedKey,
            group = if (servers) library.serverName ?: T.plebzNav.other else plebzLibraryKindHeading(library.kind),
            icon = libraryIcon(library.kind),
            onSelect = { onSelect(library.globalKey) },
        )
    }.let { list -> if (servers) list else list.sortedBy { PLEBZ_KIND_ORDER.indexOf(it.group) } }
}

private val PLEBZ_KIND_ORDER get() = listOf(T.libraries.groupings.movies, T.libraries.groupings.shows, T.downloads.music, T.plebzNav.photos, T.plebzNav.other)

private fun plebzLibraryKindHeading(kind: MediaKind): String = when (kind) {
    MediaKind.MOVIE -> T.libraries.groupings.movies
    MediaKind.SHOW -> T.libraries.groupings.shows
    MediaKind.ARTIST -> T.downloads.music
    MediaKind.PHOTO -> T.plebzNav.photos
    else -> T.plebzNav.other
}

/** Plebz: the line under the Mediatheken card's title: the server (where there is one) and how many libraries. */
internal fun plebzLibraryCardSubtitle(entries: List<LibraryListEntry>): String? {
    val rows = entries.filterIsInstance<LibraryListEntry.Row>()
    if (rows.isEmpty()) return null
    val servers = rows.mapNotNull { it.library.serverName }.distinct()
    val count = T.plebzNav.libraryCount(rows.size)
    return if (servers.size == 1) "${servers.single()} · $count" else count
}

/** Holds the active card for [PlebzDetailPanel]; recreated when library, tab, sort or filters change. */
internal class PlebzPanelSelection {
    var focused by mutableStateOf<MediaCardUi?>(null)
    var initial by mutableStateOf<MediaCardUi?>(null)
    val shown: MediaCardUi? get() = focused ?: initial
}

/**
 * Grid views (Browse, Collections, Playlists, Genres) in Plebz's TV arrangement:
 * left column holds the filter band over the 5-column bare poster grid, right column holds [PlebzDetailPanel]
 * bleeding flush to the window's trailing edge (omitted on Genres, which lists categories rather than media items).
 */
@Composable
private fun PlebzGridPanelPage(
    state: LibrariesUiState,
    selectedKey: String,
    libraryTitle: String,
    store: LibrariesScreenStore,
    focus: LibrariesFocus,
    appearance: Appearance,
    tabStates: SaveableStateHolder,
    viewChooserFocus: FocusRequester,
    bandFocus: FocusRequester,
    onRememberGridKey: (String?) -> Unit,
    onFocusGridFromBand: () -> Unit,
    onOpenLibraryColumnFromGrid: (String?) -> Unit,
    onOpenLibraryColumnFromBand: () -> Unit,
    onSheet: (LibrarySheet) -> Unit,
) {
    val browse = remember(store, selectedKey, state.tab) {
        if (state.tab == LibraryTab.BROWSE) store.browse() else null
    }
    val browseState = browse?.state?.collectAsState()?.value
    val hasAlphaBar = browseState?.alphaLetters?.isNotEmpty() == true
    val showPanel = state.tab != LibraryTab.GENRES

    val sortKey = browseState?.let { it.sortMenu.shown to it.sortMenu.shownDescending }
    val filtersKey = browseState?.selectedFilters
    val selection = remember(selectedKey, state.tab, sortKey, filtersKey) { PlebzPanelSelection() }
    val panelTarget by rememberSpotlightCard { selection.shown }

    val dimens = LocalPlezyDimens.current
    val gridConfig = remember(selection, onOpenLibraryColumnFromGrid, onRememberGridKey) {
        PlebzGridConfig(
            onFocused = { card ->
                selection.focused = card
                onRememberGridKey(itemKey(card.id))
            },
            onInitialCard = { card ->
                if (selection.initial?.id != card?.id) selection.initial = card
            },
            onExitLeft = {
                onOpenLibraryColumnFromGrid(focus.memory.lastFocused)
            },
            onExitUp = {
                if (state.tabs.size >= 2) viewChooserFocus.requestFocus() else bandFocus.requestFocus()
            },
        )
    }

    Row(
        Modifier
            .fillMaxSize()
            .padding(
                start = PLEBZ_TV_MARGIN - PLEBZ_GRID_BLEED,
                top = PLEBZ_CONTENT_TOP,
                end = if (showPanel) 0.dp else PLEBZ_TV_MARGIN - PLEBZ_GRID_BLEED,
            ),
    ) {
        Column(Modifier.weight(1f).fillMaxSize()) {
            PlebzFilterBand(
                tabs = state.tabs,
                tab = state.tab,
                onTab = store::selectTab,
                browse = browse,
                location = libraryTitle,
                trailingClearance = if (hasAlphaBar) dimens.alphaBarLane else PLEBZ_GRID_BLEED,
                viewChooserFocus = viewChooserFocus,
                bandFocus = bandFocus,
                focus = focus,
                onExitDown = onFocusGridFromBand,
                onExitLeft = onOpenLibraryColumnFromBand,
                onSheet = onSheet,
                modifier = Modifier.padding(start = PLEBZ_GRID_BLEED, bottom = PLEBZ_BAND_GAP),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(selectedKey, state.tab) {
                    tabStates.SaveableStateProvider("$selectedKey/${state.tab.name}") {
                        when (state.tab) {
                            LibraryTab.BROWSE -> browse?.let { BrowseTab(it, store, focus, appearance, plebz = gridConfig) }
                            LibraryTab.COLLECTIONS -> store.collections()?.let { PagedTab(it, state.tab, store, focus, appearance, T.libraries.noCollections, plebz = gridConfig) }
                            LibraryTab.PLAYLISTS -> store.playlists()?.let { PagedTab(it, state.tab, store, focus, appearance, T.playlists.noPlaylists, plebz = gridConfig) }
                            LibraryTab.GENRES -> PlebzGenresTab(
                                store = store,
                                focus = focus,
                                onRememberKey = onRememberGridKey,
                                onExitLeft = { onOpenLibraryColumnFromGrid(focus.memory.lastFocused) },
                                onExitUp = { if (state.tabs.size >= 2) viewChooserFocus.requestFocus() else bandFocus.requestFocus() },
                            )
                            LibraryTab.RECOMMENDED -> Unit
                        }
                    }
                }
            }
        }
        if (showPanel) {
            Spacer(Modifier.width(PLEBZ_PANEL_GUTTER))
            PlebzDetailPanel(card = panelTarget)
        }
    }
}

/**
 * The bare filter band over a TV grid (Plebz 2.x's `OckerGridFilterBand`):
 * - View chooser ("Durchsuchen ⌄") when there are 2+ tabs
 * - On Browse: Filters glyph, Sort text + arrow, Grouping glyph (when 2+ groupings)
 * - Right-aligned library title ("Filme") flush with the trailing edge of the 5th poster column
 * Every control is bare at rest and takes Glas's bright focus capsule when focused.
 */
@Composable
internal fun PlebzFilterBand(
    tabs: List<LibraryTab>,
    tab: LibraryTab,
    onTab: (LibraryTab) -> Unit,
    browse: LibraryBrowseStore?,
    location: String?,
    trailingClearance: Dp,
    viewChooserFocus: FocusRequester,
    bandFocus: FocusRequester,
    focus: LibrariesFocus,
    onExitDown: () -> Unit,
    onExitLeft: () -> Unit,
    onSheet: (LibrarySheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val browseState = browse?.state?.collectAsState()?.value
    val showView = tabs.size >= 2

    Row(
        modifier
            .fillMaxWidth()
            .height(PLEBZ_TRACK_HEIGHT)
            .plebzLibraryTop(band = true)
            .focusGroup()
            .testTag("plebz.filterBand")
            .layoutProbe("libraries.bar", reportsFocus = false),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showView) {
                PlebzLibraryTabs(
                    tabs = tabs,
                    tab = tab,
                    onTab = onTab,
                    selectedModifier = Modifier.focusRequester(viewChooserFocus).rememberFocus(focus.memory, chipKey(tab)),
                    onDown = onExitDown,
                    onLeft = onExitLeft,
                )
                Spacer(Modifier.width(8.dp))
            }
            if (browse != null && browseState != null && browseState.optionsLoaded) {
                var firstBrowseControl = !showView
                if (browseState.showsFilters) {
                    val isFirst = firstBrowseControl
                    firstBrowseControl = false
                    PlebzBandGlyph(
                        icon = PlebzGlyphs.LineHorizontal3Decrease,
                        description = browseState.filtersLabel,
                        active = browseState.filtersActive,
                        probe = "libraries.chip.filters",
                        modifier = Modifier
                            .then(if (isFirst) Modifier.focusRequester(bandFocus) else Modifier)
                            .bandKeyHandler(rtl = rtl, isFirst = isFirst, onDown = onExitDown, onLeft = onExitLeft),
                        onClick = { onSheet(LibrarySheet.Filters) },
                    )
                }
                if (browseState.showsSort) {
                    val isFirst = firstBrowseControl
                    firstBrowseControl = false
                    PlebzBandSort(
                        menu = browseState.sortMenu,
                        onPick = browse::pickSort,
                        modifier = Modifier
                            .then(if (isFirst) Modifier.focusRequester(bandFocus) else Modifier)
                            .bandKeyHandler(rtl = rtl, isFirst = isFirst, onDown = onExitDown, onLeft = onExitLeft),
                    )
                }
                // Plebz: the grouping button only with its switch on (AppSettings.showGroupingButton).
                if (browseState.groupings.size > 1 && LocalAppearance.current.showGroupingButton) {
                    val isFirst = firstBrowseControl
                    PlebzBandGrouping(
                        state = browseState,
                        onPick = browse::setGrouping,
                        modifier = Modifier
                            .then(if (isFirst) Modifier.focusRequester(bandFocus) else Modifier)
                            .bandKeyHandler(rtl = rtl, isFirst = isFirst, onDown = onExitDown, onLeft = onExitLeft),
                    )
                }
            }
        }
        // Plebz: the library's name no longer at the band's end: the place above names it (the user's call 2026-12-17).
        if (PLEBZ_BAND_LOCATION && !location.isNullOrBlank()) {
            Spacer(Modifier.width(12.dp))
            Text(
                location,
                Modifier
                    .weight(1f)
                    .padding(end = trailingClearance)
                    .testTag("plebz.locationLabel"),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = PlezyColors.Text.copy(alpha = 0.60f),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Plebz: a library's views as a row of tabs (Monochrom, design audit 2026-12-17, variant 1): Browse first, then the
 * others in their order, in a round track [PLEBZ_TRACK_HEIGHT] high; each tab a [PLEBZ_BAND_HEIGHT] pill, muted at rest,
 * the one on show in the place fill and semibold, focus the pill opposite the ground. The view changes on OK, not on
 * focus (each view loads its own data). Left and Right walk the tabs: Left from the first [onLeft] (the island), Right
 * from the last on to the band's chips; Down [onDown] (the grid); Up stays. [selectedModifier] goes on the tab on show
 * (where Up from the grid and focus restoring land). Harness names `libraries.tab.<key>`, test tags `plebz.tab.<key>`.
 */
/** Plebz: a library tab's symbol (the tab row names only the one on show). */
private val LibraryTab.plebzTabIcon: ImageVector
    get() = when (this) {
        LibraryTab.BROWSE -> PlezyIcons.Apps
        LibraryTab.RECOMMENDED -> PlezyIcons.AutoAwesome
        LibraryTab.COLLECTIONS -> PlezyIcons.Layers
        LibraryTab.PLAYLISTS -> PlezyIcons.PlaylistPlay
        LibraryTab.GENRES -> PlezyIcons.TheaterComedy
    }

/** Plebz: whether focus is on the library page's top (its tab row or its filter band), for Back on its cards. */
@Stable
internal class PlebzLibraryTop {
    var band by mutableStateOf(false)
    var tabs by mutableStateOf(false)
    val focused: Boolean get() = band || tabs

    /** Bumped by Back up to the tab row: the page's grid or list goes back to its start ([plebzBackToStart]). */
    var toStart by mutableStateOf(0)
}

/** Plebz: [scroll] runs each time Back takes the page up to its tab row (not for the count it starts at). */
@Composable
internal fun plebzBackToStart(scroll: suspend () -> Unit) {
    val top = LocalPlebzLibraryTop.current ?: return
    val latest by androidx.compose.runtime.rememberUpdatedState(scroll)
    LaunchedEffect(top) {
        snapshotFlow { top.toStart }.drop(1).collect { latest() }
    }
}

internal val LocalPlebzLibraryTop = staticCompositionLocalOf<PlebzLibraryTop?> { null }

@Composable
private fun Modifier.plebzLibraryTop(band: Boolean): Modifier {
    val top = LocalPlebzLibraryTop.current ?: return this
    return onFocusChanged { if (band) top.band = it.hasFocus else top.tabs = it.hasFocus }
}

@Composable
internal fun PlebzLibraryTabs(
    tabs: List<LibraryTab>,
    tab: LibraryTab,
    onTab: (LibraryTab) -> Unit,
    selectedModifier: Modifier,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Plebz: on the page's own ground (no track any more), so in the page's colours.
    val colors = LocalPlezyColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ordered = remember(tabs) { tabs.sortedBy { if (it == LibraryTab.BROWSE) -1 else tabs.indexOf(it) } }
    Row(
        modifier
            .height(PLEBZ_TRACK_HEIGHT)
            // Plebz: no track under the tabs (the user's call 2026-12-17: on Recommended's picture it was too busy):
            // only the tab on show in the place fill and the focus pill; the first pill's edge on the page's margin.
            .padding(vertical = PLEBZ_TRACK_PAD)
            .plebzLibraryTop(band = false)
            .focusGroup()
            .testTag("plebz.viewChooser")
            .layoutProbe("libraries.view", reportsFocus = false),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((index, each) in ordered.withIndex()) {
            val current = each == tab
            // Plebz: each tab its symbol, only the one on show named beside it (the user's call 2026-12-17).
            PlebzTabPill(
                each.label,
                current = current,
                onClick = { onTab(each) },
                modifier = Modifier
                    .then(if (current) selectedModifier else Modifier)
                    .semantics { contentDescription = each.label }
                    .bandKeyHandler(rtl = rtl, isFirst = index == 0, onDown = onDown, onLeft = onLeft)
                    .testTag("plebz.tab.${each.key}")
                    .layoutProbe("libraries.tab.${each.key}"),
                icon = each.plebzTabIcon,
                labelShown = current,
            )
        }
    }
}

@Composable
internal fun PlebzBandGlyph(
    icon: ImageVector,
    description: String,
    active: Boolean,
    probe: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = LocalPlezyColors.current
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(PLEBZ_BAND_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = description }
            .layoutProbe(probe),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = PlezyColors.Text,
        contentAlignment = Alignment.Center,
        grows = false,
        look = PlebzButtonLook.BARE,
    ) {
        val ink = LocalContentColor.current.copy(alpha = if (focused) 1f else 0.84f)
        Box(contentAlignment = Alignment.Center) {
            // Plebz: "Farbige Symbole" (M1b) light the symbol focused or in use (a filter set); else the text's ink.
            val lit = com.edde746.plezy.ui.theme.plebzSymbolTint(lit = focused || active, onFocusFill = focused)
            Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = lit ?: if (active && !focused) PlezyColors.Primary else ink)
            if (active) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(5.dp)
                        .background(com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current, CircleShape),
                )
            }
        }
    }
}

@Composable
internal fun PlebzBandSort(
    menu: SortMenu,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val choices = remember(menu) {
        menu.rows.map { MenuChoice(it.label, it.selected, icon = it.icon?.vector, heading = it.heading, probe = "libraries.sort.${it.name}") }
    }
    Box {
        // Plebz: a round glyph like the filters' (the user's call 2026-12-17): a long sort name ("Hinzufügedatum letzter
        // …") pushed the band's last control off the screen. The order on show is spoken and checked in its menu.
        PlebzBandGlyph(
            icon = PlebzGlyphs.ArrowUpArrowDown,
            description = menu.spoken,
            active = false,
            probe = "libraries.chip.sort",
            modifier = modifier,
            onClick = { open = true },
        )
        ChoiceMenu(
            expanded = open,
            onDismiss = { open = false },
            title = T.libraries.sort,
            choices = choices,
            onPick = onPick,
            probe = "libraries.chip.sort",
        )
    }
}

@Composable
private fun PlebzBandGrouping(
    state: BrowseUiState,
    onPick: (BrowseGrouping) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val colors = LocalPlezyColors.current
    val choices = remember(state.groupings, state.grouping) {
        state.groupings.map { MenuChoice(it.label, it == state.grouping) }
    }
    Box {
        PlezySurface(
            onClick = { open = true },
            modifier = modifier
                .size(PLEBZ_BAND_HEIGHT)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "${T.libraries.groupings.title}: ${state.grouping.label}" }
                .layoutProbe("libraries.chip.grouping"),
            shape = CircleShape,
            color = Color.Transparent,
            contentColor = PlezyColors.Text,
            contentAlignment = Alignment.Center,
            grows = false,
            look = PlebzButtonLook.BARE,
        ) {
            val ink = LocalContentColor.current.copy(alpha = if (focused) 1f else 0.84f)
            Icon(PlezyIcons.Category, contentDescription = null, Modifier.size(16.dp), tint = ink)
        }
        ChoiceMenu(
            expanded = open,
            onDismiss = { open = false },
            title = T.libraries.groupings.title,
            choices = choices,
            onPick = { onPick(state.groupings[it]) },
            probe = "libraries.chip.grouping",
        )
    }
}

internal fun Modifier.bandKeyHandler(
    rtl: Boolean,
    isFirst: Boolean,
    onDown: () -> Unit,
    onLeft: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (event.key) {
        Key.DirectionDown -> {
            onDown()
            true
        }
        Key.DirectionUp -> true
        if (rtl) Key.DirectionRight else Key.DirectionLeft -> {
            if (isFirst) {
                onLeft()
                true
            } else {
                false
            }
        }
        else -> false
    }
}

/**
 * Recommended ("Empfohlen") in Plebz's TV arrangement (Plebz 2.x):
 * full-bleed spotlight backdrop + words over pinned hub shelves, with the view chooser ("Empfohlen ⌄") standing
 * at the same top-left spot as on the grid views.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlebzRecommendedPage(
    state: LibrariesUiState,
    store: LibrariesScreenStore,
    focus: LibrariesFocus,
    appearance: Appearance,
    viewChooserFocus: FocusRequester,
    onOpenLibraryColumn: () -> Unit,
    onOpenLibraryColumnFromChooser: () -> Unit,
) {
    val recommended = remember(store, state.selected?.globalKey) { store.recommended() } ?: return
    val recState by recommended.state.collectAsState()
    val hubs = recState.items
    val first = hubs.firstOrNull { it.items.isNotEmpty() }?.takeIf { recState.load == LoadState.CONTENT }?.let { "${it.id}/${it.items.first().id}" }
    SideEffect { focus.report(LibraryTab.RECOMMENDED, first) }

    var focusedCard by remember(state.selected?.globalKey) { mutableStateOf<MediaCardUi?>(null) }
    val initialCard = hubs.firstOrNull { it.items.isNotEmpty() }?.items?.firstOrNull()
    val spotlightCard by rememberSpotlightCard { focusedCard ?: initialCard }
    val spotlightRows = remember(state.selected?.globalKey) { SpotlightRows() }
    val listState = rememberLazyListState()
    plebzBackToStart { listState.scrollToItem(0) }
    val scope = rememberCoroutineScope()
    val dimens = LocalPlezyDimens.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cardText = rememberCardText()
    val platformScroll = LocalBringIntoViewSpec.current
    val scrollSpec = LocalPlebzScrollSpec.current
    val showChooser = state.tabs.size >= 2

    Box(Modifier.fillMaxSize()) {
        if (recState.load == LoadState.CONTENT) {
            PlebzSpotlightBackdrop(spotlightCard)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screen = maxHeight
            val full = recState.load != LoadState.CONTENT
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().then(if (full) Modifier.height(RECOMMENDED_HEADER_ROOM) else Modifier.weight(1f))) {
                    if (!full) {
                        PlebzSpotlightInfo(
                            spotlightCard,
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = dimens.screenPadding, top = RECOMMENDED_HEADER_ROOM, bottom = com.edde746.plezy.ui.home.WORDS_GAP)
                                .fillMaxWidth(0.57f),
                        )
                    }
                }
                val room = if (full) screen - RECOMMENDED_HEADER_ROOM else spotlightRows.height(screen)
                Box(Modifier.fillMaxWidth().height(room)) {
                    when (recState.load) {
                        LoadState.LOADING -> LoadingState()
                        LoadState.ERROR -> ErrorState(recState.error.orEmpty(), onRetry = recommended::reload)
                        LoadState.EMPTY -> EmptyState(T.libraries.noRecommendations)
                        LoadState.CONTENT -> {
                            CompositionLocalProvider(
                                LocalBringIntoViewSpec provides PinnedRows,
                                LocalCardText provides cardText,
                                com.edde746.plezy.ui.adaptive.LocalPlebzSpotlightRows provides true,
                            ) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .focusGroup()
                                        .layoutProbe("libraries.recommended", reportsFocus = false),
                                    contentPadding = PaddingValues(bottom = room),
                                    verticalArrangement = Arrangement.spacedBy(com.edde746.plezy.ui.adaptive.PLEBZ_ROW_GAP),
                                ) {
                                    itemsIndexed(hubs, key = { _, hub -> hub.id }) { index, hub ->
                                        val isFirstShelf = index == 0
                                        val firstCardId = hub.items.firstOrNull()?.id
                                        CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                                            HubRow(
                                                hub,
                                                appearance,
                                                Modifier
                                                    .onFocusChanged {
                                                        if (!it.hasFocus) return@onFocusChanged
                                                        spotlightRows.current = index
                                                        scope.launch { listState.plebzScrollToItem(index, spec = scrollSpec) }
                                                    }
                                                    .onSizeChanged { spotlightRows.report(index, it.height) },
                                                cardModifier = { card ->
                                                    Modifier
                                                        .rememberFocus(focus.memory, itemKey("${hub.id}/${card.id}"))
                                                        .onFocusChanged { if (it.hasFocus) focusedCard = card }
                                                        .onPreviewKeyEvent { event ->
                                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                            when (event.key) {
                                                                if (rtl) Key.DirectionRight else Key.DirectionLeft -> {
                                                                    if (card.id == firstCardId) {
                                                                        onOpenLibraryColumn()
                                                                        true
                                                                    } else {
                                                                        false
                                                                    }
                                                                }
                                                                Key.DirectionUp -> {
                                                                    if (isFirstShelf && showChooser) {
                                                                        viewChooserFocus.requestFocus()
                                                                        true
                                                                    } else {
                                                                        false
                                                                    }
                                                                }
                                                                else -> false
                                                            }
                                                        }
                                                },
                                                seeAllModifier = Modifier.rememberFocus(focus.memory, "seeAll:${hub.id}"),
                                                onCardClick = { store.open(it.id) },
                                                onCardLongClick = { store.menu(it.id) },
                                                onViewAll = { store.openHub(hub.id) },
                                                bareCards = !appearance.coverTitles,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // The tab row at the exact same spot as on the grid views, its track a little see-through over the stage.
        if (showChooser) {
            PlebzLibraryTabs(
                tabs = state.tabs,
                tab = state.tab,
                onTab = store::selectTab,
                selectedModifier = Modifier.focusRequester(viewChooserFocus).rememberFocus(focus.memory, chipKey(state.tab)),
                onDown = { focus.firstItem(LibraryTab.RECOMMENDED) },
                onLeft = onOpenLibraryColumnFromChooser,
                modifier = Modifier.align(Alignment.TopStart).padding(start = PLEBZ_TV_MARGIN, top = PLEBZ_CONTENT_TOP),
            )
        }
    }
}

/**
 * Genres in Plebz's TV arrangement (Plebz 2.x's Glas genre grid):
 * 5 columns of glass plates across the full page width (no empty detail panel beside them), with Glas's bright focus
 * capsule on focus, Up from row 0 going to the view chooser, and Left from column 0 opening the library column.
 */
@Composable
internal fun PlebzGenresTab(
    store: LibrariesScreenStore,
    focus: LibrariesFocus,
    onRememberKey: (String?) -> Unit,
    onExitLeft: () -> Unit,
    onExitUp: () -> Unit,
) {
    val genres = remember(store) { store.genres() } ?: return
    val state by genres.state.collectAsState()
    val first = state.items.firstOrNull()?.takeIf { state.load == LoadState.CONTENT }?.let { "genre/${it.filterValue}" }
    SideEffect { focus.report(LibraryTab.GENRES, first) }
    when (state.load) {
        LoadState.LOADING -> LoadingState()
        LoadState.ERROR -> ErrorState(state.error.orEmpty(), onRetry = genres::reload)
        LoadState.EMPTY -> EmptyState(T.libraries.noGenres, icon = PlezyIcons.TheaterComedy)
        LoadState.CONTENT -> PlebzGenresGrid(
            items = state.items,
            focus = focus,
            onRememberKey = onRememberKey,
            onExitLeft = onExitLeft,
            onExitUp = onExitUp,
            onPick = { store.openGenre(it.filterValue) },
        )
    }
}

@Composable
internal fun PlebzGenresGrid(
    items: List<com.edde746.plezy.presentation.libraries.GenreTileUi>,
    focus: LibrariesFocus,
    onRememberKey: (String?) -> Unit,
    onExitLeft: () -> Unit,
    onExitUp: () -> Unit,
    onPick: (com.edde746.plezy.presentation.libraries.GenreTileUi) -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val grid = rememberLazyGridState()
    plebzBackToStart { grid.scrollToItem(0) }
    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Fixed(PLEBZ_GRID_COLUMNS),
        contentPadding = PaddingValues(start = PLEBZ_GRID_BLEED, end = PLEBZ_GRID_BLEED, top = PLEBZ_GRID_BLEED, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(PLEBZ_GRID_GUTTER),
        verticalArrangement = Arrangement.spacedBy(PLEBZ_GRID_GUTTER),
        modifier = Modifier
            .fillMaxSize()
            .focusGroup()
            .testTag("plebz.genresGrid")
            .layoutProbe("libraries.genres", reportsFocus = false),
    ) {
        items(items.size, key = { items[it].filterValue }) { index ->
            val genre = items[index]
            val key = itemKey("genre/${genre.filterValue}")
            var tileFocused by remember { mutableStateOf(false) }
            PlezySurface(
                onClick = { onPick(genre) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PLEBZ_GENRE_HEIGHT)
                    .rememberFocus(focus.memory, key)
                    .onFocusChanged {
                        tileFocused = it.isFocused
                        if (it.isFocused) onRememberKey(key)
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            if (rtl) Key.DirectionRight else Key.DirectionLeft -> {
                                if (index % PLEBZ_GRID_COLUMNS == 0) {
                                    onExitLeft()
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionUp -> {
                                if (index < PLEBZ_GRID_COLUMNS) {
                                    onExitUp()
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                    .testTag("plebz.genre.${genre.filterValue}")
                    .layoutProbe("libraries.genre.${genre.title}"),
                // Plebz: a plate of words: the tile corner and the focus fill, no frame at rest (package C).
                shape = com.edde746.plezy.ui.theme.PlebzTileShape,
                color = PlezyColors.SurfaceHigh,
                contentColor = PlezyColors.Text,
                contentAlignment = Alignment.Center,
                grows = false,
            ) {
                val ink = LocalContentColor.current
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        genre.title,
                        Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = if (tileFocused) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = ink,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Top of library content below the place capsule (2.x's `OckerLayout.appleTvContentTop * 0.5 = 56 dp`). */
internal val PLEBZ_CONTENT_TOP = 56.dp

/** Height of the bare filter band controls over a grid. */
internal val PLEBZ_BAND_HEIGHT = 30.dp
internal val PLEBZ_TRACK_HEIGHT = 40.dp
internal val PLEBZ_TRACK_PAD = 5.dp

/** Gap between the filter band and the first row of posters (2.x's `18 * 0.5 = 9 dp`, less the grid's focus bleed). */
internal val PLEBZ_BAND_GAP = 6.dp

/** Extra horizontal/top room inside the grid so the focused poster's ring and growth never clip. */
internal val PLEBZ_GRID_BLEED = 6.dp

/** Poster grid columns beside the detail panel (2.x's 5 columns). */
internal const val PLEBZ_GRID_COLUMNS = 5

/** Gap between posters in Plebz's TV library grid (2.x's `18 * 0.5 = 9 dp`). */
internal val PLEBZ_GRID_GUTTER = 9.dp

/** Height of a Glas genre capsule tile on TV. */
private val PLEBZ_GENRE_HEIGHT = 54.dp

/** Clearance along the top of Recommended so the spotlight's words never collide with the place capsule or view chooser. */
private val RECOMMENDED_HEADER_ROOM = 92.dp

/** Plebz: whether the band shows the library's name at its end (left out, the user's call 2026-12-17). */
private const val PLEBZ_BAND_LOCATION = false
