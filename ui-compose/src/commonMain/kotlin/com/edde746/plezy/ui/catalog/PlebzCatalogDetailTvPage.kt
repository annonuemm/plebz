package com.edde746.plezy.ui.catalog

import com.edde746.plezy.ui.components.PlebzButtonLook
import com.edde746.plezy.ui.components.PlebzLoader // Plebz: its loader in place of Material's spinners
import com.edde746.plezy.ui.focus.LocalPlebzScrollSpec
import com.edde746.plezy.ui.focus.plebzScrollToItem
import com.edde746.plezy.tmdb.TmdbSubject
import com.edde746.plezy.ui.components.plebzCatalogLogo
import com.edde746.plezy.presentation.home.PlebzFriendWatch
import com.edde746.plezy.ui.detail.PlebzFriendsSummary
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEnterExitScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import com.edde746.plezy.ui.detail.rememberPlebzDetailFade
import com.edde746.plezy.ui.theme.drawPrepared
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.edde746.plezy.catalog.CatalogAvailability
import com.edde746.plezy.catalog.CatalogCastMember
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.catalog.label
import com.edde746.plezy.format.formatDurationTextual
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.browse.HubIcon
import com.edde746.plezy.presentation.browse.HubUi
import com.edde746.plezy.presentation.browse.PlaceholderKind
import com.edde746.plezy.presentation.catalog.CatalogDetailUiState
import com.edde746.plezy.presentation.catalog.CatalogLibraryCopy
import com.edde746.plezy.presentation.catalog.CatalogLibrarySection
import com.edde746.plezy.presentation.catalog.CatalogRelationEntry
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.ratings.plebzAverageScore
import com.edde746.plezy.presentation.ratings.ratingChips
import com.edde746.plezy.presentation.seerr.SeerrBlock
import com.edde746.plezy.strings.T
import com.edde746.plezy.trackers.ratings.withCommunityRatings
import com.edde746.plezy.ui.adaptive.LocalWindowSize
import com.edde746.plezy.ui.components.ArtworkPlaceholder
import com.edde746.plezy.ui.components.Badge
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.HubRow
import com.edde746.plezy.ui.focus.rememberPlebzRowReturn
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezySheet
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.ScrollRow
import com.edde746.plezy.ui.components.sectionTitleStyle
import com.edde746.plezy.ui.focus.StaysPut
import com.edde746.plezy.ui.focus.tvRow
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.LogoRecolour
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.libraries.libraryIcon
import com.edde746.plezy.ui.navigation.NavigationBackdrop
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.navigation.clipToNavigation
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.ratings.BackendLogo
import com.edde746.plezy.ui.ratings.RatingLogo
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import com.edde746.plezy.ui.theme.contentDirection
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.overlayOpener
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.launch

/*
 * Plebz: Explore Detail TV Stage — ported from Plebz 2.x's CatalogItemStage + CatalogItemDetailScreen and harmonized
 * with PlebzDetailTvPage in Clean Material 3 Expressive + Variant A Editorial Typography:
 * - Full-bleed sharp backdrop at rest -> feathered top-end corner box (68% x 72%) while browsing rows below.
 * - Top-left Home button reachable via UP from the action row.
 * - Bottom-left Hero block: Clear Logo or bold display title, optional tagline, Variant A editorial metadata row
 *   (year · runtime · ★ rating · hairline age rating · muted genres), optional Seerr availability status line,
 *   3–5 line overview, library status line while resolving/absent, and action row (primary white pill —
 *   "Open in Library" when owned, else Request / Watchlist / Trailer — plus connected neutral secondary buttons
 *   and Info sheet).
 * - Bottom-right Fact Card (up to 7 clean key/value lines: status/episodes, next episode, released, director, writer,
 *   network/studio, country, ended/budget/revenue), hidden while browsing rows below.
 * - Pressing DOWN raises the rows below in Flutter's exact order: In these libraries (owned copies), Cast/Characters,
 *   Related titles (franchise relations), and More like this. Uses a page-scoped stable FocusRequester map and a single
 *   scroll/focus coordinator so LazyLayout reuse can never drop D-pad focus.
 */

