package com.edde746.plezy.ui.explore

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import dev.edde746.focus.focusRing
import com.edde746.plezy.ui.components.PlebzButtonLook
import com.edde746.plezy.ui.theme.PlebzTileShape
import com.edde746.plezy.ui.focus.LocalPlebzScrollSpec
import com.edde746.plezy.ui.focus.plebzScrollToItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.presentation.browse.HubUi
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.PlaceholderKind
import com.edde746.plezy.presentation.explore.ExploreBody
import com.edde746.plezy.presentation.explore.ExploreTile
import com.edde746.plezy.presentation.explore.ExploreTileAction
import com.edde746.plezy.presentation.explore.ExploreTileShelf
import com.edde746.plezy.presentation.explore.ExploreTileShelfKind
import com.edde746.plezy.presentation.explore.ExploreUiState
import com.edde746.plezy.presentation.explore.PlebzClassics
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.presentation.explore.toHubUi
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.LocalWindowSize
import com.edde746.plezy.ui.catalog.CatalogCardActions
import com.edde746.plezy.ui.catalog.CatalogMenuHost
import com.edde746.plezy.ui.catalog.CatalogMenuState
import com.edde746.plezy.ui.catalog.catalogItemOf
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.HubRow
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.PlebzHeaderGlyph
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.components.rememberShelfNavigation
import com.edde746.plezy.ui.components.sectionTitleStyle
import com.edde746.plezy.ui.home.LocalUltraBlur
import com.edde746.plezy.ui.home.PinnedRows
import com.edde746.plezy.ui.home.PlebzSpotlightBackdrop
import com.edde746.plezy.ui.home.PlebzSpotlightFrame
import com.edde746.plezy.ui.home.SpotlightRows
import com.edde746.plezy.ui.home.rememberSpotlightCard
import com.edde746.plezy.ui.home.spotlightPictureSize
import com.edde746.plezy.ui.home.ultraBlurOn
import com.edde746.plezy.ui.image.LocalArtworkDisplay
import com.edde746.plezy.ui.image.prefetchImage
import coil3.compose.LocalPlatformContext
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.navigation.PlebzRailEntry
import com.edde746.plezy.ui.navigation.PlebzRailSubmenu
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Plebz: Explore in Plebz 2.x's TV arrangement styled in Clean Material 3 Expressive:
 * - Place capsule (`‹ Erkunden`), spotlight stage (feathered top-end corner backdrop 68% x 72%, title/logo, facts,
 *   3-line summary), pinned bare-poster shelves underneath, bare top-right header glyphs (Search, Refresh) beside the
 *   clock, and foldable sub-rows under Erkunden in the side rail (connected sources, Search, Refresh).
 * - Supports Plex destination shelves (square platform logos, word pills) AND Seerr destination shelves (wide duotone
 *   studio/network logo cards, backdrop genre cards), plus 400 ms debounced representative brand spotlight backdrops
 *   without overlaying a random film's title text over a streaming service or studio tile.
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlebzExploreContent(
    state: ExploreUiState,
    intents: ExploreIntents,
    actions: CatalogCardActions,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val memory = rememberFocusMemory()
    val menu = remember { CatalogMenuState() }
    var message by remember { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    val posterPx = with(density) { POSTER_WIDTH.roundToPx() }
    val windowSize = LocalWindowSize.current.value
    val backdropPx = with(density) { windowSize.width.roundToPx() }
    val now = remember(state) { Clock.System.now() }
    val rows = (state.body as? ExploreBody.Rows)?.rows.orEmpty()
    val hubs = remember(rows, posterPx, backdropPx) { rows.map { it.toHubUi(now, posterPx, backdropPx) } }
    val currentHubs by rememberUpdatedState(hubs)
    val shelfItems = remember(rows) { rows.flatMap { it.hub.items } }
    val open = { items: List<MediaItem>, id: String -> items.catalogItemOf(id)?.let(actions.open) }
    val openMenu = { items: List<MediaItem>, id: String -> items.catalogItemOf(id)?.let { menu.open(it, id) } }
    val activeSource = state.sources.firstOrNull { it.selected }

    // Plebz: Explore's card in the navigation island holds its sources where there are several; Search and Refresh stand
    // on the page's header (Monochrom, design audit 2026-12-17).
    // Plebz 2.x's own pages (Friends) follow the sources.
    val railEntries = remember(state.sources, state.showsSwitcher, intents) {
        val sources = if (!state.showsSwitcher) {
            emptyList()
        } else {
            state.sources.map { source ->
                PlebzRailEntry("explore:source:${source.id.id}", source.name, source.selected) { intents.selectSource(source.id) }
            }
        }
        sources + listOfNotNull(
            intents.openTrailerStage?.let { open ->
                PlebzRailEntry("explore:trailerStage", T.trailerStage.title, false, icon = PlebzGlyphs.Theaters, onSelect = open)
            },
            intents.openFriends?.let { open -> PlebzRailEntry("explore:friends", T.plebzHome.friendsPage, false, icon = PlezyIcons.Group, onSelect = open) },
        )
    }
    PlebzRailSubmenu(TopLevelDestination.EXPLORE, railEntries, subtitle = T.plebzNav.sourceCount(state.sources.size))

    val list = rememberLazyListState(
        remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) },
    )
    val spotlightRows = remember { SpotlightRows() }
    val scope = rememberCoroutineScope()
    var focusedCardId by remember { mutableStateOf<String?>(null) }
    var focusedTile by remember { mutableStateOf<ExploreTile?>(null) }
    val brandSpotlightCards = remember(activeSource?.id) { mutableStateMapOf<String, MediaCardUi>() }
    val enrichedSpotlightCards = remember(activeSource?.id) { mutableStateMapOf<String, MediaCardUi>() }

    // When focus rests on a Seerr studio/network tile for 400 ms, fetch one representative title's backdrop.
    LaunchedEffect(focusedTile, intents.loadBrandSpotlight) {
        val tile = focusedTile ?: return@LaunchedEffect
        val action = tile.action
        if (action !is ExploreTileAction.SeerrStudio && action !is ExploreTileAction.SeerrNetwork) return@LaunchedEffect
        if (tile.id in brandSpotlightCards) return@LaunchedEffect
        val loader = intents.loadBrandSpotlight ?: return@LaunchedEffect
        delay(BRAND_SPOTLIGHT_DELAY_MS)
        val item = loader(action) ?: return@LaunchedEffect
        val card = item.toMediaItem().toCatalogCard(Clock.System.now(), posterPx, backdropPx) ?: return@LaunchedEffect
        brandSpotlightCards[tile.id] = card
    }

    val activeTitleId = if (focusedTile == null) {
        focusedCardId ?: hubs.firstOrNull()?.items?.firstOrNull()?.id
    } else {
        null
    }

    // When focus rests on a catalog card missing a summary or clear logo (e.g. Plex Discover hubs),
    // fetch its detail once and cache it for the session so the Spotlight shows full descriptions.
    LaunchedEffect(activeTitleId, intents.loadSpotlightDetail) {
        val cardId = activeTitleId ?: return@LaunchedEffect
        if (cardId in enrichedSpotlightCards) return@LaunchedEffect
        val baseCard = currentHubs.firstNotNullOfOrNull { hub -> hub.items.firstOrNull { it.id == cardId } } ?: return@LaunchedEffect
        // Plebz: also for a card with a backdrop no better than its banner or poster (Plebz 2.x's _needsDetail).
        val catalogOf = shelfItems.catalogItemOf(cardId)
        val ownBackdrop = catalogOf?.backdropUrl?.isNotEmpty() == true
        if (!baseCard.summary.isNullOrBlank() && baseCard.logo != null && ownBackdrop) return@LaunchedEffect
        val catalogItem = catalogOf ?: return@LaunchedEffect
        val loader = intents.loadSpotlightDetail ?: return@LaunchedEffect
        delay(SPOTLIGHT_DETAIL_DELAY_MS)
        // Plebz: a failed lookup keeps the row's card, so the spotlight stops waiting for it.
        val enriched = loader(catalogItem)
        val enrichedCard = enriched?.toMediaItem()?.toCatalogCard(Clock.System.now(), posterPx, backdropPx)
        if (enrichedCard == null) {
            enrichedSpotlightCards[cardId] = baseCard
            return@LaunchedEffect
        }
        enrichedSpotlightCards[cardId] = baseCard.copy(
            summary = enrichedCard.summary ?: baseCard.summary,
            logo = enrichedCard.logo ?: baseCard.logo,
            // Plebz: the detail's backdrop over the row's (often a banner or none).
            backdrops = enrichedCard.backdrops.ifEmpty { baseCard.backdrops },
        )
    }

    val first = remember(rows, hubs) {
        rows.firstOrNull()?.let { row ->
            val tileShelf = row.tileShelf
            if (tileShelf != null) {
                tileShelf.tiles.firstOrNull()?.let { "${row.hub.id}/${it.id}" }
            } else {
                hubs.firstOrNull()?.let { hub -> hub.items.firstOrNull()?.let { exploreCardKey(hub, it.id) } }
            }
        }
    }

    // Plebz: which of a genre's classics stands on the stage: another at each visit, the same after a look into the genre.
    val visit = rememberSaveable { PlebzClassics.nextVisit() }
    // Plebz: the pictures of the genres beside it come ahead, once the focus rests, and those the rows above and below
    // would open with: Plex's are up to 2.6 MB. Then their ground colours, which the server works out from the picture
    // at its first sight: until they came, the ground kept the last picture's.
    val imageContext = LocalPlatformContext.current
    val display = LocalArtworkDisplay.current
    val groundColours = LocalUltraBlur.current.takeIf { ultraBlurOn() }
    LaunchedEffect(focusedTile, spotlightRows.current, rows, visit, groundColours) {
        val row = spotlightRows.current
        val beside = focusedTile?.let { tile -> PlebzClassics.beside(tile, rows.getOrNull(row)?.tileShelf?.tiles.orEmpty(), visit) }.orEmpty()
        val next = listOf(row + 1, row - 1).mapNotNull { at -> rows.getOrNull(at)?.tileShelf?.tiles?.firstOrNull()?.let { PlebzClassics.of(it, visit)?.picture } }
        if (beside.isEmpty() && next.isEmpty()) return@LaunchedEffect
        delay(SPOTLIGHT_DETAIL_DELAY_MS)
        val (width, height) = with(density) { spotlightPictureSize(windowSize).let { it.width.roundToPx() to it.height.roundToPx() } }
        val ahead = (beside + next).mapNotNull { Artwork.fixed(it) }
        for (picture in ahead) prefetchImage(imageContext, picture, display, density.density, width, height)
        if (groundColours != null) for (picture in ahead) groundColours.colors(picture)
    }
    // A service's or studio's tile takes the stage without words: they would be those of a title that isn't in the row.
    val wordlessTile = focusedTile?.let { PlebzClassics.of(it, visit) == null } == true
    val spotlightCard = rememberSpotlightCard {
        val tile = focusedTile
        if (tile != null) {
            when (tile.action) {
                is ExploreTileAction.SeerrStudio, is ExploreTileAction.SeerrNetwork -> brandSpotlightCards[tile.id]
                is ExploreTileAction.SeerrGenre -> tile.imageUrl?.let { url ->
                    MediaCardUi(
                        id = tile.id,
                        title = tile.title,
                        caption = null,
                        shape = CardShape.WIDE,
                        placeholder = PlaceholderKind.MOVIE,
                        artwork = Artwork.fixed(url),
                        backdrops = listOfNotNull(Artwork.fixed(url)),
                    )
                }
                // Plebz: a genre or award brings a scene of a classic of its own, under the genre's name.
                is ExploreTileAction.PlexSection -> PlebzClassics.of(tile, visit)?.let { classic ->
                    MediaCardUi(
                        id = "classic:${tile.id}:${classic.title}",
                        title = tile.title,
                        caption = null,
                        shape = CardShape.WIDE,
                        placeholder = PlaceholderKind.MOVIE,
                        artwork = null,
                        backdrops = listOfNotNull(Artwork.fixed(classic.picture)),
                        facts = T.explore.stagePicture(classic.shownTitle, classic.year.toString()),
                    )
                }
            }
        } else {
            val listNow = currentHubs
            val base = focusedCardId?.let { id -> listNow.firstNotNullOfOrNull { hub -> hub.items.firstOrNull { it.id == id } } }
                ?: listNow.firstOrNull()?.items?.firstOrNull()
            base?.let { enrichedSpotlightCards[it.id] ?: it }
        }
    }.value

    CatalogMenuHost(
        menu,
        actions,
        onMessage = { message = it },
        modifier
            .fillMaxSize()
            .layoutProbe("explore", reportsFocus = false)
            .onPreviewKeyEvent { event ->
                val refresh = event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.R
                if (refresh) intents.refresh()
                refresh
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .focusProperties {
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Enter) {
                            if (first != null) memory.focus(first) else if (state.body == ExploreBody.Loading) cancelFocusChange()
                        }
                    }
                }
                .focusGroup(),
        ) {
            // Plebz: a streaming service's or studio's tile colours the ground in its logo's colours (genre tiles keep
            // their picture's).
            val logoUrl = focusedTile?.takeIf { it.action !is ExploreTileAction.SeerrGenre }?.imageUrl
            val logoGround by com.edde746.plezy.ui.image.rememberLogoGround(logoUrl?.let { com.edde746.plezy.ui.image.trueColourLogo(it) })
            PlebzSpotlightBackdrop(spotlightCard, ultraBlur = true, groundColours = logoGround)
            val full = state.body !is ExploreBody.Rows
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
                waiting = spotlightCard != null && focusedTile == null && spotlightCard.id !in enrichedSpotlightCards &&
                    intents.loadSpotlightDetail != null && shelfItems.catalogItemOf(spotlightCard.id)?.let { item ->
                        spotlightCard.summary.isNullOrBlank() || spotlightCard.logo == null || item.backdropUrl.isNullOrEmpty()
                    } == true,
                rows = spotlightRows,
                full = full,
                destination = TopLevelDestination.EXPLORE,
                showSpotlightInfo = !wordlessTile,
                header = { headerMod ->
                    PlebzExploreHeader(
                        hasSearch = activeSource != null,
                        onSearch = { activeSource?.let { intents.openSearch(it.id) } },
                        onRefresh = intents.refresh,
                        onFriends = intents.openFriends,
                        onTrailerStage = intents.openTrailerStage,
                        memory = memory,
                        below = first,
                        modifier = headerMod,
                    )
                },
            ) { listModifier, room ->
                when (val body = state.body) {
                    ExploreBody.Loading -> Box(listModifier) { LoadingState() }
                    is ExploreBody.Failed -> Box(listModifier) { ErrorState(body.text, onRetry = intents.retry) }
                    is ExploreBody.Empty -> Box(listModifier) { EmptyState(body.text, icon = PlezyIcons.Explore) }
                    is ExploreBody.Rows -> CompositionLocalProvider(LocalBringIntoViewSpec provides PinnedRows) {
                        LazyColumn(
                            listModifier.then(navigation.modifier).layoutProbe("explore.list", reportsFocus = false),
                            state = list,
                            contentPadding = PaddingValues(bottom = room),
                            verticalArrangement = Arrangement.spacedBy(com.edde746.plezy.ui.adaptive.PLEBZ_ROW_GAP),
                        ) {
                            itemsIndexed(hubs, key = { _, hub -> hub.id }) { index, hub ->
                                val row = rows.getOrNull(index)
                                val tileShelf = row?.tileShelf
                                CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                                    if (tileShelf != null) {
                                        PlebzTileShelfRow(
                                            title = hub.title,
                                            shelf = tileShelf,
                                            hubId = hub.id,
                                            modifier = navigation.item(index).then(pinned.getOrPut(index) { pinRow(index) }),
                                            tileModifier = { tile ->
                                                Modifier
                                                    .rememberFocus(memory, exploreCardKey(hub, tile.id))
                                                    .onFocusChanged {
                                                        if (it.hasFocus) {
                                                            focusedTile = tile
                                                            focusedCardId = null
                                                        }
                                                    }
                                            },
                                            onTileClick = intents::openTile,
                                        )
                                    } else {
                                        HubRow(
                                            hub,
                                            appearance,
                                            navigation.item(index).then(pinned.getOrPut(index) { pinRow(index) }),
                                            cardModifier = { card ->
                                                Modifier
                                                    .rememberFocus(memory, exploreCardKey(hub, card.id))
                                                    .onFocusChanged {
                                                        if (it.hasFocus) {
                                                            focusedTile = null
                                                            focusedCardId = card.id
                                                        }
                                                    }
                                                    .then(menu.cardModifier(card.id))
                                            },
                                            seeAllModifier = Modifier.rememberFocus(memory, "seeAll:${hub.id}"),
                                            onCardClick = { open(shelfItems, it.id) },
                                            onCardLongClick = { openMenu(shelfItems, it.id) },
                                            onViewAll = { rows.firstOrNull { it.hub.id == hub.id }?.let(intents.openViewAll) },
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
        message?.let { text ->
            TimedToast(
                text,
                "explore.message",
                onShown = { message = null },
                Modifier.align(Alignment.BottomCenter).padding(bottom = dimens.sectionSpacing),
            )
        }
    }

    RestoreFocus(
        memory,
        ready = first != null || state.body !is ExploreBody.Loading,
        fallback = first ?: EXPLORE_SEARCH_KEY,
    )
}

@Composable
private fun PlebzExploreHeader(
    hasSearch: Boolean,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    onFriends: (() -> Unit)?,
    onTrailerStage: (() -> Unit)?,
    memory: FocusMemory,
    below: String?,
    modifier: Modifier = Modifier,
) {
    val downToRows = Modifier.onPreviewKeyEvent { event ->
        event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && below != null && memory.focus(below)
    }
    Row(
        modifier.then(downToRows).focusGroup().layoutProbe("explore.filters", reportsFocus = false),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Plebz 2.x's own pages first, then Search and Refresh.
        if (onTrailerStage != null) {
            PlebzExploreGlyphButton(
                icon = PlebzGlyphs.Theaters,
                label = T.trailerStage.title,
                onClick = onTrailerStage,
                modifier = Modifier
                    .rememberFocus(memory, EXPLORE_TRAILER_STAGE_KEY)
                    .testTag("plebz.explore.trailerStage")
                    .layoutProbe("explore.trailerStage"),
            )
        }
        if (onFriends != null) {
            PlebzExploreGlyphButton(
                icon = PlezyIcons.Group,
                label = T.plebzHome.friendsPage,
                onClick = onFriends,
                modifier = Modifier
                    .rememberFocus(memory, EXPLORE_FRIENDS_KEY)
                    .testTag("plebz.explore.friends")
                    .layoutProbe("explore.friends"),
            )
        }
        if (hasSearch) {
            PlebzExploreGlyphButton(
                icon = PlebzGlyphs.Search,
                label = T.common.search,
                onClick = onSearch,
                modifier = Modifier
                    .rememberFocus(memory, EXPLORE_SEARCH_KEY)
                    .testTag("plebz.explore.search")
                    .layoutProbe("explore.openSearch"),
            )
        }
        PlebzExploreGlyphButton(
            icon = PlebzGlyphs.ArrowClockwise,
            label = T.common.refresh,
            onClick = onRefresh,
            modifier = Modifier
                .rememberFocus(memory, EXPLORE_REFRESH_KEY)
                .testTag("plebz.explore.refresh")
                .layoutProbe("explore.refresh"),
        )
        com.edde746.plezy.ui.components.PlebzHeaderClock(Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun PlebzExploreGlyphButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(PlebzHeaderGlyph)
            .semantics { contentDescription = label },
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = PlezyColors.Text.copy(alpha = 0.85f),
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.BARE,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp))
    }
}

/**
 * Plebz: One Discover destination shelf — Plex streaming providers as square logo tiles, Seerr studios & streaming
 * networks as wide duotone-logo cards, Seerr genres as wide backdrop cards, or Plex genres/awards as word pills.
 */
@Composable
internal fun PlebzTileShelfRow(
    title: String,
    shelf: ExploreTileShelf,
    hubId: String,
    modifier: Modifier = Modifier,
    tileModifier: (ExploreTile) -> Modifier = { Modifier },
    onTileClick: (ExploreTile) -> Unit,
) {
    val dimens = LocalPlezyDimens.current
    val colors = LocalPlezyColors.current
    val spacing = when (shelf.kind) {
        ExploreTileShelfKind.PLATFORM, ExploreTileShelfKind.BRAND, ExploreTileShelfKind.GENRE -> 12.dp
        ExploreTileShelfKind.CHIP -> 10.dp
    }
    Column(
        modifier
            .fillMaxWidth()
            .testTag("plebz.explore.tileShelf.$hubId"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            Modifier.padding(horizontal = dimens.screenPadding),
            style = sectionTitleStyle(),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) FocusDirection.Right else FocusDirection.Left
        LazyRow(
            // Right past the last tile stays on it, as a row ends (Plebz 2.x), not up to the header's glyphs.
            modifier = Modifier
                .focusProperties { onExit = { if (requestedFocusDirection == forward) cancelFocusChange() } }
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = dimens.screenPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(shelf.tiles, key = { it.id }) { tile ->
                when (shelf.kind) {
                    ExploreTileShelfKind.PLATFORM -> PlebzPlatformTile(
                        tile = tile,
                        modifier = tileModifier(tile),
                        onClick = { onTileClick(tile) },
                    )
                    ExploreTileShelfKind.BRAND -> PlebzBrandTile(
                        tile = tile,
                        modifier = tileModifier(tile),
                        onClick = { onTileClick(tile) },
                    )
                    ExploreTileShelfKind.GENRE -> PlebzGenreTile(
                        tile = tile,
                        modifier = tileModifier(tile),
                        onClick = { onTileClick(tile) },
                    )
                    ExploreTileShelfKind.CHIP -> PlebzDirectoryPillTile(
                        tile = tile,
                        modifier = tileModifier(tile),
                        onClick = { onTileClick(tile) },
                    )
                }
            }
        }
    }
}

/** Plebz: a provider's square logo tile: a picture, so the posters' focus ring, no frame at rest (package C). */
@Composable
private fun PlebzPlatformTile(
    tile: ExploreTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    val shape = PlebzTileShape
    Box(
        modifier
            .size(PLATFORM_TILE_SIZE)
            .layoutProbe("explore.tile.${tile.id}")
            .focusRing(shape)
            .clip(shape)
            .background(colors.surfaceHigh)
            .semantics { contentDescription = tile.title }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        RemoteImage(
            Artwork.fixed(tile.imageUrl),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            blank = colors.surfaceHigh,
            error = {
                Text(
                    tile.title,
                    Modifier.padding(10.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
    }
}

/**
 * Plebz: a Seerr studio's or streaming service's duotone logo on a tonal tile (as Plebz 2.x's BrandTileCard): a
 * picture, so the posters' focus ring, never the focus fill a white logo would vanish in (package C).
 */
@Composable
private fun PlebzBrandTile(
    tile: ExploreTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    val shape = PlebzTileShape
    Box(
        modifier
            .width(BRAND_TILE_WIDTH)
            .height(BRAND_TILE_HEIGHT)
            .layoutProbe("explore.tile.${tile.id}")
            .focusRing(shape)
            .clip(shape)
            .background(colors.surfaceHigh)
            .semantics { contentDescription = tile.title }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val artwork = Artwork.fixed(tile.imageUrl)
        val name: @Composable () -> Unit = {
            Text(
                tile.title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (artwork == null) {
            name()
        } else {
            RemoteImage(
                artwork,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                blank = Color.Transparent,
                error = { name() },
            )
        }
    }
}

/** Plebz: a Seerr genre's picture under a scrim with its name: a picture, so the posters' focus ring (package C). */
@Composable
private fun PlebzGenreTile(
    tile: ExploreTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    val shape = PlebzTileShape
    Box(
        modifier
            .width(BRAND_TILE_WIDTH)
            .height(BRAND_TILE_HEIGHT)
            .layoutProbe("explore.tile.${tile.id}")
            .focusRing(shape)
            .clip(shape)
            .background(colors.surfaceHigh)
            .semantics { contentDescription = tile.title }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Artwork.fixed(tile.imageUrl)?.let { art ->
            RemoteImage(
                art,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                blank = colors.surfaceHigh,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.78f))),
        )
        Text(
            tile.title,
            Modifier.padding(horizontal = 14.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Plebz: a directory's name (a genre, an award) on a tonal plate: words, so the focus fill, no frame (package C). */
@Composable
private fun PlebzDirectoryPillTile(
    tile: ExploreTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .height(DIRECTORY_PILL_HEIGHT)
            .widthIn(min = DIRECTORY_PILL_MIN_WIDTH)
            .onFocusChanged { focused = it.isFocused }
            .layoutProbe("explore.tile.${tile.id}"),
        shape = PlebzTileShape,
        color = colors.surfaceHigh,
        contentColor = colors.text,
        contentAlignment = Alignment.Center,
        grows = false,
    ) {
        Text(
            tile.title,
            Modifier.padding(horizontal = 18.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium),
            color = LocalContentColor.current,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun exploreCardKey(hub: HubUi, id: String) = "${hub.id}/$id"

private const val EXPLORE_SEARCH_KEY = "plebz:explore:search"
private const val EXPLORE_REFRESH_KEY = "plebz:explore:refresh"
private const val EXPLORE_FRIENDS_KEY = "plebz:explore:friends"
private const val EXPLORE_TRAILER_STAGE_KEY = "plebz:explore:trailerStage"
private const val BRAND_SPOTLIGHT_DELAY_MS = 400L
private const val SPOTLIGHT_DETAIL_DELAY_MS = 280L
private val PLATFORM_TILE_SIZE = 104.dp
private val BRAND_TILE_WIDTH = 168.dp
private val BRAND_TILE_HEIGHT = 96.dp
private val DIRECTORY_PILL_HEIGHT = 44.dp
private val DIRECTORY_PILL_MIN_WIDTH = 96.dp
