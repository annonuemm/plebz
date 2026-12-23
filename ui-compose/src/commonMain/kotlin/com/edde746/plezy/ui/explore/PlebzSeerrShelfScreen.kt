package com.edde746.plezy.ui.explore

import com.edde746.plezy.ui.focus.LocalPlebzScrollSpec
import com.edde746.plezy.ui.focus.plebzScrollToItem
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.backend.localizedLoadErrorMessage
import com.edde746.plezy.catalog.seerr.SeerrCatalogSource
import com.edde746.plezy.catalog.seerr.SeerrShelf
import com.edde746.plezy.catalog.seerr.matchWatchProvider
import com.edde746.plezy.catalog.seerr.seerrShelvesFor
import com.edde746.plezy.catalog.toMediaItems
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.presentation.browse.HubUi
import com.edde746.plezy.presentation.explore.ExploreRow
import com.edde746.plezy.presentation.explore.ExploreRowIcon
import com.edde746.plezy.presentation.explore.toHubUi
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.LocalWindowSize
import com.edde746.plezy.ui.adaptive.plebzTvArrangement
import com.edde746.plezy.ui.catalog.CatalogMenuHost
import com.edde746.plezy.ui.catalog.CatalogMenuState
import com.edde746.plezy.ui.catalog.catalogItemOf
import com.edde746.plezy.ui.catalog.rememberCatalogCardActions
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.HubRow
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.PlebzClock
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.components.rememberShelfNavigation
import com.edde746.plezy.ui.components.shelfSpacing
import com.edde746.plezy.ui.home.PinnedRows
import com.edde746.plezy.ui.home.PlebzSpotlightBackdrop
import com.edde746.plezy.ui.home.PlebzSpotlightFrame
import com.edde746.plezy.ui.home.SpotlightRows
import com.edde746.plezy.ui.home.rememberSpotlightCard
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/*
 * Plebz: Curated shelf screen for a Seerr studio, streaming service/network, or genre — ported from Plebz 2.x's
 * SeerrShelfScreen. On TV it renders the spotlight stage with bare-poster pinned shelves and "View All" trailing cards
 * leading to PlebzSeerrFilteredHubScreen; on touch/desktop a standard ScreenHeader over HubRows.
 */

internal sealed interface SeerrShelfState {
    data object Loading : SeerrShelfState
    data class Rows(
        val rows: List<ExploreRow>,
        val shelvesByHubId: Map<String, SeerrShelf>,
        val movieWatchProviderId: Int?,
        val watchRegion: String,
    ) : SeerrShelfState
    data class Failed(val text: String) : SeerrShelfState
    data object Empty : SeerrShelfState
}

/** Session-stable rotation offset for "In Your Library" shelves (matches Plebz 2.x). */
internal val seerrShelfRotation: Int = ((Clock.System.now().toEpochMilliseconds() / 3_600_000L) % 20L).toInt().coerceAtLeast(0)

/** Derives an uppercase ISO-3166 region code (e.g. `DE`, `US`) from the app's active locale tag. */
internal fun watchRegionFromLocale(locale: String): String {
    val parts = locale.split('-', '_')
    if (parts.size >= 2 && parts[1].length == 2) return parts[1].uppercase()
    return when (parts.firstOrNull()?.lowercase()) {
        "de" -> "DE"
        "fr" -> "FR"
        "es" -> "ES"
        "it" -> "IT"
        "nl" -> "NL"
        "pl" -> "PL"
        "ja" -> "JP"
        "ko" -> "KR"
        "sv" -> "SE"
        "da" -> "DK"
        "nb", "no" -> "NO"
        "cs" -> "CZ"
        "hu" -> "HU"
        "tr" -> "TR"
        "pt" -> "BR"
        "ru" -> "RU"
        else -> "US"
    }
}

