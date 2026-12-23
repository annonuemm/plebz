package com.edde746.plezy.ui.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.backend.localizedLoadErrorMessage
import com.edde746.plezy.catalog.seerr.SeerrCatalogSource
import com.edde746.plezy.catalog.seerr.SeerrShelf
import com.edde746.plezy.catalog.seerr.seerrShelvesFor
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.catalog.CatalogMenuHost
import com.edde746.plezy.ui.catalog.CatalogMenuState
import com.edde746.plezy.ui.catalog.catalogItemOf
import com.edde746.plezy.ui.catalog.rememberCatalogCardActions
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.MediaGrid
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.components.gridTop
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.navigation.statusBarOverlap
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

/*
 * Plebz: Paged grid screen behind a Seerr studio, network, or genre shelf (ported from Plebz 2.x's
 * SeerrFilteredHubScreen). When opened from the leading "Alles" row with both Movies and Shows, renders sleek
 * Monochrom tab pills (PlebzTabPill) ("Filme" / "Serien") in the header; pages lazily as the user scrolls.
 */

private data class FilteredGridTab(
    val id: String,
    val label: String,
    val shelf: SeerrShelf,
)

private data class TabLoadState(
    val items: List<MediaItem> = emptyList(),
    val nextPage: Int = 1,
    val hasMore: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
)