private data class CatalogFocusTransition(
    val from: String,
    val stop: String,
    val sectionIndex: Int,
    val key: String,
    val seq: Int,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlebzCatalogDetailTvPage(
    state: CatalogDetailUiState,
    intents: CatalogDetailIntents,
    modifier: Modifier = Modifier,
) {
    val dimens = LocalPlezyDimens.current
    val focus = rememberFocusMemory()
    var stop by rememberSaveable { mutableStateOf(HERO_STOP) }
    var infoSheetOpen by rememberSaveable { mutableStateOf(false) }
    var focusTransition by remember { mutableStateOf<CatalogFocusTransition?>(null) }
    var transitionSeq by remember { mutableIntStateOf(0) }

    // Page-scoped stable FocusRequesters immune to LazyLayout prefetch/reuse churn.
    val requesters = remember(focus) { mutableMapOf<String, FocusRequester>() }
    val requesterFor: (String) -> FocusRequester = remember(requesters) {
        { key -> requesters.getOrPut(key) { FocusRequester() } }
    }

    val browsing = stop != HERO_STOP
    val browseProgress by animateFloatAsState(
        targetValue = if (browsing) 1f else 0f,
        animationSpec = tween(effectMillis(STAGE_MS)),
        label = "plebzCatalogDetailBrowse",
    )

    val list = rememberLazyListState(
        remember { LazyLayoutCacheWindow(aheadFraction = 1.0f, behindFraction = 1.0f) },
    )

    val copies = (state.library as? CatalogLibrarySection.Copies)?.copies.orEmpty()
    val sections = buildList {
        add(HERO_STOP)
        if (copies.isNotEmpty()) add("copies")
        if (state.cast.isNotEmpty()) add("cast")
        if (state.relations.isNotEmpty()) add("relations")
        if (state.related.isNotEmpty()) add("related")
    }
    val hasSectionsBelow = sections.size > 1
    val firstSectionKey = sections.getOrNull(1)

    val rowReturn = rememberPlebzRowReturn()

    fun targetKeyForSection(sectionKey: String): String? {
        if (sectionKey == HERO_STOP) return PRIMARY_ACTION_KEY
        val cards = when (sectionKey) {
            "copies" -> copies.map { "copy/${it.key}" }
            "cast" -> state.cast.indices.map { "cast/$it" }
            "relations" -> state.relations.indices.map { "relation/$it" }
            "related" -> state.related.map { "related/${it.identityKey}" }
            else -> emptyList()
        }
        return rowReturn.card(sectionKey, cards::contains) ?: cards.firstOrNull()
    }

    fun prevSectionOf(sectionKey: String): String? {
        val idx = sections.indexOf(sectionKey)
        return if (idx > 0) sections[idx - 1] else null
    }

    fun nextSectionOf(sectionKey: String): String? {
        val idx = sections.indexOf(sectionKey)
        return if (idx >= 0 && idx + 1 < sections.size) sections[idx + 1] else null
    }

    fun FocusEnterExitScope.moveToSection(sectionKey: String) {
        // Plebz: where focus is now, for a handover that fails (the page goes back there instead of showing a stop
        // that holds no focus).
        val from = stop
        rowReturn.leave(from, focus.focusedKey)
        val sectionIndex = sections.indexOf(sectionKey)
        val targetKey = targetKeyForSection(sectionKey)
        if (sectionIndex < 0 || targetKey == null) {
            cancelFocusChange()
            return
        }
        val visible = list.layoutInfo.visibleItemsInfo.any { it.index == sectionIndex }
        if (visible) {
            stop = sectionKey
            if (focus.focus(targetKey)) {
                focusTransition = null
                return
            }
        }
        stop = sectionKey
        transitionSeq += 1
        focusTransition = CatalogFocusTransition(
            from = from,
            stop = sectionKey,
            sectionIndex = sectionIndex,
            key = targetKey,
            seq = transitionSeq,
        )
        cancelFocusChange()
    }

    // Single scroll & focus-handoff coordinator (mirrors PlebzDetailTvPage).
    val scrollSpec = LocalPlebzScrollSpec.current
    LaunchedEffect(stop, focusTransition) {
        val transition = focusTransition
        val targetStop = transition?.stop ?: stop
        val stopIndex = sections.indexOf(targetStop).coerceAtLeast(0)
        val alreadyAtStop = list.firstVisibleItemIndex == stopIndex && list.firstVisibleItemScrollOffset == 0
        if (transition == null) {
            if (!alreadyAtStop) list.plebzScrollToItem(stopIndex, 0, scrollSpec)
            return@LaunchedEffect
        }
        val scrollJob = if (!alreadyAtStop) launch { list.plebzScrollToItem(stopIndex, 0, scrollSpec) } else null
        var focused = false
        while (!focused && scrollJob?.isActive == true) {
            if (list.layoutInfo.visibleItemsInfo.any { it.index == transition.sectionIndex }) {
                focused = focus.focus(transition.key)
            }
            if (!focused) withFrameNanos { }
        }
        scrollJob?.join()
        var attempts = 0
        while (!focused && attempts < 8) {
            focused = focus.focus(transition.key)
            if (!focused) {
                withFrameNanos { }
                attempts++
            }
        }
        // Plebz: the handover failed (the target never took focus): back to the stop focus stayed on, not a browse view
        // with the cursor out of sight.
        if (!focused && stop == transition.stop) stop = transition.from
        focusTransition = null
    }

    // When library copies arrive and promote "Open in Library" into the primary slot, keep focus cleanly anchored.
    LaunchedEffect(state.settled, copies.isNotEmpty(), state.request?.enabled) {
        if (state.settled && stop == HERO_STOP) {
            withFrameNanos { }
            focus.focus(PRIMARY_ACTION_KEY)
        }
    }

    val density = LocalDensity.current
    // Plebz: the library status line's measured height, which the hero words stand clear of.
    var statusLineHeight by remember { mutableStateOf(0.dp) }
    val backdropPx = with(density) { LocalWindowSize.current.value.width.roundToPx() }
    val backdropUrl = state.item.backdropFor(backdropPx) ?: state.item.backdropUrl
    val platformScroll = LocalBringIntoViewSpec.current
    val backward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) FocusDirection.Left else FocusDirection.Right

    PlebzHidePlace(true)
    BoxWithConstraints(modifier.fillMaxSize().testTag("plebz.catalogDetail")) {
        val side = dimens.screenPadding
        val browseTop = (maxHeight * BROWSE_TOP_SHARE).coerceIn(230.dp, 286.dp)
        val lowerHeight = (maxHeight - browseTop).coerceAtLeast(180.dp)

        // 1. Backdrop: full-bleed sharp at rest -> feathered top-end corner box (68% x 72%) while browsing.
        NavigationBackdrop(Modifier.fillMaxSize()) {
            PlebzCatalogBackdrop(backdropUrl) { browseProgress }
        }

        // Plebz: the library status line sits above the action row; the hero words stand clear of it too.
        val statusRoom = if (libraryStatusShows(state.library) && statusLineHeight > 0.dp) statusLineHeight + STATUS_LINE_GAP else 0.dp

        // 2. Non-focusable Hero text block + Bottom-right Fact Card (visible when parked).
        if (browseProgress < 0.99f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = false }
                    .graphicsLayer {
                        alpha = (1f - browseProgress).coerceIn(0f, 1f)
                        translationY = -browseProgress * 18.dp.toPx()
                    },
            ) {
                PlebzCatalogParkedHeroWords(
                    state = state,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(
                            start = side,
                            end = side,
                            top = TOP_CLEARANCE,
                            bottom = ACTION_BOTTOM_INSET + ACTION_HEIGHT + HERO_WORDS_ABOVE_ACTIONS + statusRoom,
                        )
                        .fillMaxWidth(HERO_WIDTH_SHARE),
                )
            }
        }

        // 3. Non-focusable Browse Spotlight header (fades in above the pinned row while browsing).
        if (browseProgress > 0.01f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(browseTop)
                    .focusProperties { canFocus = false }
                    .graphicsLayer { alpha = browseProgress.coerceIn(0f, 1f) },
            ) {
                PlebzCatalogBrowseHeader(
                    state = state,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = side, end = side, top = TOP_CLEARANCE, bottom = 10.dp)
                        .fillMaxWidth(BROWSE_HEADER_WIDTH_SHARE),
                )
            }
        }

        // 4. Action row (item 0) + lower sections in clipped LazyColumn starting at browseTop.
        CompositionLocalProvider(LocalBringIntoViewSpec provides StaysPut) {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(top = (browseTop - LIST_TOP_RING_PAD).coerceAtLeast(0.dp))
                    .layoutProbe("catalogDetail.page", reportsFocus = false),
                state = list,
                contentPadding = PaddingValues(
                    top = LIST_TOP_RING_PAD,
                    bottom = (lowerHeight - 64.dp).coerceAtLeast(0.dp),
                ),
            ) {
                item(key = HERO_STOP) {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(lowerHeight)
                                .graphicsLayer { alpha = (1f - browseProgress).coerceIn(0f, 1f) }
                                .focusProperties {
                                    onEnter = { if (stop != HERO_STOP) cancelFocusChange() }
                                }
                                .focusGroup()
                                .onFocusChanged { if (it.hasFocus) stop = HERO_STOP },
                        ) {
                            if (state.settled) {
                                Column(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = side, end = side, bottom = ACTION_BOTTOM_INSET),
                                    verticalArrangement = Arrangement.spacedBy(STATUS_LINE_GAP),
                                ) {
                                    PlebzCatalogLibraryStatusLine(
                                        state.library,
                                        Modifier.onSizeChanged { statusLineHeight = with(density) { it.height.toDp() } },
                                    )
                                    PlebzCatalogActionRow(
                                        state = state,
                                        copies = copies,
                                        focus = focus,
                                        requesterFor = requesterFor,
                                        intents = intents,
                                        onOpenInfo = { infoSheetOpen = true },
                                        up = { focus.focus(HOME_KEY) },
                                        down = if (firstSectionKey != null) {
                                            { moveToSection(firstSectionKey) }
                                        } else {
                                            { cancelFocusChange() }
                                        },
                                    )
                                }
                                if (hasSectionsBelow) {
                                    Icon(
                                        PlebzGlyphs.ChevronDown,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 12.dp)
                                            .size(20.dp)
                                            .alpha(0.52f),
                                        tint = PlezyColors.Text,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!state.settled) return@LazyColumn

                fun Modifier.sectionExit(upSection: String?, downSection: String?): Modifier =
                    focusProperties {
                        onExit = {
                            when {
                                requestedFocusDirection == FocusDirection.Up -> {
                                    if (upSection != null) moveToSection(upSection) else cancelFocusChange()
                                }
                                requestedFocusDirection == FocusDirection.Down -> {
                                    if (downSection != null) moveToSection(downSection) else cancelFocusChange()
                                }
                                requestedFocusDirection == backward -> cancelFocusChange()
                            }
                        }
                    }.focusGroup()

                if (copies.isNotEmpty()) {
                    val prev = prevSectionOf("copies")
                    val next = nextSectionOf("copies")
                    val copyPosterPx = with(density) { 48.dp.roundToPx() }
                    val copyPosterUrl = state.item.posterFor(copyPosterPx) ?: state.item.posterUrl
                    item(key = "copies") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                            PlebzCatalogCopiesRow(
                                copies = copies,
                                posterUrl = copyPosterUrl,
                                focus = focus,
                                requesterFor = requesterFor,
                                inset = side,
                                onOpenCopy = intents.openCopy,
                                modifier = Modifier
                                    .padding(bottom = SECTION_GAP)
                                    .onFocusChanged { if (it.hasFocus) stop = "copies" }
                                    .sectionExit(prev, next),
                            )
                        }
                    }
                }

                if (state.cast.isNotEmpty()) {
                    val prev = prevSectionOf("cast")
                    val next = nextSectionOf("cast")
                    item(key = "cast") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                            PlebzCatalogCastRow(
                                title = state.castTitle,
                                cast = state.cast,
                                personRoute = state::personRoute,
                                focus = focus,
                                requesterFor = requesterFor,
                                inset = side,
                                onOpenPerson = intents.openPerson,
                                modifier = Modifier
                                    .padding(bottom = SECTION_GAP)
                                    .onFocusChanged { if (it.hasFocus) stop = "cast" }
                                    .sectionExit(prev, next),
                            )
                        }
                    }
                }

                if (state.relations.isNotEmpty()) {
                    val prev = prevSectionOf("relations")
                    val next = nextSectionOf("relations")
                    item(key = "relations") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                            PlebzCatalogRelationsRow(
                                relations = state.relations,
                                focus = focus,
                                requesterFor = requesterFor,
                                inset = side,
                                onOpenItem = intents.openItem,
                                modifier = Modifier
                                    .padding(bottom = SECTION_GAP)
                                    .onFocusChanged { if (it.hasFocus) stop = "relations" }
                                    .sectionExit(prev, next),
                            )
                        }
                    }
                }

                if (state.related.isNotEmpty()) {
                    val prev = prevSectionOf("related")
                    val next = nextSectionOf("related")
                    item(key = "related") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll) {
                            PlebzCatalogRelatedRow(
                                items = state.related,
                                focus = focus,
                                requesterFor = requesterFor,
                                onOpenItem = intents.openItem,
                                modifier = Modifier
                                    .padding(bottom = SECTION_GAP)
                                    .onFocusChanged { if (it.hasFocus) stop = "related" }
                                    .sectionExit(prev, next),
                            )
                        }
                    }
                }
            }
        }

        // 5. Top-left Home button (reachable via UP from action row when parked).
        PlebzCatalogHomeButton(
            onClick = { intents.goHome?.invoke() ?: intents.back?.invoke() },
            canFocus = !browsing,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = side, top = 16.dp)
                .rememberFocus(focus, HOME_KEY, requesterFor(HOME_KEY))
                .focusProperties {
                    onExit = {
                        when (requestedFocusDirection) {
                            FocusDirection.Down -> {
                                if (!focus.focus(PRIMARY_ACTION_KEY)) cancelFocusChange()
                            }
                            FocusDirection.Up, FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                            else -> Unit
                        }
                    }
                },
        )
    }

    if (infoSheetOpen) {
        PlebzCatalogInfoSheet(
            state = state,
            intents = intents,
            onDismiss = { infoSheetOpen = false },
        )
    }

    RestoreFocus(
        focus,
        ready = state.settled,
        fallback = PRIMARY_ACTION_KEY,
    )
}