internal fun todayIsoDate(): String = Clock.System.now().toString().substring(0, 10)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlebzSeerrShelfScreen(
    app: AppSession,
    route: Route.SeerrShelf,
    modifier: Modifier = Modifier,
) {
    val seerrSource = remember(app, route) {
        (app.catalogSources.value.seerr as? SeerrCatalogSource)
            ?: app.catalogSources.value.connected.filterIsInstance<SeerrCatalogSource>().firstOrNull()
    }
    var reloadToken by remember { mutableIntStateOf(0) }
    // Plebz: back from a detail page the shelves are there at once ([PlebzPageCache]), so the cursor finds its card.
    val cacheKey = "seerrShelf:$route"
    var state by remember(route) { mutableStateOf(app.plebzPageCache[cacheKey] as? SeerrShelfState.Rows ?: SeerrShelfState.Loading) }

    LaunchedEffect(seerrSource, route, reloadToken) {
        if (seerrSource == null) {
            state = SeerrShelfState.Empty
            return@LaunchedEffect
        }
        if (reloadToken == 0 && state is SeerrShelfState.Rows) return@LaunchedEffect
        state = SeerrShelfState.Loading
        state = try {
            val region = watchRegionFromLocale(T.locale)
            val providerId = if (route.networkId != null) {
                matchWatchProvider(route.title, seerrSource.watchProviders("movies", region))
            } else {
                null
            }
            val shelves = seerrShelvesFor(
                source = seerrSource,
                todayIso = todayIsoDate(),
                studioId = route.studioId,
                networkId = route.networkId,
                movieGenreId = route.movieGenreId,
                tvGenreId = route.tvGenreId,
                movieWatchProviderId = providerId,
                watchRegion = region,
                rotation = seerrShelfRotation,
            )
            val loaded = coroutineScope {
                shelves.map { shelf ->
                    shelf to async {
                        try {
                            shelf.load(1)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }.mapNotNull { (shelf, deferred) ->
                    val page = deferred.await()?.takeIf { it.items.isNotEmpty() } ?: return@mapNotNull null
                    shelf to page
                }
            }
            if (loaded.isEmpty()) {
                SeerrShelfState.Empty
            } else {
                val map = LinkedHashMap<String, SeerrShelf>()
                val exploreRows = loaded.map { (shelf, page) ->
                    val hubId = "seerr:shelf:${shelf.id}"
                    map[hubId] = shelf
                    val items = page.items.toMediaItems()
                    ExploreRow(
                        hub = MediaHub(
                            id = hubId,
                            identifier = "seerr.shelf.${shelf.id}",
                            title = shelf.title,
                            type = shelf.kind.name.lowercase(),
                            items = items,
                            size = page.totalResults ?: items.size,
                            more = page.hasMore || (page.totalResults ?: 0) > items.size || shelf.tabs != null,
                        ),
                        icon = ExploreRowIcon.POPULAR,
                        providerHubId = shelf.id,
                        totalResults = page.totalResults,
                    )
                }
                SeerrShelfState.Rows(exploreRows, map, providerId, region).also { app.plebzPageCache.put(cacheKey, it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SeerrShelfState.Failed(localizedLoadErrorMessage(e, route.title))
        }
    }

    val actions = rememberCatalogCardActions(app)
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val density = LocalDensity.current
    val posterPx = with(density) { POSTER_WIDTH.roundToPx() }
    val backdropPx = with(density) { LocalWindowSize.current.value.width.roundToPx() }
    val now = remember(state) { Clock.System.now() }
    val loadedState = state as? SeerrShelfState.Rows
    val rows = loadedState?.rows.orEmpty()
    val hubs = remember(rows, posterPx, backdropPx) { rows.map { it.toHubUi(now, posterPx, backdropPx) } }
    val shelfItems = remember(rows) { rows.flatMap { it.hub.items } }
    val open: (List<MediaItem>, String) -> Unit = { items, id -> items.catalogItemOf(id)?.let(actions.open) }
    val menu = remember { CatalogMenuState() }
    val openMenu: (List<MediaItem>, String) -> Unit = { items, id -> items.catalogItemOf(id)?.let { menu.open(it, id) } }
    var message by remember { mutableStateOf<String?>(null) }

    val openViewAll: (HubUi) -> Unit = { hub ->
        val shelf = loadedState?.shelvesByHubId?.get(hub.id)
        if (shelf != null) {
            app.navigator.navigate(
                Route.SeerrFilteredHub(
                    title = if (shelf.tabs != null) route.title else "${route.title} · ${shelf.title}",
                    studioId = route.studioId,
                    networkId = route.networkId,
                    movieGenreId = route.movieGenreId,
                    tvGenreId = route.tvGenreId,
                    movieWatchProviderId = loadedState.movieWatchProviderId,
                    watchRegion = loadedState.watchRegion,
                    shelfId = shelf.id,
                ),
            )
        }
    }

    CatalogMenuHost(
        menu,
        actions,
        onMessage = { message = it },
        modifier
            .fillMaxSize()
            .testTag("plebz.seerrShelf")
            .layoutProbe("seerrShelf", reportsFocus = false),
    ) {
        if (appearance.tv && plebzTvArrangement) {
            PlebzSeerrShelfTvBody(
                title = route.title,
                state = state,
                hubs = hubs,
                shelfItems = shelfItems,
                menu = menu,
                onBack = { app.navigator.back() },
                onRetry = { reloadToken++ },
                onCardClick = open,
                onCardLongClick = openMenu,
                onViewAll = openViewAll,
            )
        } else {
            val list = rememberLazyListState()
            val navigation = rememberShelfNavigation(list)
            Column(Modifier.fillMaxSize()) {
                ScreenHeader(route.title, onBack = { app.navigator.back() }, scrolled = { list.canScrollBackward })
                when (val current = state) {
                    SeerrShelfState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState() }
                    is SeerrShelfState.Failed -> Box(Modifier.fillMaxSize()) { ErrorState(current.text, onRetry = { reloadToken++ }) }
                    SeerrShelfState.Empty -> Box(Modifier.fillMaxSize()) { EmptyState(T.explore.emptyTitle, icon = PlezyIcons.Explore) }
                    is SeerrShelfState.Rows -> LazyColumn(
                        Modifier.fillMaxSize().then(navigation.modifier),
                        state = list,
                        contentPadding = PaddingValues(top = 8.dp, bottom = dimens.sectionSpacing),
                        verticalArrangement = Arrangement.spacedBy(dimens.shelfSpacing),
                    ) {
                        itemsIndexed(hubs, key = { _, hub -> hub.id }) { index, hub ->
                            HubRow(
                                hub,
                                appearance,
                                navigation.item(index),
                                cardModifier = { card -> menu.cardModifier(card.id) },
                                onCardClick = { open(shelfItems, it.id) },
                                onCardLongClick = { openMenu(shelfItems, it.id) },
                                onViewAll = { openViewAll(hub) },
                            )
                        }
                    }
                }
            }
        }
        message?.let { text ->
            TimedToast(
                text,
                "seerrShelf.message",
                onShown = { message = null },
                Modifier.align(Alignment.BottomCenter).padding(bottom = dimens.sectionSpacing),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlebzSeerrShelfTvBody(
    title: String,
    state: SeerrShelfState,
    hubs: List<HubUi>,
    shelfItems: List<MediaItem>,
    menu: CatalogMenuState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCardClick: (List<MediaItem>, String) -> Unit,
    onCardLongClick: (List<MediaItem>, String) -> Unit,
    onViewAll: (HubUi) -> Unit,
) {
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val colors = LocalPlezyColors.current
    val memory = rememberFocusMemory()
    val list = rememberLazyListState(
        remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) },
    )
    val spotlightRows = remember { SpotlightRows() }
    val scope = rememberCoroutineScope()
    val currentHubs by rememberUpdatedState(hubs)
    var focusedCardId by remember { mutableStateOf<String?>(null) }
    val first = hubs.firstOrNull()?.let { hub -> hub.items.firstOrNull()?.let { "${hub.id}/${it.id}" } }

    val spotlightCard = rememberSpotlightCard {
        val listNow = currentHubs
        focusedCardId?.let { id -> listNow.firstNotNullOfOrNull { hub -> hub.items.firstOrNull { it.id == id } } }
            ?: listNow.firstOrNull()?.items?.firstOrNull()
    }.value

    PlebzHidePlace(true)
    Box(
        Modifier
            .fillMaxSize()
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Enter && first != null) {
                        memory.focus(first)
                    }
                }
            }
            .focusGroup(),
    ) {
        PlebzSpotlightBackdrop(spotlightCard)
        val full = state !is SeerrShelfState.Rows
        val platformScroll = LocalBringIntoViewSpec.current
        val navigation = rememberShelfNavigation(list)
        val scrollSpec = LocalPlebzScrollSpec.current
        val pinned = remember { HashMap<Int, Modifier>() }
        val pinRow = { index: Int ->
            Modifier
                .onFocusChanged {
                    if (!it.hasFocus) return@onFocusChanged
                    spotlightRows.current = index
                    scope.launch { list.plebzScrollToItem(index, spec = scrollSpec) }
                }
                .onSizeChanged { spotlightRows.report(index, it.height) }
        }

        PlebzSpotlightFrame(
            card = spotlightCard,
            rows = spotlightRows,
            full = full,
            destination = TopLevelDestination.EXPLORE,
            header = { headerMod ->
                Row(
                    headerMod,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.edde746.plezy.ui.components.PlebzHeaderClock()
                }
            },
        ) { listModifier, room ->
            when (state) {
                SeerrShelfState.Loading -> Box(listModifier) { LoadingState() }
                is SeerrShelfState.Failed -> Box(listModifier) { ErrorState(state.text, onRetry = onRetry) }
                SeerrShelfState.Empty -> Box(listModifier) { EmptyState(T.explore.emptyTitle, icon = PlezyIcons.Explore) }
                is SeerrShelfState.Rows -> CompositionLocalProvider(LocalBringIntoViewSpec provides PinnedRows) {
                    LazyColumn(
                        listModifier.then(navigation.modifier).layoutProbe("seerrShelf.list", reportsFocus = false),
                        state = list,
                        contentPadding = PaddingValues(bottom = room),
                        verticalArrangement = Arrangement.spacedBy(com.edde746.plezy.ui.adaptive.PLEBZ_ROW_GAP),
                    ) {
                        itemsIndexed(hubs, key = { _, hub -> hub.id }) { index, hub ->
                            CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                                HubRow(
                                    hub,
                                    appearance,
                                    navigation.item(index).then(pinned.getOrPut(index) { pinRow(index) }),
                                    cardModifier = { card ->
                                        Modifier
                                            .rememberFocus(memory, "${hub.id}/${card.id}")
                                            .onFocusChanged { if (it.hasFocus) focusedCardId = card.id }
                                            .then(menu.cardModifier(card.id))
                                    },
                                    seeAllModifier = Modifier.rememberFocus(memory, "seeAll:${hub.id}"),
                                    onCardClick = { onCardClick(shelfItems, it.id) },
                                    onCardLongClick = { onCardLongClick(shelfItems, it.id) },
                                    onViewAll = { onViewAll(hub) },
                                    bareCards = !appearance.coverTitles,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top-left back pill carrying the provider/studio/genre name (e.g. ‹ Netflix).
        var backFocused by remember { mutableStateOf(false) }
        PlezySurface(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = dimens.screenPadding, top = 14.dp)
                .onFocusChanged { backFocused = it.isFocused }
                .semantics { contentDescription = title }
                .layoutProbe("seerrShelf.back"),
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
                    title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = ink,
                    maxLines = 1,
                )
            }
        }
    }

    RestoreFocus(
        memory,
        ready = first != null || state !is SeerrShelfState.Loading,
        fallback = first,
    )
}