@Composable
fun PlebzSeerrFilteredHubScreen(
    app: AppSession,
    route: Route.SeerrFilteredHub,
    modifier: Modifier = Modifier,
) {
    val seerrSource = remember(app, route) {
        (app.catalogSources.value.seerr as? SeerrCatalogSource)
            ?: app.catalogSources.value.connected.filterIsInstance<SeerrCatalogSource>().firstOrNull()
    }
    val tabs = remember(seerrSource, route) {
        if (seerrSource == null) {
            emptyList()
        } else {
            val shelves = seerrShelvesFor(
                source = seerrSource,
                todayIso = todayIsoDate(),
                studioId = route.studioId,
                networkId = route.networkId,
                movieGenreId = route.movieGenreId,
                tvGenreId = route.tvGenreId,
                movieWatchProviderId = route.movieWatchProviderId,
                watchRegion = route.watchRegion,
                rotation = seerrShelfRotation,
            )
            val chosen = shelves.firstOrNull { it.id == route.shelfId } ?: shelves.firstOrNull()
            val chosenTabs = chosen?.tabs
            when {
                chosen == null -> emptyList()
                !chosenTabs.isNullOrEmpty() -> chosenTabs.map { tab ->
                    FilteredGridTab(
                        id = tab.kind.name.lowercase(),
                        label = if (tab.kind == MediaKind.MOVIE) T.libraries.groupings.movies else T.libraries.groupings.shows,
                        shelf = tab,
                    )
                }
                else -> listOf(FilteredGridTab(id = chosen.id, label = chosen.title, shelf = chosen))
            }
        }
    }

    var selectedIndex by remember(route) { mutableIntStateOf(0) }
    val activeTab = tabs.getOrNull(selectedIndex)
    var tabState by remember(route, activeTab?.id) { mutableStateOf(TabLoadState(loading = activeTab != null)) }
    var loadTrigger by remember(route, activeTab?.id) { mutableIntStateOf(0) }

    LaunchedEffect(activeTab, loadTrigger) {
        val tab = activeTab ?: return@LaunchedEffect
        val current = tabState
        if (!current.hasMore && current.items.isNotEmpty()) return@LaunchedEffect
        tabState = current.copy(loading = true, error = null)
        try {
            val page = tab.shelf.load(current.nextPage)
            val seen = current.items.mapTo(mutableSetOf()) { it.id }
            val added = page.items.map { it.toMediaItem() }.filter { seen.add(it.id) }
            tabState = TabLoadState(
                items = current.items + added,
                nextPage = current.nextPage + 1,
                hasMore = page.hasMore && added.isNotEmpty(),
                loading = false,
                error = null,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tabState = current.copy(
                loading = false,
                error = localizedLoadErrorMessage(e, route.title),
            )
        }
    }

    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val colors = LocalPlezyColors.current
    val actions = rememberCatalogCardActions(app)
    val menu = remember { CatalogMenuState() }
    var message by remember { mutableStateOf<String?>(null) }
    val posterPx = with(LocalDensity.current) { POSTER_WIDTH.roundToPx() }
    val memory = rememberFocusMemory()
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
    // Plebz: each tab its own scroll position: one shared grid opened the next tab where the last was left.
    val grid = remember(route, activeTab?.id) { androidx.compose.foundation.lazy.grid.LazyGridState() }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = grid.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 8
        }
    }
    LaunchedEffect(shouldLoadMore, tabState.hasMore, tabState.loading) {
        if (shouldLoadMore && tabState.hasMore && !tabState.loading && tabState.error == null) {
            loadTrigger++
        }
    }

    PlebzHidePlace(true)
    CatalogMenuHost(
        menu,
        actions,
        onMessage = { message = it },
        modifier
            .fillMaxSize()
            .testTag("plebz.seerrFilteredHub")
            .layoutProbe("seerrFilteredHub", reportsFocus = false),
    ) {
        Column(Modifier.fillMaxSize().padding(top = statusBarOverlap)) {
            if (appearance.tv) {
                Row(
                    Modifier.padding(start = dimens.screenPadding, end = dimens.screenPadding, top = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    var backFocused by remember { mutableStateOf(false) }
                    PlezySurface(
                        onClick = { app.navigator.back() },
                        modifier = Modifier
                            .onFocusChanged { backFocused = it.isFocused }
                            .layoutProbe("seerrFilteredHub.back"),
                        shape = CircleShape,
                        color = colors.surface.copy(alpha = 0.90f),
                        contentColor = colors.text,
                        contentAlignment = Alignment.Center,
                        grows = false,
                    ) {
                        val ink = LocalContentColor.current
                        Row(
                            Modifier
                                .then(if (!backFocused) Modifier.border(BorderStroke(1.dp, colors.outline), CircleShape) else Modifier)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(PlebzGlyphs.ChevronLeft, contentDescription = null, Modifier.size(14.dp), tint = ink)
                            Text(
                                route.title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                color = ink,
                                maxLines = 1,
                            )
                        }
                    }
                    if (tabs.size > 1) {
                        tabs.forEachIndexed { index, tab ->
                            com.edde746.plezy.ui.libraries.PlebzTabPill(
                                label = tab.label,
                                current = index == selectedIndex,
                                onClick = { selectedIndex = index },
                                modifier = Modifier
                                    .rememberFocus(memory, "seerrTab:${tab.id}")
                                    .layoutProbe("seerrFilteredHub.tab.${tab.id}"),
                            )
                        }
                    }
                }
            } else {
                ScreenHeader(route.title, onBack = { app.navigator.back() }, contentTitle = true, scrolled = { grid.canScrollBackward }) {
                    if (tabs.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            tabs.forEachIndexed { index, tab ->
                                com.edde746.plezy.ui.libraries.PlebzTabPill(
                                    label = tab.label,
                                    current = index == selectedIndex,
                                    onClick = { selectedIndex = index },
                                )
                            }
                        }
                    }
                }
            }

            Box(Modifier.fillMaxSize()) {
                when {
                    tabState.items.isEmpty() && tabState.loading -> LoadingState()
                    tabState.items.isEmpty() && tabState.error != null -> ErrorState(tabState.error.orEmpty(), onRetry = { loadTrigger++ })
                    tabState.items.isEmpty() -> EmptyState(T.explore.emptyTitle, icon = PlezyIcons.Explore)
                    else -> {
                        val now = remember(tabState.items.size) { Clock.System.now() }
                        val cards = remember(tabState.items, posterPx) {
                            tabState.items.mapNotNull { it.toCatalogCard(now, posterPx, 0) }
                        }
                        MediaGrid(
                            cards.size,
                            cards::getOrNull,
                            CardShape.POSTER,
                            PaddingValues(
                                start = dimens.screenPadding,
                                end = dimens.screenPadding,
                                top = dimens.gridTop,
                                bottom = dimens.sectionSpacing,
                            ),
                            state = grid,
                            onClick = { card -> tabState.items.catalogItemOf(card.id)?.let(actions.open) },
                            cardModifier = { _, card -> Modifier.rememberFocus(memory, card.id).then(menu.cardModifier(card.id)) },
                            onLongClick = { card -> tabState.items.catalogItemOf(card.id)?.let { menu.open(it, card.id) } },
                        )
                        RestoreFocus(
                            memory,
                            ready = cards.isNotEmpty(),
                            fallback = cards.firstOrNull()?.id?.takeIf { appearance.tv || !touch },
                        )
                    }
                }
            }
        }
        message?.let { text ->
            TimedToast(
                text,
                "seerrFilteredHub.message",
                onShown = { message = null },
                Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            )
        }
    }
}