@Composable
private fun PlebzCatalogBackdrop(url: String?, cornerProgress: () -> Float) {
    val ground = PlezyColors.Background
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxSize().layoutProbe("catalogDetail.backdrop", reportsFocus = false)) {
        if (!url.isNullOrBlank()) {
            val p = cornerProgress().coerceIn(0f, 1f)
            val widthFraction = 1f - p * (1f - CORNER_WIDTH)
            val heightFraction = 1f - p * (1f - CORNER_HEIGHT)
            RemoteImage(
                Artwork.fixed(url),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(widthFraction)
                    .fillMaxHeight(heightFraction)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (p > 0.01f) {
                            val across = arrayOf(
                                0f to Color.Black.copy(alpha = 1f - p),
                                0.35f to Color.Black,
                            )
                            drawRect(
                                if (rtl) Brush.horizontalGradient(*across, startX = size.width, endX = 0f)
                                else Brush.horizontalGradient(*across),
                                blendMode = BlendMode.DstIn,
                            )
                            drawRect(
                                Brush.verticalGradient(
                                    0f to Color.Black,
                                    0.55f to Color.Black,
                                    1f to Color.Black.copy(alpha = 1f - p),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
                contentScale = ContentScale.Crop,
            )
        }
        val fade = rememberPlebzDetailFade(ground, rtl)
        Box(
            Modifier.fillMaxSize().drawBehind {
                // Plebz: the picture fades out in a curve from the bottom start corner, so the words stand on the plain
                // ground there, light or dark, and runs down to the foot at the end side; no black band at the top, as nothing stands on the picture's top (the
                // user's call 2026-12-17). A prepared picture of it (PlebzPreparedImage): drawn live, the screen-sized
                // gradient cost a TV box some 25 ms on every frame of a walk through the episodes.
                drawPrepared(fade.of(this))
            },
        )
    }
}

@Composable
private fun PlebzCatalogHomeButton(
    onClick: () -> Unit,
    canFocus: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(ACTION_HEIGHT)
            .focusProperties { this.canFocus = canFocus }
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = T.common.home }
            .testTag("plebz.catalogDetail.home")
            .layoutProbe("catalogDetail.home"),
        shape = CircleShape,
        color = colors.background.copy(alpha = 0.7f),
        contentColor = colors.text.copy(alpha = 0.88f),
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.BARE,
    ) {
        Icon(PlebzGlyphs.House, contentDescription = null, Modifier.size(ACTION_GLYPH_ICON))
    }
}

