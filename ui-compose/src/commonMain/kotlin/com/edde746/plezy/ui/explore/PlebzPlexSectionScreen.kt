package com.edde746.plezy.ui.explore

import com.edde746.plezy.ui.focus.LocalPlebzScrollSpec
import com.edde746.plezy.ui.focus.plebzScrollToItem
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.explore.toCatalogCard
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.backend.localizedLoadErrorMessage
import com.edde746.plezy.catalog.CatalogHub
import com.edde746.plezy.catalog.plex.PlexCatalogSource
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
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.launch

/*
 * Plebz: One Plex Discover destination (a streaming service like Prime Video/Netflix/Disney+, a genre, or an award)
 * as its own page of shelves, ported from Plebz 2.x's PlexSectionScreen. On TV it uses the same spotlight stage and
 * bare-poster pinned shelves as Explore; on touch/desktop a standard ScreenHeader over HubRows.
 */

internal sealed interface PlexSectionState {
    data object Loading : PlexSectionState
    data class Rows(val rows: List<ExploreRow>) : PlexSectionState
    data class Failed(val text: String) : PlexSectionState
    data object Empty : PlexSectionState
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlebzPlexSectionScreen(
    app: AppSession,
    route: Route.PlexSection,
    modifier: Modifier = Modifier,
) {
    val plexSource = remember(app, route.sectionKey) {
        app.catalogSources.value.connected.filterIsInstance<PlexCatalogSource>().firstOrNull()
    }
    var reloadToken by remember { mutableIntStateOf(0) }
    // Plebz: back from a detail page the rows are there at once ([PlebzPageCache]), so the cursor finds its card.
    val cacheKey = "plexSection:${route.sectionKey}"
    var state by remember(route.sectionKey) { mutableStateOf(app.plebzPageCache[cacheKey] as? PlexSectionState.Rows ?: PlexSectionState.Loading) }

    LaunchedEffect(plexSource, route.sectionKey, reloadToken) {
        if (plexSource == null) {
            state = PlexSectionState.Empty
            return@LaunchedEffect
        }
        if (reloadToken == 0 && state is PlexSectionState.Rows) return@LaunchedEffect
        state = PlexSectionState.Loading
        state = try {
            val fetched = plexSource.fetchSectionHubs(route.sectionKey)
            val rows = fetched.map { hub -> hub.toSectionExploreRow(route.sectionKey) }
            if (rows.isEmpty()) PlexSectionState.Empty else PlexSectionState.Rows(rows).also { app.plebzPageCache.put(cacheKey, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlexSectionState.Failed(localizedLoadErrorMessage(e, route.title))
        }
    }

    val actions = rememberCatalogCardActions(app)
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val density = LocalDensity.current
    val posterPx = with(density) { POSTER_WIDTH.roundToPx() }
    val backdropPx = with(density) { LocalWindowSize.current.value.width.roundToPx() }
    val now = remember(state) { Clock.System.now() }
    val rows = (state as? PlexSectionState.Rows)?.rows.orEmpty()
    val hubs = remember(rows, posterPx, backdropPx) { rows.map { it.toHubUi(now, posterPx, backdropPx) } }
    val shelfItems = remember(rows) { rows.flatMap { it.hub.items } }
    val open: (List<MediaItem>, String) -> Unit = { items, id -> items.catalogItemOf(id)?.let(actions.open) }
    val menu = remember { CatalogMenuState() }
    val openMenu: (List<MediaItem>, String) -> Unit = { items, id -> items.catalogItemOf(id)?.let { menu.open(it, id) } }
    var message by remember { mutableStateOf<String?>(null) }

    CatalogMenuHost(
        menu,
        actions,
        onMessage = { message = it },
        modifier
            .fillMaxSize()
            .testTag("plebz.plexSection")
            .layoutProbe("plexSection", reportsFocus = false),
    ) {
        if (appearance.tv && plebzTvArrangement) {
            PlebzPlexSectionTvBody(
                title = route.title,
                state = state,
                hubs = hubs,
                shelfItems = shelfItems,
                menu = menu,
                onBack = { app.navigator.back() },
                onRetry = { reloadToken++ },
                onCardClick = open,
                onCardLongClick = openMenu,
                loadSpotlightDetail = { item ->
                    plexSource?.let { src ->
                        try {
                            src.fetchDetail(item, castLimit = 0, relatedLimit = 0).item
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                },
            )
        } else {
            val list = rememberLazyListState()
            val navigation = rememberShelfNavigation(list)
            Column(Modifier.fillMaxSize()) {
                ScreenHeader(route.title, onBack = { app.navigator.back() }, scrolled = { list.canScrollBackward })
                when (val current = state) {
                    PlexSectionState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState() }
                    is PlexSectionState.Failed -> Box(Modifier.fillMaxSize()) { ErrorState(current.text, onRetry = { reloadToken++ }) }
                    PlexSectionState.Empty -> Box(Modifier.fillMaxSize()) { EmptyState(T.explore.emptyTitle, icon = PlezyIcons.Explore) }
                    is PlexSectionState.Rows -> LazyColumn(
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
                            )
                        }
                    }
                }
            }
        }
        message?.let { text ->
            TimedToast(
                text,
                "plexSection.message",
                onShown = { message = null },
                Modifier.align(Alignment.BottomCenter).padding(bottom = dimens.sectionSpacing),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlebzPlexSectionTvBody(
    title: String,
    state: PlexSectionState,
    hubs: List<HubUi>,
    shelfItems: List<MediaItem>,
    menu: CatalogMenuState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCardClick: (List<MediaItem>, String) -> Unit,
    onCardLongClick: (List<MediaItem>, String) -> Unit,
    loadSpotlightDetail: suspend (CatalogItem) -> CatalogItem? = { null },
) {
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val colors = LocalPlezyColors.current
    val density = LocalDensity.current
    val posterPx = with(density) { POSTER_WIDTH.roundToPx() }
    val backdropPx = with(density) { LocalWindowSize.current.value.width.roundToPx() }
    val memory = rememberFocusMemory()
    val list = rememberLazyListState(
        remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) },
    )
    val spotlightRows = remember { SpotlightRows() }
    val scope = rememberCoroutineScope()
    val currentHubs by rememberUpdatedState(hubs)
    var focusedCardId by remember { mutableStateOf<String?>(null) }
    val enrichedCards = remember(title) { mutableStateMapOf<String, MediaCardUi>() }
    val first = hubs.firstOrNull()?.let { hub -> hub.items.firstOrNull()?.let { "${hub.id}/${it.id}" } }

    val activeId = focusedCardId ?: hubs.firstOrNull()?.items?.firstOrNull()?.id
    LaunchedEffect(activeId) {
        val id = activeId ?: return@LaunchedEffect
        if (id in enrichedCards) return@LaunchedEffect
        val base = currentHubs.firstNotNullOfOrNull { hub -> hub.items.firstOrNull { it.id == id } } ?: return@LaunchedEffect
        // Plebz: also for a card without a backdrop of its own (a banner or the poster stands in), as Plebz 2.x.
        val item = shelfItems.catalogItemOf(id) ?: return@LaunchedEffect
        if (!base.summary.isNullOrBlank() && base.logo != null && !item.backdropUrl.isNullOrEmpty()) return@LaunchedEffect
        delay(280L)
        // Plebz: a failed lookup keeps the row's card, so the spotlight stops waiting for it.
        val card = loadSpotlightDetail(item)?.toMediaItem()?.toCatalogCard(Clock.System.now(), posterPx, backdropPx)
        if (card == null) {
            enrichedCards[id] = base
            return@LaunchedEffect
        }
        enrichedCards[id] = base.copy(
            summary = card.summary ?: base.summary,
            logo = card.logo ?: base.logo,
            backdrops = card.backdrops.ifEmpty { base.backdrops },
        )
    }

    val spotlightCard = rememberSpotlightCard {
        val listNow = currentHubs
        val base = focusedCardId?.let { id -> listNow.firstNotNullOfOrNull { hub -> hub.items.firstOrNull { it.id == id } } }
            ?: listNow.firstOrNull()?.items?.firstOrNull()
        base?.let { enrichedCards[it.id] ?: it }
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
        val full = state !is PlexSectionState.Rows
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
            // Plebz: the words wait while the card's detail (logo, summary) is being fetched.
            waiting = spotlightCard != null && spotlightCard.id !in enrichedCards &&
                shelfItems.catalogItemOf(spotlightCard.id)?.let { item ->
                    spotlightCard.summary.isNullOrBlank() || spotlightCard.logo == null || item.backdropUrl.isNullOrEmpty()
                } == true,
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
                PlexSectionState.Loading -> Box(listModifier) { LoadingState() }
                is PlexSectionState.Failed -> Box(listModifier) { ErrorState(state.text, onRetry = onRetry) }
                PlexSectionState.Empty -> Box(listModifier) { EmptyState(T.explore.emptyTitle, icon = PlezyIcons.Explore) }
                is PlexSectionState.Rows -> CompositionLocalProvider(LocalBringIntoViewSpec provides PinnedRows) {
                    LazyColumn(
                        listModifier.then(navigation.modifier).layoutProbe("plexSection.list", reportsFocus = false),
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
                                    onCardClick = { onCardClick(shelfItems, it.id) },
                                    onCardLongClick = { onCardLongClick(shelfItems, it.id) },
                                    bareCards = !appearance.coverTitles,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top-left back pill carrying the provider/genre name (e.g. ‹ Prime Video).
        PlezySurface(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = dimens.screenPadding, top = 14.dp)
                .semantics { contentDescription = title }
                .layoutProbe("plexSection.back"),
            shape = CircleShape,
            color = colors.surface.copy(alpha = 0.88f),
            contentColor = PlezyColors.Text.copy(alpha = 0.92f),
            contentAlignment = Alignment.Center,
            grows = false,
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PlebzGlyphs.ChevronLeft, contentDescription = null, Modifier.size(14.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }

    RestoreFocus(
        memory,
        ready = first != null || state !is PlexSectionState.Loading,
        fallback = first,
    )
}

private fun CatalogHub.toSectionExploreRow(sectionKey: String): ExploreRow = ExploreRow(
    hub = MediaHub(
        id = "plex:section:$sectionKey:$id",
        identifier = id,
        title = title,
        type = "mixed",
        items = page.items.toMediaItems(),
        size = page.totalResults ?: page.items.size,
        more = false,
    ),
    icon = ExploreRowIcon.RECOMMENDED,
    providerHubId = id,
    style = style,
    totalResults = page.totalResults,
)