@Composable
private fun PlebzCatalogParkedHeroWords(
    state: CatalogDetailUiState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.layoutProbe("catalogDetail.info", reportsFocus = false),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        PlebzCatalogTitle(state, compact = false)
        if (!state.settled) return@Column
        state.tagline?.let { tagline ->
            Spacer(Modifier.height(6.dp))
            Text(
                tagline,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.5.sp,
                    fontStyle = FontStyle.Italic,
                ).contentDirection(),
                color = PlezyColors.Text.copy(alpha = 0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        PlebzCatalogFactsRow(state, friends = state.plebzFriends)
        PlebzCatalogStatusStrip(state.item)
        state.overview?.let { overview ->
            Spacer(Modifier.height(12.dp))
            Text(
                overview,
                Modifier
                    .widthIn(max = SUMMARY_MAX_WIDTH)
                    .layoutProbe("catalogDetail.overview", reportsFocus = false),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 1.48.em,
                ).contentDirection(),
                color = PlezyColors.Text.copy(alpha = 0.78f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlebzCatalogBrowseHeader(
    state: CatalogDetailUiState,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().testTag("plebz.catalogDetail.browseHeader")) {
        PlebzCatalogTitle(state, compact = true)
        Spacer(Modifier.height(6.dp))
        PlebzCatalogFactsRow(state)
        state.overview?.let { overview ->
            Spacer(Modifier.height(7.dp))
            Text(
                overview,
                Modifier.widthIn(max = SUMMARY_MAX_WIDTH),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 1.44.em,
                ).contentDirection(),
                color = PlezyColors.Text.copy(alpha = 0.78f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlebzCatalogTitle(state: CatalogDetailUiState, compact: Boolean) {
    val titleStyle = if (compact) {
        MaterialTheme.typography.headlineMedium.copy(
            fontSize = 27.sp,
            lineHeight = 1.08.em,
            letterSpacing = (-0.025).em,
            fontWeight = FontWeight.Bold,
        )
    } else {
        MaterialTheme.typography.displaySmall.copy(
            fontSize = 36.sp,
            lineHeight = 1.06.em,
            letterSpacing = (-0.028).em,
            fontWeight = FontWeight.Bold,
        )
    }.contentDirection()
    val name = @Composable {
        Text(
            state.title,
            Modifier.layoutProbe("catalogDetail.title"),
            style = titleStyle,
            color = PlezyColors.Text,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    // Plebz: TMDB's logo where the catalog had none (Seerr never has one).
    val logo = plebzCatalogLogo(state.item.logoUrl, remember(state.item) { TmdbSubject.forCatalog(state.item) })
    if (logo == null) {
        name()
    } else {
        val boxWidth = if (compact) COMPACT_LOGO_WIDTH else HERO_LOGO_WIDTH
        val boxHeight = if (compact) COMPACT_LOGO_HEIGHT else HERO_LOGO_HEIGHT
        RemoteImage(
            logo,
            contentDescription = state.title,
            modifier = Modifier
                .widthIn(max = boxWidth)
                .fillMaxWidth()
                .height(boxHeight)
                .layoutProbe("catalogDetail.logo"),
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            error = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) { name() } },
            logo = LogoRecolour.TITLE,
        )
    }
}

/** Variant A editorial metadata row: Year · Runtime · ★ Rating · hairline certification badge · max 3 muted genres. */
@Composable
private fun PlebzCatalogFactsRow(
    state: CatalogDetailUiState,
    // Plebz 2.x's: the friends who watched it close the row; the genres give way to them.
    friends: List<PlebzFriendWatch> = emptyList(),
) {
    val item = state.item
    val ink = PlezyColors.Text
    val colors = LocalPlezyColors.current
    val style = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    )
    val primaryParts = listOfNotNull(
        item.year?.toString(),
        item.runtimeMinutes?.let { formatDurationTextual(it.minutes) },
    )
    // Plebz: the mean of every score, the trackers' included (Plebz 2.x's "Bewertungen zusammenfassen"), as on a library
    // title's page; the info sheet keeps them side by side.
    val ratingScore = plebzAverageScore(withCommunityRatings(state.ratings, state.communityRatings), item.rating)?.let { score ->
        val tenths = (score * 10).roundToLong()
        "${tenths / 10}.${abs(tenths % 10)}"
    }
    val cert = item.certification?.trim()?.takeIf { it.isNotEmpty() }
    val genres = item.genres
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.take(MAX_HERO_GENRES)
        ?.joinToString(" · ")
        ?.takeIf { it.isNotEmpty() }

    if (primaryParts.isEmpty() && ratingScore == null && cert == null && genres == null && friends.isEmpty()) return

    var hasPreceding = false
    Row(
        Modifier.fillMaxWidth().layoutProbe("catalogDetail.infoLine"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        @Composable
        fun dotIfNeeded() {
            if (hasPreceding) {
                Text("·", style = style, color = ink.copy(alpha = 0.35f), maxLines = 1, softWrap = false)
            }
            hasPreceding = true
        }

        primaryParts.forEach { part ->
            dotIfNeeded()
            Text(part, style = style, color = ink.copy(alpha = 0.94f), maxLines = 1, softWrap = false)
        }
        if (ratingScore != null) {
            dotIfNeeded()
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("★", style = style.copy(fontSize = 11.5.sp), color = LocalPlebzSignalAccent.current, maxLines = 1, softWrap = false)
                Text(ratingScore, style = style, color = ink.copy(alpha = 0.94f), maxLines = 1, softWrap = false)
            }
        }
        if (cert != null) {
            dotIfNeeded()
            Box(
                Modifier
                    .border(0.85.dp, ink.copy(alpha = 0.26f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    cert,
                    style = style.copy(fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = ink.copy(alpha = 0.82f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (genres != null) {
            dotIfNeeded()
            Text(
                genres,
                Modifier.weight(1f, fill = false),
                style = style.copy(fontWeight = FontWeight.Normal),
                color = ink.copy(alpha = 0.58f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (friends.isNotEmpty()) {
            if (hasPreceding) Spacer(Modifier.width(9.dp))
            PlebzFriendsSummary(friends, style, color = ink.copy(alpha = 0.90f))
        }
    }
}

/** Calm editorial Row 2 strip for Seerr availability / seasons / air status (mirrors Variant A technical specs). */
@Composable
private fun PlebzCatalogStatusStrip(item: CatalogItem) {
    val ink = PlezyColors.Text
    val colors = LocalPlezyColors.current
    val parts = buildList<Pair<String, Boolean>> {
        item.serverState?.availability?.let { avail ->
            val highlight = avail == CatalogAvailability.AVAILABLE || avail == CatalogAvailability.PARTIALLY_AVAILABLE
            avail.label(is4k = false)?.let { add(it to highlight) }
        }
        item.serverState?.availability4k?.let { avail4k ->
            if (avail4k == CatalogAvailability.AVAILABLE || avail4k == CatalogAvailability.PARTIALLY_AVAILABLE) {
                avail4k.label(is4k = true)?.let { add(it to true) }
            }
        }
        val availSeasons = item.serverState?.availableSeasons
        val totalSeasons = item.serverState?.totalSeasons
        if (availSeasons != null && totalSeasons != null) {
            add(T.explore.badge.seasonsAvailable(availSeasons.toString(), totalSeasons.toString()) to false)
        }
        item.airStatus?.let { add(it.label to false) }
        item.episodeCount?.let { add(T.explore.episodeCount(it) to false) }
    }
    if (parts.isEmpty()) return
    val style = MaterialTheme.typography.bodySmall.copy(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { index, (text, accent) ->
            if (index > 0) {
                Text("·", style = style, color = ink.copy(alpha = 0.28f), maxLines = 1, softWrap = false)
            }
            Text(
                text,
                style = style.copy(fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium),
                color = if (accent) com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current else ink.copy(alpha = 0.66f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Status line above the action row while checking or when not found in libraries (hidden once copies exist). */
@Composable
private fun PlebzCatalogLibraryStatusLine(section: CatalogLibrarySection, modifier: Modifier = Modifier) {
    val muted = PlezyColors.Text.copy(alpha = 0.72f)
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium)
    when (section) {
        CatalogLibrarySection.Checking -> Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlebzLoader(Modifier.size(13.dp), color = muted)
            Text(T.explore.checkingLibrary, style = style, color = muted, maxLines = 1)
        }
        CatalogLibrarySection.NotInLibrary -> Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PlezyIcons.Info, contentDescription = null, Modifier.size(15.dp), tint = muted)
            Text(T.explore.notInLibrary, style = style, color = muted, maxLines = 1)
        }
        is CatalogLibrarySection.Unchecked -> Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PlezyIcons.CloudOff, contentDescription = null, Modifier.size(15.dp), tint = muted)
            Text(section.text, style = style, color = muted, maxLines = 1)
        }
        CatalogLibrarySection.SaidByStatus, is CatalogLibrarySection.Copies -> Unit
    }
}

private enum class CatalogPrimaryKind { OPEN_COPY, REQUEST, WATCHLIST, TRAILER, INFO }

@Composable
private fun PlebzCatalogActionRow(
    state: CatalogDetailUiState,
    copies: List<CatalogLibraryCopy>,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    intents: CatalogDetailIntents,
    onOpenInfo: () -> Unit,
    up: (FocusEnterExitScope.() -> Unit)?,
    down: (FocusEnterExitScope.() -> Unit)?,
) {
    val bestCopy = copies.firstOrNull()
    val request = state.request
    val watchlist = state.watchlist

    val primaryKind = when {
        bestCopy != null -> CatalogPrimaryKind.OPEN_COPY
        request?.enabled == true -> CatalogPrimaryKind.REQUEST
        watchlist != null -> CatalogPrimaryKind.WATCHLIST
        state.hasTrailer -> CatalogPrimaryKind.TRAILER
        else -> CatalogPrimaryKind.INFO
    }

    val secondarySlots = buildList<@Composable (CatalogConnectedSlot) -> Unit> {
        if (watchlist != null && primaryKind != CatalogPrimaryKind.WATCHLIST) {
            add { slot ->
                PlebzCatalogConnectedButton(
                    icon = if (watchlist.onWatchlist == true) PlezyIcons.Bookmark else PlezyIcons.BookmarkBorder,
                    label = watchlist.label,
                    slot = slot,
                    selected = watchlist.onWatchlist == true,
                    busy = watchlist.busy,
                    onClick = intents.toggleWatchlist,
                    modifier = Modifier
                        .rememberFocus(focus, "catalog:watchlist", requesterFor("catalog:watchlist"))
                        .layoutProbe("catalogDetail.watchlist"),
                )
            }
        }
        if (request != null && request.enabled && primaryKind != CatalogPrimaryKind.REQUEST) {
            add { slot ->
                PlebzCatalogConnectedButton(
                    icon = PlezyIcons.Add,
                    label = request.label,
                    slot = slot,
                    onClick = intents.request,
                    modifier = Modifier
                        .rememberFocus(focus, "catalog:request", requesterFor("catalog:request"))
                        .layoutProbe("catalogDetail.request"),
                )
            }
        }
        if (state.hasTrailer && primaryKind != CatalogPrimaryKind.TRAILER) {
            add { slot ->
                PlebzCatalogConnectedButton(
                    icon = PlezyIcons.Trailer,
                    label = T.explore.detail.watchTrailer,
                    slot = slot,
                    onClick = intents.playTrailer,
                    modifier = Modifier
                        .rememberFocus(focus, "catalog:trailer", requesterFor("catalog:trailer"))
                        .layoutProbe("catalogDetail.trailer"),
                )
            }
        }
        if (primaryKind != CatalogPrimaryKind.INFO) {
            add { slot ->
                PlebzCatalogConnectedButton(
                    icon = PlebzGlyphs.InfoCircle,
                    label = T.discover.overview,
                    slot = slot,
                    onClick = onOpenInfo,
                    modifier = Modifier
                        .overlayOpener()
                        .rememberFocus(focus, "catalog:info", requesterFor("catalog:info"))
                        .testTag("plebz.catalogDetail.info")
                        .layoutProbe("catalogDetail.infoButton"),
                )
            }
        }
    }

    Row(
        Modifier
            .layoutProbe("catalogDetail.actions", reportsFocus = false)
            // Plebz: Left off the row's start opens the navigation island (the user's call 2026-12-17).
            .tvRow(toNavigation = false, up = up, down = down, start = LocalPlebzPlaces.current?.openNavigation) { focus.focus(PRIMARY_ACTION_KEY) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (primaryKind) {
            CatalogPrimaryKind.OPEN_COPY -> {
                val copy = bestCopy!!
                PlebzCatalogPrimaryButton(
                    icon = PlebzGlyphs.PlayFill,
                    label = compactCopyButtonLabel(copy),
                    onClick = { intents.openCopy(copy) },
                    modifier = Modifier
                        .rememberFocus(focus, PRIMARY_ACTION_KEY, requesterFor(PRIMARY_ACTION_KEY))
                        .testTag("plebz.catalogDetail.openCopy")
                        .layoutProbe("catalogDetail.openCopy"),
                )
            }
            CatalogPrimaryKind.REQUEST -> {
                PlebzCatalogPrimaryButton(
                    icon = PlezyIcons.Add,
                    label = request!!.label,
                    onClick = intents.request,
                    modifier = Modifier
                        .rememberFocus(focus, PRIMARY_ACTION_KEY, requesterFor(PRIMARY_ACTION_KEY))
                        .testTag("plebz.catalogDetail.request")
                        .layoutProbe("catalogDetail.request"),
                )
            }
            CatalogPrimaryKind.WATCHLIST -> {
                val wl = watchlist!!
                PlebzCatalogPrimaryButton(
                    icon = if (wl.onWatchlist == true) PlezyIcons.Bookmark else PlezyIcons.BookmarkBorder,
                    label = wl.label,
                    busy = wl.busy,
                    onClick = intents.toggleWatchlist,
                    modifier = Modifier
                        .rememberFocus(focus, PRIMARY_ACTION_KEY, requesterFor(PRIMARY_ACTION_KEY))
                        .testTag("plebz.catalogDetail.watchlist")
                        .layoutProbe("catalogDetail.watchlist"),
                )
            }
            CatalogPrimaryKind.TRAILER -> {
                PlebzCatalogPrimaryButton(
                    icon = PlezyIcons.Trailer,
                    label = T.explore.detail.watchTrailer,
                    onClick = intents.playTrailer,
                    modifier = Modifier
                        .rememberFocus(focus, PRIMARY_ACTION_KEY, requesterFor(PRIMARY_ACTION_KEY))
                        .testTag("plebz.catalogDetail.trailer")
                        .layoutProbe("catalogDetail.trailer"),
                )
            }
            CatalogPrimaryKind.INFO -> {
                PlebzCatalogPrimaryButton(
                    icon = PlebzGlyphs.InfoCircle,
                    label = T.discover.overview,
                    onClick = onOpenInfo,
                    modifier = Modifier
                        .overlayOpener()
                        .rememberFocus(focus, PRIMARY_ACTION_KEY, requesterFor(PRIMARY_ACTION_KEY))
                        .testTag("plebz.catalogDetail.info")
                        .layoutProbe("catalogDetail.infoButton"),
                )
            }
        }

        // Plebz: the glyphs bare beside it, a pill's width apart.
        if (secondarySlots.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                secondarySlots.forEachIndexed { index, slotContent ->
                    val slot = when {
                        secondarySlots.size == 1 -> CatalogConnectedSlot.SINGLE
                        index == 0 -> CatalogConnectedSlot.START
                        index == secondarySlots.lastIndex -> CatalogConnectedSlot.END
                        else -> CatalogConnectedSlot.MIDDLE
                    }
                    slotContent(slot)
                }
            }
        }

        // Blocked Seerr status (Requested / Processing / Available / Blocklisted) as a calm non-focusable badge.
        if (request != null && !request.enabled) {
            val colors = LocalPlezyColors.current
            val icon = when (request.blocked) {
                SeerrBlock.AVAILABLE, SeerrBlock.PARTIALLY_AVAILABLE -> PlezyIcons.CheckCircle
                SeerrBlock.PROCESSING, SeerrBlock.REQUESTED -> PlezyIcons.Schedule
                SeerrBlock.BLOCKLISTED -> PlezyIcons.Block
                null -> PlezyIcons.Add
            }
            val accentTint = request.blocked == SeerrBlock.AVAILABLE || request.blocked == SeerrBlock.PARTIALLY_AVAILABLE
            Row(
                Modifier
                    .height(ACTION_HEIGHT)
                    .clip(CircleShape)
                    .background(colors.surface.copy(alpha = 0.78f))
                    .border(1.dp, if (accentTint) com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current.copy(alpha = 0.45f) else colors.outline, CircleShape)
                    .padding(horizontal = 14.dp)
                    .layoutProbe("catalogDetail.request", reportsFocus = false),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    Modifier.size(16.dp),
                    tint = if (accentTint) com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current else colors.text.copy(alpha = 0.80f),
                )
                Text(
                    request.label,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = if (accentTint) colors.text else colors.text.copy(alpha = 0.80f),
                    maxLines = 1,
                )
            }
        }
    }
}

private enum class CatalogConnectedSlot { SINGLE, START, MIDDLE, END }

// Plebz: every glyph a circle (bare, the focus a round pill), whatever its place in the row.
@Suppress("UNUSED_PARAMETER")
private fun catalogConnectedShape(slot: CatalogConnectedSlot): androidx.compose.ui.graphics.Shape = CircleShape

@Composable
private fun PlebzCatalogPrimaryButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = LocalPlezyColors.current
    // Plebz: Monochrom (design audit 2026-12-17, B2): the place tone at rest, the focus pill on focus, no extra ring.
    Box(Modifier.padding(3.dp)) {
        PlezySurface(
            onClick = onClick,
            modifier = modifier
                .height(ACTION_HEIGHT)
                .widthIn(max = 320.dp)
                .onFocusChanged { focused = it.isFocused },
            shape = CircleShape,
            color = colors.place,
            contentColor = colors.text,
            contentAlignment = Alignment.Center,
            grows = false,
            hitTarget = true,
            look = PlebzButtonLook.EDGE,
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 17.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (busy) {
                    PlebzLoader(Modifier.size(16.dp), color = LocalContentColor.current)
                } else {
                    Icon(icon, contentDescription = null, Modifier.size(18.dp))
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Keeps the primary library-jump pill concise (e.g. "Filme - 4K" or "Filme · 1080p") without codec/bitrate noise. */
private fun compactCopyButtonLabel(copy: CatalogLibraryCopy): String {
    val title = copy.title.trim().takeIf { it.isNotEmpty() } ?: T.explore.detail.openInLibrary
    val rawQuality = copy.subtitle?.substringBefore("•")?.substringBefore("(")?.trim().orEmpty()
    val resolution = rawQuality.split(' ').firstOrNull {
        it.equals("4K", ignoreCase = true) ||
            it.equals("2160p", ignoreCase = true) ||
            it.equals("1080p", ignoreCase = true) ||
            it.equals("720p", ignoreCase = true)
    }
    return if (resolution != null && !title.contains(resolution, ignoreCase = true)) {
        "$title · $resolution"
    } else {
        title
    }
}

@Composable
private fun PlebzCatalogConnectedButton(
    icon: ImageVector,
    label: String,
    slot: CatalogConnectedSlot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    busy: Boolean = false,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = catalogConnectedShape(slot)
    // Plebz: bare on the page as Plebz 2.x's under glass (the user's call 2026-12-17): no ground nor ring at rest, the
    // focus a round pill; on (watched, on the watchlist) in the signal accent.
    val signal = LocalPlebzSignalAccent.current
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(width = ACTION_CONN_WIDTH, height = ACTION_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        shape = shape,
        color = Color.Transparent,
        contentColor = if (selected) signal else colors.text.copy(alpha = 0.88f),
        selected = if (selected) true else null,
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.BARE,
    ) {
        if (busy) {
            PlebzLoader(Modifier.size(16.dp), color = LocalContentColor.current)
        } else {
            Icon(icon, contentDescription = null, Modifier.size(ACTION_GLYPH_ICON))
        }
    }
}

/**
 * Owned library copies row ("In diesen Mediatheken") as sleek M3E horizontal media cards:
 * mini poster thumbnail on the left, clean Library Title + Variant-A quality specs (without codec/container clutter)
 * + Server name in the middle, and subtle server mark on the right.
 */
@Composable
private fun PlebzCatalogCopiesRow(
    copies: List<CatalogLibraryCopy>,
    posterUrl: String?,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    inset: androidx.compose.ui.unit.Dp,
    onOpenCopy: (CatalogLibraryCopy) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            T.explore.inTheseLibraries,
            Modifier.padding(horizontal = inset),
            style = sectionTitleStyle(),
            color = colors.text,
            maxLines = 1,
        )
        ScrollRow(
            contentPadding = PaddingValues(horizontal = inset),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().clipToNavigation(),
        ) {
            itemsIndexed(copies, key = { _, copy -> copy.key }) { index, copy ->
                val shape = RoundedCornerShape(16.dp)
                var focused by remember { mutableStateOf(false) }
                val specs = remember(copy.subtitle) { cleanCopyQualityLine(copy.subtitle) }
                val server = copy.item.serverName?.takeIf { it.isNotBlank() && it != copy.title }
                PlezySurface(
                    onClick = { onOpenCopy(copy) },
                    modifier = Modifier
                        .width(268.dp)
                        .height(78.dp)
                        .rememberFocus(focus, "copy/${copy.key}", requesterFor("copy/${copy.key}"))
                        .onFocusChanged { focused = it.isFocused }
                        .layoutProbe("catalogDetail.copy.$index"),
                    shape = shape,
                    color = colors.surfaceHigh.copy(alpha = 0.90f),
                    contentColor = colors.text,
                    grows = false,
                ) {
                    val ink = LocalContentColor.current
                    Row(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Plebz: under "Bilder in Graustufen" the focused picture keeps its colour, as a poster does.
                        com.edde746.plezy.ui.image.PlebzArtworkColour({ focused }) { plebzArtPlace ->
                            RemoteImage(
                                Artwork.fixed(posterUrl),
                                contentDescription = null,
                                modifier = plebzArtPlace
                                    .width(42.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                                blank = colors.surface,
                                error = {
                                    Box(
                                        Modifier.fillMaxSize().background(colors.surface),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(libraryIcon(copy.libraryKind), contentDescription = null, Modifier.size(18.dp), tint = colors.textMuted)
                                    }
                                },
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                copy.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (specs.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    specs.forEachIndexed { specIndex, token ->
                                        val highlight = !focused && (
                                            token.equals("4K", ignoreCase = true) ||
                                                token.equals("DV", ignoreCase = true) ||
                                                token.contains("HDR", ignoreCase = true)
                                            )
                                        if (specIndex > 0) {
                                            Text(
                                                "·",
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                                color = ink.copy(alpha = 0.35f),
                                                maxLines = 1,
                                            )
                                        }
                                        Text(
                                            token,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 11.sp,
                                                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = if (highlight) com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current else ink.copy(alpha = 0.78f),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                            if (server != null) {
                                Text(
                                    server,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = ink.copy(alpha = 0.56f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        BackendLogo(copy.backend, Modifier.size(18.dp), size = 18.dp, tint = ink.copy(alpha = 0.60f))
                    }
                }
            }
        }
    }
}

/** Extracts clean editorial specs (Resolution, HDR/DV, Bitrate) from a verbose library copy subtitle. */
private fun cleanCopyQualityLine(subtitle: String?): List<String> {
    if (subtitle.isNullOrBlank()) return emptyList()
    val qualityPart = subtitle.substringBefore("•").trim()
    val tokens = mutableListOf<String>()
    val beforeParen = qualityPart.substringBefore("(").trim()
    val words = beforeParen.split(Regex("\\s+")).filter { it.isNotBlank() }
    words.firstOrNull {
        it.equals("4K", ignoreCase = true) || it.equals("2160p", ignoreCase = true) ||
            it.equals("1080p", ignoreCase = true) || it.equals("720p", ignoreCase = true) ||
            it.equals("SD", ignoreCase = true)
    }?.let { tokens += it }
    words.firstOrNull {
        it.equals("DV", ignoreCase = true) || it.contains("HDR", ignoreCase = true)
    }?.let { tokens += it }
    val paren = qualityPart.substringAfter("(", "").substringBefore(")").trim()
    if (paren.isNotEmpty()) tokens += paren
    return tokens.ifEmpty { listOf(qualityPart) }
}

/**
 * Cast/Characters row as clean Material 3 Expressive bare circular portrait cards (no pill box clutter):
 * 76 dp circular portrait with crisp white focus ring on focus, centered Name + Character role below.
 */
@Composable
private fun PlebzCatalogCastRow(
    title: String,
    cast: List<CatalogCastMember>,
    personRoute: (Int) -> com.edde746.plezy.presentation.navigation.Route?,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    inset: androidx.compose.ui.unit.Dp,
    onOpenPerson: (com.edde746.plezy.presentation.navigation.Route) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            title,
            Modifier.padding(horizontal = inset),
            style = sectionTitleStyle(),
            color = colors.text,
            maxLines = 1,
        )
        ScrollRow(
            contentPadding = PaddingValues(horizontal = inset, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().clipToNavigation(),
        ) {
            itemsIndexed(cast, key = { index, m -> "$index:${m.name}:${m.secondary}" }) { index, member ->
                val route = personRoute(index)
                val interactions = remember { MutableInteractionSource() }
                val focused by interactions.collectIsFocusedAsState()
                val interactiveModifier = if (route != null) {
                    Modifier.clickable(interactionSource = interactions, indication = null, role = Role.Button) {
                        onOpenPerson(route)
                    }
                } else {
                    Modifier.focusable(interactionSource = interactions)
                }
                Column(
                    Modifier
                        .width(92.dp)
                        .layoutProbe("catalogDetail.cast.$index")
                        .rememberFocus(focus, "cast/$index", requesterFor("cast/$index"))
                        .then(interactiveModifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Plebz: the focused portrait grows a little, as a poster does (the user's call 2026-12-17).
                    val grow by animateFloatAsState(if (focused) 1.1f else 1f, tween(effectMillis(150)), label = "castGrow")
                    Box(
                        Modifier
                            .size(78.dp)
                            .graphicsLayer {
                                scaleX = grow
                                scaleY = grow
                            }
                            .border(
                                BorderStroke(if (focused) 2.5.dp else 1.dp, if (focused) colors.text else colors.outline),
                                CircleShape,
                            )
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Plebz: under "Bilder in Graustufen" the focused picture keeps its colour, as a poster does.
                        com.edde746.plezy.ui.image.PlebzArtworkColour({ focused }) { plebzArtPlace ->
                            RemoteImage(
                                Artwork.fixed(member.imageUrl),
                                contentDescription = null,
                                modifier = plebzArtPlace.fillMaxSize().clip(CircleShape),
                                contentScale = ContentScale.Crop,
                                blank = colors.surfaceHigh,
                                error = { ArtworkPlaceholder(PlaceholderKind.PERSON) },
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        member.name,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = colors.text.copy(alpha = if (focused) 1f else 0.88f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    member.secondary?.takeIf { it.isNotBlank() }?.let { role ->
                        Spacer(Modifier.height(1.dp))
                        Text(
                            role,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
                            color = if (focused) colors.text.copy(alpha = 0.78f) else colors.textMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Franchise relations row (sequels, prequels, spin-offs). */
@Composable
private fun PlebzCatalogRelationsRow(
    relations: List<CatalogRelationEntry>,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    inset: androidx.compose.ui.unit.Dp,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    val posterPx = with(LocalDensity.current) { 52.dp.roundToPx() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            T.explore.detail.relatedTitles,
            Modifier.padding(horizontal = inset),
            style = sectionTitleStyle(),
            color = colors.text,
            maxLines = 1,
        )
        ScrollRow(
            contentPadding = PaddingValues(horizontal = inset),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().clipToNavigation(),
        ) {
            itemsIndexed(relations, key = { index, r -> "$index:${r.item.identityKey}" }) { index, entry ->
                val shape = RoundedCornerShape(12.dp)
                var focused by remember { mutableStateOf(false) }
                PlezySurface(
                    onClick = { onOpenItem(entry.item) },
                    modifier = Modifier
                        .width(236.dp)
                        .height(74.dp)
                        .rememberFocus(focus, "relation/$index", requesterFor("relation/$index"))
                        .onFocusChanged { focused = it.isFocused }
                        .layoutProbe("catalogDetail.relation.$index"),
                    shape = shape,
                    color = colors.surfaceHigh,
                    contentColor = colors.text,
                    grows = false,
                ) {
                    val ink = LocalContentColor.current
                    Row(
                        Modifier
                            .fillMaxSize()
                            .then(if (!focused) Modifier.border(1.dp, colors.outline, shape) else Modifier)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RemoteImage(
                            Artwork.fixed(entry.item.posterFor(posterPx)),
                            contentDescription = null,
                            modifier = Modifier.width(38.dp).fillMaxHeight().clip(RoundedCornerShape(6.dp)),
                            contentScale = ContentScale.Crop,
                            blank = colors.surface,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                entry.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                                color = if (focused) ink.copy(alpha = 0.72f) else com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                entry.text,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                color = ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "More like this" bare poster shelf. */
@Composable
private fun PlebzCatalogRelatedRow(
    items: List<CatalogItem>,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalAppearance.current
    val density = LocalDensity.current
    val posterPx = with(density) { 180.dp.roundToPx() }
    val now = remember(items) { Clock.System.now() }
    val byId = remember(items) { items.associateBy { it.identityKey } }
    val hub = remember(items, posterPx) {
        HubUi(
            id = "catalog_related",
            title = T.discover.moreLikeThis,
            items = items.distinctBy { it.identityKey }.mapNotNull { item ->
                item.toMediaItem().toCatalogCard(now, posterPx, 0)?.copy(id = item.identityKey)
            },
            shape = CardShape.POSTER,
            icon = HubIcon.THUMB_UP,
        )
    }
    HubRow(
        hub = hub,
        appearance = appearance,
        modifier = modifier,
        cardModifier = { card ->
            val key = "related/${card.id}"
            Modifier.rememberFocus(focus, key, requesterFor(key))
        },
        onCardClick = { card -> byId[card.id]?.let(onOpenItem) },
        bareCards = true,
    )
}

/**
 * Info sheet carrying full overview, ratings, tags/spoilers, facts, crew, and outbound links.
 * Allows up to 2 lines for long titles and handles TV D-pad Up/Down scrolling cleanly across the full sheet.
 */
@Composable
internal fun PlebzCatalogInfoSheet(
    state: CatalogDetailUiState,
    intents: CatalogDetailIntents,
    onDismiss: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    val ratings = remember(state.ratings, state.communityRatings) {
        ratingChips(withCommunityRatings(state.ratings, state.communityRatings))
    }
    val scroll = rememberScrollState()
    val scrollFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var scrollDirectlyFocused by remember { mutableStateOf(false) }
    PlezySheet(
        onDismiss = onDismiss,
        label = state.title,
        initialFocus = scrollFocus,
        probe = "catalogDetail.infoSheet",
        contentTitle = true,
        header = {
            Text(
                state.title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 1.18.em,
                ).contentDirection(),
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("plebz.catalogDetail.infoSheet.title"),
            )
        },
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .focusRequester(scrollFocus)
                .onFocusChanged { scrollDirectlyFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = (scroll.viewportSize * 0.45f).coerceAtLeast(160f)
                    when {
                        event.key == Key.DirectionDown && scroll.canScrollForward -> {
                            scope.launch { scroll.animateScrollBy(step) }
                            true
                        }
                        event.key == Key.DirectionUp && scroll.canScrollBackward -> {
                            if (!scrollDirectlyFocused) scrollFocus.requestFocus()
                            scope.launch { scroll.animateScrollBy(-step) }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .padding(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            state.overview?.let { overview ->
                Text(
                    overview,
                    Modifier.testTag("plebz.catalogDetail.infoSheet.overview"),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp, lineHeight = 1.5.em),
                    color = colors.text.copy(alpha = 0.88f),
                )
            }
            state.background?.let { bg ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(T.explore.detail.background, style = sectionTitleStyle(), color = colors.text)
                    Text(
                        bg,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 1.48.em),
                        color = colors.textMuted,
                    )
                }
            }
            if (ratings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.explore.detail.ratings, style = sectionTitleStyle(), color = colors.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (chip in ratings) {
                            Badge(chip.label) {
                                val icon = chip.icon
                                if (icon != null) {
                                    RatingLogo(icon, Modifier.size(14.dp * icon.aspect.toFloat(), 14.dp))
                                } else {
                                    Icon(PlezyIcons.Star, null, Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (state.facts.isNotEmpty() || state.crew.isNotEmpty() || state.plebzFriends.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Plebz 2.x's "Geschaut", first among the facts.
                    if (state.plebzFriends.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(T.plebzHome.friendsWatchedBy, Modifier.width(120.dp), style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                            PlebzFriendsSummary(state.plebzFriends, MaterialTheme.typography.bodySmall, Modifier.weight(1f), color = colors.text)
                        }
                    }
                    for (fact in state.facts + state.crew) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                fact.label,
                                Modifier.width(120.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                            Text(
                                fact.value,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.text,
                            )
                        }
                    }
                }
            }
            state.tags?.let { tags ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.explore.detail.tags, style = sectionTitleStyle(), color = colors.text)
                    if (tags.visible.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (tag in tags.visible) Badge(tag)
                        }
                    }
                    if (tags.canRevealSpoilers) {
                        PlezyButton(
                            T.explore.detail.revealSpoilerTags,
                            intents.revealSpoilerTags,
                            icon = PlezyIcons.Visibility,
                            style = ButtonStyle.SECONDARY,
                        )
                    }
                }
            }
            val allLinks = state.watchOnLinks + state.links
            if (allLinks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.explore.detail.links, style = sectionTitleStyle(), color = colors.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (link in allLinks) {
                            PlezyButton(
                                link.label,
                                { intents.openLink(link.url) },
                                icon = PlezyIcons.OpenInNew,
                                style = ButtonStyle.SECONDARY,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val HERO_STOP = "hero"
private const val HOME_KEY = "plebz:catalogDetail:home"
private const val PRIMARY_ACTION_KEY = "plebz:catalogDetail:primary"
private const val STAGE_MS = 240
private const val BROWSE_TOP_SHARE = 0.44f
private const val HERO_WIDTH_SHARE = 0.56f
private const val BROWSE_HEADER_WIDTH_SHARE = 0.58f
private const val CORNER_WIDTH = 0.68f
private const val CORNER_HEIGHT = 0.72f
private const val MAX_HERO_GENRES = 3
private val TOP_CLEARANCE = 72.dp
private val ACTION_BOTTOM_INSET = 40.dp
private val ACTION_HEIGHT = 36.dp
private val ACTION_CONN_WIDTH = 36.dp
private val ACTION_GLYPH_ICON = 18.dp
private val HERO_WORDS_ABOVE_ACTIONS = 20.dp

// Plebz: the gap between the library status line and the action row.
private val STATUS_LINE_GAP = 10.dp

/** Plebz: whether [PlebzCatalogLibraryStatusLine] draws a line for [section]. */
private fun libraryStatusShows(section: CatalogLibrarySection): Boolean =
    section != CatalogLibrarySection.SaidByStatus && section !is CatalogLibrarySection.Copies
private val HERO_LOGO_WIDTH = 260.dp
private val HERO_LOGO_HEIGHT = 74.dp
private val COMPACT_LOGO_WIDTH = 190.dp
private val COMPACT_LOGO_HEIGHT = 48.dp
private val SUMMARY_MAX_WIDTH = 460.dp
private val LIST_TOP_RING_PAD = 12.dp
private val SECTION_GAP = 16.dp
