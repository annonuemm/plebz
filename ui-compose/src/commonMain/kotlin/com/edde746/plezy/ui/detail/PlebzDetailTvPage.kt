package com.edde746.plezy.ui.detail

import com.edde746.plezy.ui.components.PlebzButtonLook
import com.edde746.plezy.ui.components.plebzWash
import com.edde746.plezy.ui.components.PlebzLoader // Plebz: its loader in place of Material's spinners
import com.edde746.plezy.ui.focus.LocalPlebzScrollSpec
import com.edde746.plezy.ui.focus.plebzScrollToItem
import com.edde746.plezy.ui.components.plebzTmdbFilled
import com.edde746.plezy.presentation.home.PlebzFriendWatch
import androidx.compose.ui.graphics.drawscope.withTransform
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import com.edde746.plezy.ui.theme.PreparedBySize
import com.edde746.plezy.ui.theme.drawPrepared
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.format.formatDurationTextual
import com.edde746.plezy.presentation.browse.PlaceholderKind
import com.edde746.plezy.presentation.detail.CastUi
import com.edde746.plezy.presentation.detail.DetailActionsUi
import com.edde746.plezy.presentation.detail.DetailHeroUi
import com.edde746.plezy.presentation.detail.EpisodeRowUi
import com.edde746.plezy.presentation.detail.MediaDetailStore
import com.edde746.plezy.presentation.detail.MediaDetailUiState
import com.edde746.plezy.presentation.detail.PlebzDetailFacts
import com.edde746.plezy.presentation.detail.SectionLoad
import com.edde746.plezy.presentation.detail.TrackStatusUi
import com.edde746.plezy.presentation.downloads.DownloadButtonIcon
import com.edde746.plezy.presentation.downloads.DownloadButtonSpec
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.presentation.trackers.DetailWatchlistStore
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ArtworkPlaceholder
import com.edde746.plezy.ui.components.CyclingBackdrop
import com.edde746.plezy.ui.components.DownloadMark
import com.edde746.plezy.ui.components.ItemMenuEntry
import com.edde746.plezy.ui.components.ItemMenuSection
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.ScrollRow
import com.edde746.plezy.ui.components.SectionedItemMenu
import com.edde746.plezy.ui.components.sectionTitleStyle
import com.edde746.plezy.ui.components.TextSheet
import com.edde746.plezy.ui.components.menuGestures
import com.edde746.plezy.ui.components.rowCardWidth
import com.edde746.plezy.ui.components.use24HourClock
import com.edde746.plezy.ui.focus.StaysPut
import com.edde746.plezy.ui.focus.focusReach
import com.edde746.plezy.ui.focus.tvRow
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.LogoRecolour
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.menu.anchorsMenus
import com.edde746.plezy.ui.navigation.NavigationBackdrop
import com.edde746.plezy.ui.navigation.clipToNavigation
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.focus.rememberPlebzRowReturn
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import com.edde746.plezy.ui.theme.contentDirection
import com.edde746.plezy.ui.trackers.WatchlistSheet
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.focusRing
import dev.edde746.focus.overlayOpener
import dev.edde746.focus.rememberFocus
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Plebz: the TV detail page in Plebz 2.x's arrangement (for movies, shows, seasons and episodes alike):
 * - Opens parked on the full-bleed Hero stage with focus on Play/Resume (even for shows), with a bare Home glyph in the
 *   top-left corner reachable via UP from the action row.
 * - Hero block at bottom-left: Clear Logo or bold display title, Row 1 facts (year · [age] · runtime · ★ rating + muted
 *   genres), Row 2 quality (resolution · bitrate · HDR · audio), 3-line non-focusable summary, then the action row
 *   (Play/Resume pill with translucent progress wash + "Noch … · bis …" line below flush with the icon, followed by bare
 *   Cupertino glyphs: Info, Trailer, Shuffle, Download, Watched, Watchlist, More) and a subtle bottom chevron when
 *   sections lie below.
 * - Pressing DOWN into the sections below glides the rows to the lower half, morphs the backdrop into Plebz 2.x's
 *   feathered top-end corner box (68 % × 72 %), and displays the compact title + focused episode facts/title/summary
 *   above the pinned row. Pressing UP from the topmost section returns cleanly to Play and expands the Hero back.
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlebzDetailTvPage(
    state: MediaDetailUiState,
    hero: DetailHeroUi,
    focus: FocusMemory,
    intents: DetailIntents,
) {
    val dimens = LocalPlezyDimens.current
    val store = intents.store
    var stop by rememberSaveable { mutableStateOf(HERO_STOP) }
    var overviewSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Plebz: the title's Explore info for the info button, found once the page has settled.
    val catalogInfo = rememberPlebzLibraryInfo(intents.plebzInfo, state.ready)
    val catalogInfoState = catalogInfo?.state?.collectAsState()?.value?.takeIf { it.settled }
    var focusTransition by remember { mutableStateOf<PlebzFocusTransition?>(null) }
    var transitionSeq by remember { mutableIntStateOf(0) }
    val rememberedEpisodeBySeason = remember { mutableStateMapOf<Int, String>() }
    // Keep one stable FocusRequester per key across LazyColumn/LazyRow prefetch & reuse cycles so a briefly re-attached
    // deactivated node cannot overwrite FocusMemory's map with a detached FocusRequester.
    val requesters = remember(focus) { mutableMapOf<String, FocusRequester>() }
    val requesterFor: (String) -> FocusRequester = remember(requesters) {
        { key -> requesters.getOrPut(key) { FocusRequester() } }
    }

    val browsing = stop != HERO_STOP
    val browseProgress by animateFloatAsState(
        targetValue = if (browsing) 1f else 0f,
        animationSpec = tween(effectMillis(STAGE_MS)),
        label = "plebzDetailBrowse",
    )

    val list = rememberLazyListState(
        remember { LazyLayoutCacheWindow(aheadFraction = 1.0f, behindFraction = 1.0f) },
    )

    val sections = buildList {
        add(HERO_STOP)
        if (state.seasons.isNotEmpty()) add("seasons")
        if (state.episodes != null) add("episodes")
        if (state.extras.isNotEmpty()) add("extras")
        state.related.forEach { add("hub:${it.id}") }
        if (state.cast.isNotEmpty()) add("cast")
        // Plebz: no information block (studio, directors, rating) on a library title's page (the user's call 2026-12-17).
    }
    val hasSectionsBelow = sections.size > 1
    val firstSectionKey = sections.getOrNull(1)
    val episodeRows = state.episodes?.takeIf { it.load == SectionLoad.CONTENT }?.rows.orEmpty()
    val startEpisodeId = episodeRows.firstOrNull { it.id == state.initialEpisodeId }?.id ?: episodeRows.firstOrNull()?.id
    val activeEpisodeId = rememberedEpisodeBySeason[state.selectedSeason]
        ?.takeIf { id -> episodeRows.any { it.id == id } }
        ?: startEpisodeId

    fun indexOfStop(key: String): Int =
        if (key == EPISODES_STOP) sections.indexOfFirst { it == "seasons" || it == "episodes" } else sections.indexOf(key)

    fun stopForSection(sectionKey: String): String = when (sectionKey) {
        "seasons", "episodes" -> EPISODES_STOP
        else -> sectionKey
    }

    val rowReturn = rememberPlebzRowReturn()

    fun targetKeyForSection(sectionKey: String): String? = when (sectionKey) {
        HERO_STOP -> PLAY_KEY
        "seasons" -> state.seasons.getOrNull(state.selectedSeason)?.let { seasonFocusKey(it.id) }
        "episodes" -> activeEpisodeId?.let(::episodeFocusKey)
        "extras" -> rowReturn.card(sectionKey) { key -> state.extras.any { "extra/${it.id}" == key } }
            ?: state.extras.firstOrNull()?.let { "extra/${it.id}" }
        "cast" -> rowReturn.card(sectionKey) { key -> state.cast.indices.any { "cast/$it" == key } }
            ?: if (state.cast.isNotEmpty()) "cast/0" else null
        "info" -> INFO_KEY
        else -> sectionKey.takeIf { it.startsWith("hub:") }?.removePrefix("hub:")?.let { hubId ->
            val hub = state.related.firstOrNull { it.id == hubId }
            hub?.let { rowReturn.card(sectionKey) { key -> key == "seeAll:${hub.id}" || hub.items.any { "${hub.id}/${it.id}" == key } } }
                ?: hub?.items?.firstOrNull()?.let { "${hub.id}/${it.id}" }
                ?: hub?.let { "seeAll:${it.id}" }
        }
    }

    fun fallbackKeyForSection(sectionKey: String): String? = when (sectionKey) {
        "episodes" -> episodeRows.firstOrNull()?.id?.let(::episodeFocusKey)
        "seasons" -> state.seasons.firstOrNull()?.let { seasonFocusKey(it.id) }
        else -> null
    }

    fun prevSectionOf(sectionKey: String): String? {
        val idx = sections.indexOf(sectionKey)
        return if (idx > 0) sections[idx - 1] else null
    }

    fun nextSectionOf(sectionKey: String): String? {
        val idx = sections.indexOf(sectionKey)
        return if (idx >= 0 && idx + 1 < sections.size) sections[idx + 1] else null
    }

    fun Modifier.stopAt(key: String): Modifier = onFocusChanged { if (it.hasFocus) stop = key }
    fun Modifier.heroBack(): Modifier = onFocusChanged { if (it.hasFocus) store.focusEpisode(null) }

    fun FocusEnterExitScope.moveToSection(sectionKey: String) {
        // Plebz: where focus is now, for a handover that fails (the page goes back there instead of showing a stop
        // that holds no focus).
        val from = stop
        rowReturn.leave(from, focus.focusedKey)
        val targetStop = stopForSection(sectionKey)
        val sectionIndex = sections.indexOf(sectionKey)
        val targetKey = targetKeyForSection(sectionKey)
        if (targetStop == HERO_STOP) {
            store.focusEpisode(null)
        }
        if (sectionIndex < 0 || targetKey == null) {
            cancelFocusChange()
            return
        }
        val visible = list.layoutInfo.visibleItemsInfo.any { it.index == sectionIndex }
        if (visible) {
            stop = targetStop
            if (focus.focus(targetKey)) {
                focusTransition = null
                return
            }
        }
        stop = targetStop
        transitionSeq += 1
        focusTransition = PlebzFocusTransition(
            from = from,
            stop = targetStop,
            sectionIndex = sectionIndex,
            key = targetKey,
            fallbackKey = fallbackKeyForSection(sectionKey),
            seq = transitionSeq,
        )
        cancelFocusChange()
    }

    val returnToHero: FocusEnterExitScope.() -> Unit = {
        moveToSection(HERO_STOP)
    }

    val platformScroll = LocalBringIntoViewSpec.current
    val section: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalBringIntoViewSpec provides platformScroll, content = content)
    }
    val held: @Composable (@Composable () -> Unit) -> Unit = { content ->
        section { PlebzHeld(state.ready, content) }
    }

    var laidOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        laidOut = true
    }

    // Single scroll & focus-handoff coordinator: owns every scroll of `list` so focus transitions never collide with
    // `animateScrollToItem` via MutatorMutex cancellation, and hands focus over the moment the target section enters view.
    val scrollSpec = LocalPlebzScrollSpec.current
    LaunchedEffect(stop, focusTransition) {
        val transition = focusTransition
        val targetStop = transition?.stop ?: stop
        val stopIndex = indexOfStop(targetStop).coerceAtLeast(0)
        val alreadyAtStop = list.firstVisibleItemIndex == stopIndex && list.firstVisibleItemScrollOffset == 0
        if (transition == null) {
            if (!alreadyAtStop) {
                list.plebzScrollToItem(stopIndex, 0, scrollSpec)
            }
            return@LaunchedEffect
        }
        val scrollJob = if (!alreadyAtStop) {
            launch { list.plebzScrollToItem(stopIndex, 0, scrollSpec) }
        } else {
            null
        }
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
            focused = focus.focus(transition.key) ||
                (transition.fallbackKey != null && focus.focus(transition.fallbackKey))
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = dimens.screenPadding
        val browseTop = (maxHeight * BROWSE_TOP_SHARE).coerceIn(230.dp, 286.dp)
        val lowerHeight = (maxHeight - browseTop).coerceAtLeast(180.dp)

        // 1. Backdrop: full-bleed sharp at rest -> feathered top-end corner box (68 % x 72 %) while browsing.
        NavigationBackdrop(Modifier.fillMaxSize()) {
            PlebzDetailBackdrop(hero) { browseProgress }
        }

        // 2. Non-focusable Hero text block (visible when parked; fades out cleanly when browsing rows).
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
                PlebzParkedHeroWords(
                    hero = hero,
                    friends = state.plebzFriends,
                    tracks = state.tracks,
                    loadError = state.loadError,
                    onRetry = store::retry,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(
                            start = side,
                            end = side,
                            top = TOP_CLEARANCE,
                            bottom = ACTION_BOTTOM_INSET + PLAY_HEIGHT + HERO_WORDS_ABOVE_ACTIONS,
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
                PlebzBrowseHeader(
                    hero = hero,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = side, end = side, top = TOP_CLEARANCE, bottom = 10.dp)
                        .fillMaxWidth(BROWSE_HEADER_WIDTH_SHARE),
                )
            }
        }

        val backward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) {
            FocusDirection.Left
        } else {
            FocusDirection.Right
        }

        // 4. Action row (item 0) + sections below in a clipped LazyColumn starting at browseTop.
        // Because the LazyColumn begins at browseTop (minus a small focus-ring allowance), scrolled-off rows are
        // clipped cleanly beneath the corner backdrop and browse header, while every active section rests at y = browseTop.
        CompositionLocalProvider(LocalBringIntoViewSpec provides StaysPut) {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(top = (browseTop - LIST_TOP_RING_PAD).coerceAtLeast(0.dp))
                    .layoutProbe("detail.page", reportsFocus = false),
                state = list,
                contentPadding = PaddingValues(
                    top = LIST_TOP_RING_PAD,
                    bottom = (lowerHeight - 64.dp).coerceAtLeast(0.dp),
                ),
            ) {
                item(key = HERO_STOP) {
                    section {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(lowerHeight)
                                .graphicsLayer { alpha = (1f - browseProgress).coerceIn(0f, 1f) }
                                .focusProperties {
                                    onEnter = { if (stop != HERO_STOP) cancelFocusChange() }
                                }
                                .focusGroup()
                                .stopAt(HERO_STOP)
                                .heroBack(),
                        ) {
                            PlebzHeld(state.actionsReady) {
                                Box(Modifier.fillMaxSize()) {
                                    Column(
                                        Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = side, end = side, bottom = ACTION_BOTTOM_INSET),
                                    ) {
                                        PlebzDetailActionRow(
                                            state = state,
                                            hero = hero,
                                            focus = focus,
                                            requesterFor = requesterFor,
                                            intents = intents,
                                            onOpenInfo = { overviewSheetOpen = true },
                                            hasCatalogInfo = catalogInfoState != null,
                                            up = { focus.focus(HOME_KEY) },
                                            down = if (firstSectionKey != null && state.ready) {
                                                { moveToSection(firstSectionKey) }
                                            } else {
                                                { cancelFocusChange() }
                                            },
                                        )
                                    }
                                    // Hanging resume line below Play, taking no height from the hero above.
                                    val remainingMs = state.actions.resumeRemainingMs
                                    if (state.actions.resume && remainingMs != null) {
                                        PlebzResumeLine(
                                            remainingMs = remainingMs,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(
                                                    start = side + PLAY_ICON_LEADING_INSET,
                                                    bottom = ACTION_BOTTOM_INSET - RESUME_LINE_DROP,
                                                ),
                                        )
                                    }
                                    if (hasSectionsBelow && state.ready) {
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
                }

                if (!state.ready && !laidOut) return@LazyColumn

                fun Modifier.sectionExit(
                    upSection: String?,
                    downSection: String?,
                    clampBackward: Boolean,
                    asGroup: Boolean,
                ): Modifier {
                    val exited = focusProperties {
                        onExit = {
                            when {
                                requestedFocusDirection == FocusDirection.Up -> {
                                    if (upSection != null) moveToSection(upSection) else cancelFocusChange()
                                }
                                requestedFocusDirection == FocusDirection.Down -> {
                                    if (downSection != null) moveToSection(downSection) else cancelFocusChange()
                                }
                                clampBackward && requestedFocusDirection == backward -> cancelFocusChange()
                            }
                        }
                    }
                    return if (asGroup) exited.focusGroup() else exited
                }

                if (state.seasons.isNotEmpty()) {
                    val afterSeasons = nextSectionOf("seasons")
                    val afterEpisodes = nextSectionOf("episodes")
                    item(key = "seasons") {
                        held {
                            SeasonChips(
                                state = state,
                                focus = focus,
                                onSelect = store::selectSeason,
                                onMenu = intents.openSeasonMenu,
                                inset = side,
                                modifier = Modifier
                                    .padding(bottom = 10.dp)
                                    .stopAt(EPISODES_STOP)
                                    .heroBack(),
                                up = returnToHero,
                                down = {
                                    if (afterSeasons == "episodes") {
                                        when (state.episodes?.load) {
                                            SectionLoad.CONTENT -> {
                                                if (activeEpisodeId != null) {
                                                    moveToSection("episodes")
                                                } else if (afterEpisodes != null) {
                                                    moveToSection(afterEpisodes)
                                                } else {
                                                    cancelFocusChange()
                                                }
                                            }
                                            SectionLoad.LOADING -> cancelFocusChange()
                                            SectionLoad.ERROR -> Unit // Allow D-pad DOWN to reach the Retry button.
                                            SectionLoad.EMPTY, null -> {
                                                if (afterEpisodes != null) {
                                                    moveToSection(afterEpisodes)
                                                } else {
                                                    cancelFocusChange()
                                                }
                                            }
                                        }
                                    } else if (afterSeasons != null) {
                                        moveToSection(afterSeasons)
                                    } else {
                                        cancelFocusChange()
                                    }
                                },
                                toNavigation = false,
                                compact = true,
                                requesterFor = requesterFor,
                            )
                        }
                    }
                }

                if (state.episodes != null) {
                    val beforeEpisodes = prevSectionOf("episodes")
                    val afterEpisodes = nextSectionOf("episodes")
                    item(key = "episodes") {
                        held {
                            PlebzTvEpisodes(
                                state = state,
                                focus = focus,
                                requesterFor = requesterFor,
                                intents = intents,
                                activeId = activeEpisodeId,
                                onEpisodeFocused = { episodeId ->
                                    rememberedEpisodeBySeason[state.selectedSeason] = episodeId
                                    intents.store.focusEpisode(episodeId)
                                },
                                up = {
                                    if (beforeEpisodes != null) moveToSection(beforeEpisodes) else returnToHero()
                                },
                                down = {
                                    if (afterEpisodes != null) moveToSection(afterEpisodes) else cancelFocusChange()
                                },
                                modifier = Modifier
                                    .padding(bottom = dimens.sectionSpacing)
                                    .stopAt(EPISODES_STOP),
                            )
                        }
                    }
                }

                val sectionGap = Modifier.padding(bottom = dimens.sectionSpacing).heroBack()

                if (state.extras.isNotEmpty()) {
                    item(key = "extras") {
                        held {
                            ExtrasShelf(
                                state.extras,
                                focus,
                                intents,
                                sectionGap
                                    .sectionExit(prevSectionOf("extras"), nextSectionOf("extras"), clampBackward = true, asGroup = true)
                                    .stopAt("extras"),
                                requesterFor = requesterFor,
                            )
                        }
                    }
                }

                items(state.related, key = { "hub:${it.id}" }) { hub ->
                    val hubKey = "hub:${hub.id}"
                    held {
                        RelatedHub(
                            hub,
                            state.actions.more,
                            focus,
                            intents,
                            sectionGap
                                .sectionExit(prevSectionOf(hubKey), nextSectionOf(hubKey), clampBackward = true, asGroup = true)
                                .stopAt(hubKey),
                            requesterFor = requesterFor,
                        )
                    }
                }

                if (state.cast.isNotEmpty()) {
                    item(key = "cast") {
                        held {
                            PlebzTvCastRow(
                                state.cast,
                                focus,
                                requesterFor,
                                intents,
                                side,
                                sectionGap
                                    .sectionExit(prevSectionOf("cast"), nextSectionOf("cast"), clampBackward = true, asGroup = true)
                                    .stopAt("cast"),
                            )
                        }
                    }
                }

                if (PLEBZ_SHOW_INFO && state.info.isNotEmpty()) {
                    item(key = "info") {
                        held {
                            Information(
                                state.info,
                                Modifier
                                    .padding(horizontal = side)
                                    .rememberFocus(focus, INFO_KEY, requesterFor(INFO_KEY))
                                    .then(sectionGap)
                                    .sectionExit(prevSectionOf("info"), downSection = null, clampBackward = false, asGroup = false)
                                    .stopAt("info"),
                            )
                        }
                    }
                }
            }
        }

        // 5. Top-left bare Home button (focusable when parked on Hero; UP from action row lands here, DOWN returns to Play).
        PlebzDetailHomeButton(
            onClick = intents.goHome,
            focus = focus,
            requester = requesterFor(HOME_KEY),
            canFocus = !browsing,
            onFocused = {
                stop = HERO_STOP
                store.focusEpisode(null)
            },
            onDown = returnToHero,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = side, top = HOME_TOP_INSET),
        )
    }

    val overviewText = hero.summary
    if (overviewSheetOpen) {
        // Plebz: Explore's info sheet where the title has an Explore entry, the page's own overview first (the server's,
        // in the user's language); else the overview alone.
        if (catalogInfoState != null && catalogInfo != null) {
            val shown = catalogInfoState.copy(title = hero.title, overview = overviewText?.takeIf { it.isNotBlank() } ?: catalogInfoState.overview)
            com.edde746.plezy.ui.catalog.PlebzCatalogInfoSheet(shown, catalogInfo.intents) { overviewSheetOpen = false }
        } else if (!overviewText.isNullOrBlank()) {
            TextSheet(hero.title, overviewText, "detail.overview") { overviewSheetOpen = false }
        }
    }
}

/**
 * Dual-stage backdrop: full-screen sharp picture while parked (`browseProgress == 0f`), morphing smoothly into Plebz 2.x's
 * feathered top-end corner box (`68 % × 72 %`) while browsing rows below (`browseProgress == 1f`).
 */
@Composable
private fun PlebzDetailBackdrop(hero: DetailHeroUi, browseProgress: () -> Float) {
    val ground = PlezyColors.Background
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val p = browseProgress().coerceIn(0f, 1f)
    val widthFraction = 1f - (1f - CORNER_WIDTH) * p
    val heightFraction = 1f - (1f - CORNER_HEIGHT) * p

    Box(Modifier.fillMaxSize().layoutProbe("detail.backdrop", reportsFocus = false)) {
        CyclingBackdrop(
            hero.title,
            hero.backdrops,
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(widthFraction)
                .fillMaxHeight(heightFraction)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (p > 0.01f) {
                        val edge = Color.Black.copy(alpha = 1f - p)
                        val across = arrayOf(0f to edge, 0.35f to Color.Black)
                        drawRect(
                            if (rtl) Brush.horizontalGradient(*across, startX = size.width, endX = 0f) else Brush.horizontalGradient(*across),
                            blendMode = BlendMode.DstIn,
                        )
                        drawRect(
                            Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black, 1f to edge),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                },
            fallback = hero.poster,
            fill = Color.Transparent,
        ) { artwork, layer, onResult ->
            RemoteImage(artwork, contentDescription = null, modifier = layer, contentScale = ContentScale.Crop, onResult = onResult)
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

/** Plebz: [plebzDetailFade] prepared once per size ([PreparedBySize]), for the detail pages' backdrops. */
@Composable
internal fun rememberPlebzDetailFade(ground: Color, rtl: Boolean): PreparedBySize =
    remember(ground, rtl) { PreparedBySize { plebzDetailFade(ground, rtl) } }

/**
 * Plebz: a detail page's picture veiled by [ground] in a curve: an ellipse of the ground from the bottom start corner
 * ([PLEBZ_DETAIL_VEIL] there, the picture still showing through),
 * reaching far across at the foot (behind the words) and only a little at the top, so the edge sweeps rather than
 * standing straight (the user's call 2026-12-17).
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.plebzDetailFade(ground: Color, rtl: Boolean) {
    val centre = androidx.compose.ui.geometry.Offset(if (rtl) size.width else 0f, size.height)
    val across = size.width * 0.78f
    val up = size.height * 1.45f
    // Plebz: even in the corner the picture still shows through a little, a veil rather than the bare ground (the
    // user's call 2026-12-18); the words over it stay readable.
    val brush = Brush.radialGradient(
        0f to ground.copy(alpha = PLEBZ_DETAIL_VEIL),
        0.5f to ground.copy(alpha = PLEBZ_DETAIL_VEIL * 0.94f),
        0.75f to ground.copy(alpha = 0.46f),
        0.9f to ground.copy(alpha = 0.13f),
        1f to ground.copy(alpha = 0f),
        center = centre,
        radius = across,
    )
    withTransform({ scale(1f, up / across, pivot = centre) }) {
        drawRect(brush, topLeft = androidx.compose.ui.geometry.Offset(centre.x - across, centre.y - across), size = androidx.compose.ui.geometry.Size(across * 2, across * 2))
    }
}

/** Plebz: how much of the ground lies over a detail page's picture in its bottom start corner. */
internal const val PLEBZ_DETAIL_VEIL = 0.8f

/** Top-left floating Home pill, turning crisp white with dark ink on focus. */
@Composable
private fun PlebzDetailHomeButton(
    onClick: () -> Unit,
    focus: FocusMemory,
    requester: FocusRequester,
    canFocus: Boolean,
    onFocused: () -> Unit,
    onDown: FocusEnterExitScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(ACTION_GLYPH_SIZE)
            .rememberFocus(focus, HOME_KEY, requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .focusProperties {
                this.canFocus = canFocus
                up = FocusRequester.Cancel
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
                onExit = {
                    if (requestedFocusDirection == FocusDirection.Down) onDown()
                }
            }
            .testTag("plebz.detail.home")
            .layoutProbe("plebz.detail.home")
            .semantics { contentDescription = TopLevelDestination.HOME.label },
        shape = CircleShape,
        color = colors.background.copy(alpha = 0.7f),
        contentColor = PlezyColors.Text.copy(alpha = 0.90f),
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.BARE,
    ) {
        Icon(PlebzGlyphs.House, contentDescription = null, Modifier.size(ACTION_GLYPH_ICON))
    }
}

/** Parked Hero words: Clear Logo or bold display title, Row 1 editorial facts + genres, Row 2 editorial specs, 3-line summary. */
@Composable
private fun PlebzParkedHeroWords(
    hero: DetailHeroUi,
    friends: List<PlebzFriendWatch>,
    tracks: TrackStatusUi?,
    loadError: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.layoutProbe("detail.info", reportsFocus = false),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        PlebzHeroTitle(hero, compact = false)
        Spacer(Modifier.height(10.dp))
        PlebzFactsRow(hero, includeQualityInline = false, includeGenres = true, friends = friends)
        val quality = plebzResolvedQuality(hero, tracks)
        if (quality.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            PlebzQualityRow(
                quality = quality,
                modifier = Modifier.testTag("plebz.detail.quality"),
            )
        }
        hero.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Spacer(Modifier.height(12.dp))
            Text(
                summary,
                Modifier
                    .widthIn(max = SUMMARY_MAX_WIDTH)
                    .layoutProbe("detail.overview", reportsFocus = false),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 1.48.em,
                ).contentDirection(),
                color = PlezyColors.Text.copy(alpha = 0.78f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        loadError?.let {
            Spacer(Modifier.height(12.dp))
            DetailsFailed(it, onRetry, centred = false, Modifier.widthIn(max = SUMMARY_MAX_WIDTH))
        }
    }
}

/** Compact header above the pinned row while browsing episodes, extras, related hubs, cast, or information. */
@Composable
private fun PlebzBrowseHeader(
    hero: DetailHeroUi,
    modifier: Modifier = Modifier,
) {
    val fade = effectMillis(HEADER_FADE_MS)
    AnimatedContent(
        targetState = hero,
        modifier = modifier.testTag("plebz.detail.browseHeader"),
        transitionSpec = { fadeIn(tween(fade)) togetherWith fadeOut(tween(fade)) },
        contentKey = { "${it.title}|${it.episodeTitle}|${it.plebzFacts?.episodeCode}" },
        label = "plebzDetailBrowseHeader",
    ) { shown ->
        val isEpisode = shown.episodeTitle != null
        Column(Modifier.fillMaxWidth()) {
            PlebzHeroTitle(shown, compact = true)
            Spacer(Modifier.height(6.dp))
            PlebzFactsRow(shown, includeQualityInline = isEpisode, includeGenres = !isEpisode)
            shown.episodeTitle?.takeIf { it.isNotBlank() }?.let { epTitle ->
                Spacer(Modifier.height(7.dp))
                Text(
                    epTitle,
                    Modifier.testTag("plebz.detail.episodeTitle"),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                    ).contentDirection(),
                    color = PlezyColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            shown.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                Spacer(Modifier.height(if (isEpisode) 4.dp else 7.dp))
                Text(
                    summary,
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
}

/** Clear Logo (260x74 parked / 190x48 browsing) or bold display title, anchored to BottomStart. */
@Composable
private fun PlebzHeroTitle(hero: DetailHeroUi, compact: Boolean) {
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
            hero.title,
            Modifier.layoutProbe("detail.title"),
            style = titleStyle,
            color = PlezyColors.Text,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    // Plebz: TMDB's logo where the server had none.
    val logo = hero.plebzTmdbFilled().logo
    if (logo == null) {
        name()
    } else {
        val boxWidth = if (compact) COMPACT_LOGO_WIDTH else HERO_LOGO_WIDTH
        val boxHeight = if (compact) COMPACT_LOGO_HEIGHT else HERO_LOGO_HEIGHT
        RemoteImage(
            logo,
            contentDescription = hero.title,
            modifier = Modifier
                .widthIn(max = boxWidth)
                .fillMaxWidth()
                .height(boxHeight)
                .layoutProbe("detail.logo"),
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            error = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) { name() } },
            logo = LogoRecolour.TITLE,
        )
    }
}

/**
 * Editorial Row 1 facts (Variant A): episode code / year · runtime · edition · ★ rating (accent star, clean white
 * score) · delicate hairline age badge · muted genres (up to 3) or inline episode specs.
 */
@Composable
private fun PlebzFactsRow(
    hero: DetailHeroUi,
    includeQualityInline: Boolean,
    includeGenres: Boolean,
    // Plebz 2.x's: the friends who watched it close the first row, no line of their own; the genres give way to them.
    friends: List<PlebzFriendWatch> = emptyList(),
) {
    val ink = PlezyColors.Text
    val colors = LocalPlezyColors.current
    val facts = hero.plebzFacts
    val style = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    )
    val friendsStyle = style.copy(fontWeight = FontWeight.SemiBold)
    if (facts == null) {
        val fallback = (hero.metadata + listOfNotNull(hero.edition)).joinToString(FACT_SEP)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (fallback.isNotEmpty()) {
                Text(
                    fallback,
                    Modifier.weight(1f, fill = false).layoutProbe("detail.infoLine"),
                    style = style,
                    color = ink.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PlebzFriendsSummary(friends, friendsStyle, color = ink.copy(alpha = 0.90f))
        }
        return
    }
    val primaryParts = listOfNotNull(facts.episodeCode, facts.yearOrDate, facts.runtime, facts.edition)
    val ratingScore = facts.ratingText?.trim()?.removePrefix("★")?.trim()?.takeIf { it.isNotEmpty() }
    val contentRating = facts.contentRating?.takeIf { it.isNotBlank() }
    val inlineQuality = if (includeQualityInline) {
        facts.qualityParts.filterNot { it.contains("Mbps") || it.contains("kbps") || it.contains("Mb/s") || it.contains("kb/s") }
    } else {
        emptyList()
    }
    val genres = if (includeGenres) {
        hero.genres.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_HERO_GENRES).joinToString(FACT_SEP).takeIf { it.isNotEmpty() }
    } else {
        null
    }
    if (primaryParts.isEmpty() && ratingScore == null && contentRating == null && inlineQuality.isEmpty() && genres == null && friends.isEmpty()) return

    var hasPreceding = false
    Row(
        Modifier.fillMaxWidth().layoutProbe("detail.infoLine"),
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
            Text(
                part,
                style = style,
                color = ink.copy(alpha = 0.94f),
                maxLines = 1,
                softWrap = false,
            )
        }
        if (ratingScore != null) {
            dotIfNeeded()
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "★",
                    style = style.copy(fontSize = 11.5.sp),
                    // Plebz: Monochrom's star: the text colour, the coloured symbols' accent with M1b.
                    color = LocalPlebzSignalAccent.current,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    ratingScore,
                    style = style,
                    color = ink.copy(alpha = 0.94f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (contentRating != null) {
            dotIfNeeded()
            Box(
                Modifier
                    .border(0.85.dp, ink.copy(alpha = 0.26f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    contentRating,
                    style = style.copy(fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = ink.copy(alpha = 0.82f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (inlineQuality.isNotEmpty()) {
            dotIfNeeded()
            PlebzQualityRow(quality = inlineQuality)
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
            PlebzFriendsSummary(friends, friendsStyle, color = ink.copy(alpha = 0.90f))
        }
    }
}

/** Editorial Row 2 technical specs: calm typography without boxes; HDR/DV highlighted in signal accent. */
@Composable
private fun PlebzQualityRow(
    quality: List<String>,
    modifier: Modifier = Modifier,
) {
    val ink = PlezyColors.Text
    val colors = LocalPlezyColors.current
    val style = MaterialTheme.typography.bodySmall.copy(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        quality.forEachIndexed { index, raw ->
            val part = raw.replace(" · ", " ")
            val isHdr = part.contains("HDR", ignoreCase = true) ||
                part.contains("Dolby Vision", ignoreCase = true) ||
                part.equals("DV", ignoreCase = true)
            val isHiRes = part.equals("4K", ignoreCase = true) ||
                part.equals("2160p", ignoreCase = true) ||
                part.equals("UHD", ignoreCase = true)
            if (index > 0) {
                Text(
                    if (isHdr && index == 1) "/" else "·",
                    style = style,
                    color = ink.copy(alpha = 0.28f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Text(
                part,
                style = style.copy(fontWeight = if (isHdr || isHiRes) FontWeight.SemiBold else FontWeight.Medium),
                color = when {
                    isHdr -> com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current
                    isHiRes -> ink.copy(alpha = 0.90f)
                    index == 0 -> ink.copy(alpha = 0.72f)
                    else -> ink.copy(alpha = 0.56f)
                },
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun plebzResolvedQuality(hero: DetailHeroUi, tracks: TrackStatusUi?): List<String> {
    val fromFacts = hero.plebzFacts?.qualityParts.orEmpty()
    if (fromFacts.isNotEmpty()) return fromFacts
    if (tracks != null) {
        return buildList {
            // Omit video codec tokens like HEVC/H.264/AV1 when falling back to TrackStatusUi.
            tracks.video.filterNot { it.uppercase() in VIDEO_CODECS }.forEach(::add)
            tracks.audioDetail?.takeIf { it.isNotBlank() }?.let(::add)
        }
    }
    return hero.qualityLabels
}

private val VIDEO_CODECS = setOf("HEVC", "H.265", "H.264", "AVC", "AV1", "VP9", "MPEG4", "MPEG2", "VC1")

/**
 * Clean Material 3 Expressive action row:
 * - Split-Play button (Play pill with subtle signal-accent bottom progress strip + joined Versions chevron
 *   when multiple versions/qualities exist).
 * - Connected M3E neutral button group for Info, Trailer, Shuffle, Download, Watched, Watchlist and More: neutral smoke
 *   at rest with subtle accent icon/border when toggled active, turning crisp white with dark ink and squircle corners
 *   on focus.
 */
@Composable
private fun PlebzDetailActionRow(
    state: MediaDetailUiState,
    hero: DetailHeroUi,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    intents: DetailIntents,
    onOpenInfo: () -> Unit,
    hasCatalogInfo: Boolean = false,
    up: (androidx.compose.ui.focus.FocusEnterExitScope.() -> Unit)?,
    down: (androidx.compose.ui.focus.FocusEnterExitScope.() -> Unit)?,
) {
    val actions = state.actions
    val offered = offeredActions(state, intents)
    val hasInfo = !hero.summary.isNullOrBlank() || hasCatalogInfo
    val secondarySlots = buildList<@Composable (ConnectedSlot) -> Unit> {
        // Plebz: Fassungen first, right beside Play (the user's call 2026-12-20): where else the title is, and what plays.
        if (actions.hasVersionMenu || state.plebzCopies.isNotEmpty()) {
            add { slot ->
                PlebzFassungenButton(state, intents, slot, Modifier.rememberFocus(focus, "versions", requesterFor("versions")))
            }
        }
        if (hasInfo) {
            add { slot ->
                PlebzConnectedActionButton(
                    icon = PlebzGlyphs.InfoCircle,
                    label = T.discover.overview,
                    slot = slot,
                    onClick = onOpenInfo,
                    modifier = Modifier
                        .overlayOpener()
                        .rememberFocus(focus, INFO_BUTTON_KEY, requesterFor(INFO_BUTTON_KEY))
                        .testTag("plebz.detail.info")
                        .layoutProbe("plebz.detail.info"),
                )
            }
        }
        for (action in offered) {
            add { slot ->
                val actionKey = "action/${action.name}"
                PlebzActionGlyph(action, state, intents, slot, Modifier.rememberFocus(focus, actionKey, requesterFor(actionKey)))
            }
        }
        if (actions.more) {
            add { slot ->
                PlebzConnectedActionButton(
                    icon = PlebzGlyphs.EllipsisVertical,
                    label = T.common.options,
                    slot = slot,
                    onClick = { intents.openMenu(actions.onRow(offered)) },
                    modifier = Modifier
                        .overlayOpener()
                        .anchorsMenus()
                        .rememberFocus(focus, "more", requesterFor("more"))
                        .layoutProbe("detail.more"),
                )
            }
        }
    }

    Row(
        Modifier
            .layoutProbe("detail.actions", reportsFocus = false)
            // Plebz: Left off the row's start opens the navigation island (the user's call 2026-12-17).
            .tvRow(toNavigation = false, up = up, down = down, start = LocalPlebzPlaces.current?.openNavigation) { focus.focus(PLAY_KEY) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // M3 Expressive Split-Play Button (joined with Versions chevron when present).
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlebzPlayButton(
                actions = actions,
                store = intents.store,
                // Plebz: the versions moved into the Fassungen button among the glyphs.
                splitTrailing = false,
                modifier = Modifier.rememberFocus(focus, PLAY_KEY, requesterFor(PLAY_KEY)),
            )
        }

        // Plebz: the glyphs bare beside it, a pill's width apart.
        if (secondarySlots.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                secondarySlots.forEachIndexed { index, content ->
                    val slot = when {
                        secondarySlots.size == 1 -> ConnectedSlot.SINGLE
                        index == 0 -> ConnectedSlot.START
                        index == secondarySlots.lastIndex -> ConnectedSlot.END
                        else -> ConnectedSlot.MIDDLE
                    }
                    content(slot)
                }
            }
        }
    }
}

private enum class ConnectedSlot { SINGLE, START, MIDDLE, END }

// Plebz: every glyph a circle (bare, the focus a round pill), whatever its place in the row.
@Suppress("UNUSED_PARAMETER")
private fun connectedShape(slot: ConnectedSlot): androidx.compose.ui.graphics.Shape = CircleShape

/**
 * Monochrom Play/Resume button, the watched part a wash inside it when resuming ([plebzWash]). Keeps its shape stable on focus. Joins with [PlebzVersionsButton] when [splitTrailing] is true.
 */
@Composable
private fun PlebzPlayButton(
    actions: DetailActionsUi,
    store: MediaDetailStore,
    splitTrailing: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    val verb = if (actions.resume) T.common.resume else T.common.play
    val label = if (!actions.playLabel.isNullOrBlank()) "$verb ${actions.playLabel}" else verb
    val icon = if (actions.resume) PlebzGlyphs.PlayPause else PlebzGlyphs.PlayFill
    val progress = actions.resumeProgress?.takeIf { actions.resume && it > 0.0 }?.toFloat()?.coerceIn(0f, 1f)
    var focused by remember { mutableStateOf(false) }
    val signal = LocalPlebzSignalAccent.current

    val shape = if (splitTrailing) {
        RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    } else {
        CircleShape
    }

    PlezySurface(
        onClick = store::play,
        onLongClick = if (actions.resume) store::playFromStart else null,
        onLongClickLabel = if (actions.resume) T.mediaMenu.playFromBeginning else null,
        modifier = modifier
            .height(PLAY_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .testTag("plebz.detail.play")
            .layoutProbe("detail.play"),
        shape = shape,
        // Plebz: Monochrom (design audit 2026-12-17, B2): white means focus, so at rest the place tone, no extra ring.
        color = colors.place,
        contentColor = colors.text,
        contentAlignment = Alignment.Center,
        // Plebz: it keeps its size on focus: grown, it reached into the versions button beside it.
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.EDGE,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .plebzWash(progress, LocalContentColor.current),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.padding(start = PLAY_ICON_LEADING_INSET, end = 17.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, Modifier.size(18.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.1).sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** "Noch 6 Min · bis 10:08" (or English equivalent) ticking each minute below the Play pill. */
@Composable
private fun PlebzResumeLine(remainingMs: Long, modifier: Modifier = Modifier) {
    if (remainingMs <= 0L) return
    val use24 = use24HourClock()
    var now by remember { mutableLongStateOf(Clock.System.now().epochSeconds) }
    LaunchedEffect(Unit) {
        while (true) {
            val millis = Clock.System.now().toEpochMilliseconds()
            delay(MINUTE_MILLIS - millis % MINUTE_MILLIS)
            now = Clock.System.now().epochSeconds
        }
    }
    val remainingText = formatDurationTextual(remainingMs)
    val endsText = clockTime(now + remainingMs / 1000L, use24)
    val line = if (T.locale.startsWith("de")) {
        "Noch $remainingText · bis $endsText"
    } else {
        "$remainingText left · ends $endsText"
    }
    Text(
        line,
        modifier.testTag("plebz.detail.resumeLine"),
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        ),
        color = PlezyColors.Text.copy(alpha = 0.76f),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun PlebzConnectedActionButton(
    icon: ImageVector,
    label: String,
    slot: ConnectedSlot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    busy: Boolean = false,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = connectedShape(slot)
    // Plebz: bare on the page as Plebz 2.x's under glass (the user's call 2026-12-17): no ground nor ring at rest, the
    // focus a round pill; on (watched, on the watchlist) in the signal accent.
    val signal = LocalPlebzSignalAccent.current
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(width = ACTION_CONN_WIDTH, height = PLAY_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        shape = shape,
        color = Color.Transparent,
        contentColor = if (selected) signal else colors.text.copy(alpha = 0.88f),
        enabled = enabled,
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
 * Plebz: the Fassungen button (the user's call 2026-12-20, Plebz 2.x's "Auch verfügbar" moved beside Play): one menu
 * for what plays. The title's library copies across libraries and servers, best quality first, the shown one checked
 * (another takes the page's place, nothing starts); this copy's versions (each plays); and the quality submenu.
 */
@Composable
private fun PlebzFassungenButton(state: MediaDetailUiState, intents: DetailIntents, slot: ConnectedSlot, modifier: Modifier = Modifier) {
    val actions = state.actions
    val store = intents.store
    var open by remember { mutableStateOf(false) }
    Box {
        PlebzConnectedActionButton(
            icon = PlebzGlyphs.Stacks,
            label = T.plebzDetail.fassungen,
            slot = slot,
            onClick = { open = true },
            modifier = modifier
                .overlayOpener()
                .anchorsMenus()
                .layoutProbe("detail.versions"),
        )
        val copies = state.plebzCopies.map { copy ->
            ItemMenuEntry(copy.title, probe = "copy.${copy.key}", selected = copy.current, contentLabel = true, detail = copy.subtitle) {
                if (!copy.current) copy.route?.let(intents.replace)
            }
        }
        val versions = actions.versions.mapIndexed { index, name ->
            ItemMenuEntry(name, selected = index == actions.version, contentLabel = true) { store.playVersion(index) }
        }
        val qualities = actions.qualities.mapIndexed { index, name ->
            ItemMenuEntry(name, selected = index == actions.quality) { store.playQuality(index) }
        }
        val quality = ItemMenuEntry(T.videoControls.qualityColumnHeader, probe = "quality", icon = PlezyIcons.Tune, children = qualities)
        SectionedItemMenu(
            expanded = open,
            onDismiss = { open = false },
            sections = if (versions.isEmpty() && copies.isEmpty()) {
                listOf(ItemMenuSection(null, qualities))
            } else {
                listOfNotNull(
                    ItemMenuSection(null, copies).takeIf { copies.isNotEmpty() },
                    ItemMenuSection(null, versions).takeIf { versions.isNotEmpty() },
                    ItemMenuSection(null, listOf(quality)).takeIf { qualities.isNotEmpty() },
                )
            },
            probe = "detail.version",
            title = T.plebzDetail.fassungen,
        )
    }
}

@Composable
private fun PlebzActionGlyph(
    action: DetailAction,
    state: MediaDetailUiState,
    intents: DetailIntents,
    slot: ConnectedSlot,
    modifier: Modifier,
) {
    val store = intents.store
    when (action) {
        DetailAction.TRAILER -> PlebzConnectedActionButton(
            icon = PlebzGlyphs.Tickets,
            label = T.tooltips.playTrailer,
            slot = slot,
            onClick = store::playTrailer,
            modifier = modifier.layoutProbe("detail.trailer"),
        )
        DetailAction.SHUFFLE -> PlebzConnectedActionButton(
            icon = PlebzGlyphs.Shuffle,
            label = T.tooltips.shufflePlay,
            slot = slot,
            onClick = store::shuffle,
            modifier = modifier.layoutProbe("detail.shuffle"),
        )
        DetailAction.DOWNLOAD -> state.download?.let { spec ->
            PlebzDownloadGlyph(spec, slot, store::pressDownload, modifier.anchorsMenus().layoutProbe("detail.download"))
        }
        DetailAction.WATCHED -> PlebzConnectedActionButton(
            icon = PlebzGlyphs.Checkmark,
            label = if (state.actions.watched) T.tooltips.markAsUnwatched else T.tooltips.markAsWatched,
            slot = slot,
            onClick = store::toggleWatched,
            modifier = modifier.layoutProbe("detail.watched"),
            selected = state.actions.watched,
        )
        DetailAction.WATCHLIST -> intents.watchlist?.let { watchlist ->
            PlebzWatchlistGlyph(watchlist, slot, modifier)
        }
    }
}

@Composable
private fun PlebzDownloadGlyph(spec: DownloadButtonSpec, slot: ConnectedSlot, onPress: () -> Unit, modifier: Modifier) {
    val colors = LocalPlezyColors.current
    val label = spec.tooltip ?: T.downloads.downloadNow
    var focused by remember { mutableStateOf(false) }
    val shape = connectedShape(slot)
    val downloaded = spec.icon == DownloadButtonIcon.DOWNLOADED
    PlezySurface(
        onClick = { if (spec.interactive) onPress() },
        modifier = modifier
            .size(width = ACTION_CONN_WIDTH, height = PLAY_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        shape = shape,
        color = Color.Transparent,
        contentColor = if (downloaded) LocalPlebzSignalAccent.current else colors.text.copy(alpha = 0.88f),
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.BARE,
    ) {
        when (spec.icon) {
            DownloadButtonIcon.SPINNER -> PlebzLoader(Modifier.size(16.dp), color = LocalContentColor.current)
            DownloadButtonIcon.PROGRESS -> DownloadMark(PlebzGlyphs.ArrowDownCircle, (spec.progress ?: 0f).coerceIn(0f, 1f), size = 20.dp)
            DownloadButtonIcon.DOWNLOADED -> Icon(PlebzGlyphs.ArrowDownCircleFill, contentDescription = null, Modifier.size(ACTION_GLYPH_ICON))
            else -> Icon(PlebzGlyphs.ArrowDownCircle, contentDescription = null, Modifier.size(ACTION_GLYPH_ICON))
        }
    }
}

@Composable
private fun PlebzWatchlistGlyph(store: DetailWatchlistStore, slot: ConnectedSlot, modifier: Modifier) {
    val ui by store.state.collectAsState()
    val state = ui ?: store.placeholder ?: return
    Box {
        PlebzConnectedActionButton(
            icon = if (state.onWatchlist == true) PlebzGlyphs.BookmarkFill else PlebzGlyphs.Bookmark,
            label = state.label,
            slot = slot,
            onClick = store::press,
            modifier = modifier.layoutProbe("detail.watchlist"),
            enabled = state.enabled,
            selected = state.onWatchlist == true,
            busy = state.busy,
        )
        WatchlistSheet(state.chooser, onPick = store::choose, onDismiss = { store.choose(null) }, probe = "detail.watchlist.option")
    }
}

/**
 * Episodes row in Plebz 2.x's style: heading "Episoden  6" (title + muted count), followed by 16:9 thumbnail cards
 * with crisp white focus ring, progress bar, and watched checkmark. Focusing any card notifies `store.focusEpisode`
 * so the top Browse Spotlight header shows that episode's facts, title and summary.
 */
@Composable
private fun PlebzTvEpisodes(
    state: MediaDetailUiState,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    intents: DetailIntents,
    activeId: String?,
    onEpisodeFocused: (String) -> Unit,
    up: (FocusEnterExitScope.() -> Unit)?,
    down: (FocusEnterExitScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val episodes = state.episodes ?: return
    val side = LocalPlezyDimens.current.screenPadding
    if (episodes.load != SectionLoad.CONTENT) {
        Column(
            modifier
                .fillMaxWidth()
                .focusProperties {
                    onExit = {
                        when (requestedFocusDirection) {
                            FocusDirection.Up -> up?.invoke(this)
                            FocusDirection.Down -> down?.invoke(this)
                            else -> Unit
                        }
                    }
                }
                .focusGroup(),
        ) {
            PlebzEpisodesHeading(count = null, side = side)
            EpisodesState(state, intents)
        }
        return
    }
    val rows = episodes.rows
    val startId = activeId ?: rows.firstOrNull { it.id == state.initialEpisodeId }?.id ?: rows.firstOrNull()?.id
    val row = rememberSaveable(state.selectedSeason, saver = LazyListState.Saver) {
        LazyListState((rows.indexOfFirst { it.id == startId } - 1).coerceAtLeast(0))
    }
    Column(modifier.fillMaxWidth()) {
        PlebzEpisodesHeading(count = rows.size, side = side)
        ScrollRow(
            Modifier
                .fillMaxWidth()
                .clipToNavigation()
                .tvRow(toNavigation = false, up = up, down = down) {
                    val targetId = activeId ?: rows.firstOrNull()?.id
                    targetId?.let { focus.focus(episodeFocusKey(it)) }
                }
                .layoutProbe("detail.episodes", reportsFocus = false),
            state = row,
            contentPadding = PaddingValues(horizontal = side, vertical = EPISODE_ROW_RING_PAD),
            horizontalArrangement = Arrangement.spacedBy(EPISODE_GAP),
        ) {
            itemsIndexed(rows, key = { _, it -> it.id }) { index, episode ->
                PlebzTvEpisodeCard(episode, index, focus, requesterFor, intents) {
                    onEpisodeFocused(episode.id)
                }
            }
            if (episodes.moreFailed || episodes.hasMore) {
                item(key = "tail") { EpisodesTail(state, intents, Modifier.width(rowCardWidth(CardShape.WIDE))) }
            }
        }
    }
}

@Composable
private fun PlebzEpisodesHeading(count: Int?, side: Dp) {
    Row(
        Modifier
            .padding(horizontal = side)
            .padding(bottom = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            T.libraries.groupings.episodes,
            style = sectionTitleStyle(),
            color = PlezyColors.Text,
            maxLines = 1,
        )
        if (count != null && count > 0) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
                color = PlezyColors.Text.copy(alpha = 0.50f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PlebzTvEpisodeCard(
    episode: EpisodeRowUi,
    index: Int,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    intents: DetailIntents,
    onFocused: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val openMenu = { intents.openEpisodeMenu(episode.id) }
    val key = episodeFocusKey(episode.id)
    Box(
        Modifier
            .width(rowCardWidth(CardShape.WIDE))
            .rememberFocus(focus, key, requesterFor(key))
            .layoutProbe("detail.episode.${episode.id}")
            .onFocusChanged { if (it.isFocused) onFocused() }
            .menuGestures(openMenu)
            .semantics(mergeDescendants = true) { contentDescription = episode.title }
            .combinedClickable(interactions, indication = null, onLongClick = openMenu) { intents.store.playEpisode(episode.id) },
    ) {
        // Plebz: under "Bilder in Graustufen" the focused picture keeps its colour, as a poster does.
        com.edde746.plezy.ui.image.PlebzArtworkColour({ focused }) { plebzArtPlace ->
            EpisodeThumbnail(
                episode.thumb,
                episode.blurThumb,
                plebzArtPlace.fillMaxWidth().focusRing(ThumbnailShape, focused),
                watched = episode.watched,
                progress = episode.progress?.toFloat(),
            )
        }
    }
}

/**
 * Cast row matching Explore Detail's clean Material 3 Expressive bare circular portrait cards:
 * 78 dp circular portrait with crisp white focus ring on focus, centered Name + Character role below.
 */
@Composable
private fun PlebzTvCastRow(
    cast: List<CastUi>,
    focus: FocusMemory,
    requesterFor: (String) -> FocusRequester,
    intents: DetailIntents,
    inset: Dp,
    modifier: Modifier,
) {
    val colors = LocalPlezyColors.current
    Column(
        modifier.fillMaxWidth().layoutProbe("detail.cast", reportsFocus = false),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            T.discover.cast,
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
            itemsIndexed(cast, key = { index, member -> "$index:${member.name}:${member.role}" }) { index, member ->
                val target = intents.store.castRoute(index)
                val key = "cast/$index"
                val interactions = remember { MutableInteractionSource() }
                val focused by interactions.collectIsFocusedAsState()
                val interactiveModifier = if (target != null) {
                    Modifier.clickable(interactionSource = interactions, indication = null, role = Role.Button) {
                        intents.navigate(target)
                    }
                } else {
                    Modifier.focusable(interactionSource = interactions)
                }
                Column(
                    Modifier
                        .width(92.dp)
                        .layoutProbe("detail.cast.$index")
                        .rememberFocus(focus, key, requesterFor(key))
                        .semantics(mergeDescendants = true) {
                            contentDescription = listOfNotNull(member.name, member.role).joinToString(", ")
                        }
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
                                member.image,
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
                        ).contentDirection(),
                        color = colors.text.copy(alpha = if (focused) 1f else 0.88f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    member.role?.takeIf { it.isNotBlank() }?.let { role ->
                        Spacer(Modifier.height(1.dp))
                        Text(
                            role,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp).contentDirection(),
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

@Composable
private fun PlebzHeld(shown: Boolean, content: @Composable () -> Unit) {
    Layout(content, if (shown) Modifier else Modifier.clearAndSetSemantics {}) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        layout(placeables.maxOfOrNull { it.width } ?: 0, placeables.maxOfOrNull { it.height } ?: 0) {
            if (shown) placeables.forEach { it.place(0, 0) }
        }
    }
}

private data class PlebzFocusTransition(
    val from: String,
    val stop: String,
    val sectionIndex: Int,
    val key: String,
    val fallbackKey: String?,
    val seq: Int,
)

private const val HERO_STOP = "hero"
private const val EPISODES_STOP = "episodes"
private const val HOME_KEY = "plebz:detail:home"
private const val INFO_BUTTON_KEY = "plebz:detail:info"
private const val INFO_KEY = "plebz:detail:infoBlock"

/** Plebz: the information block is left out (the user's call 2026-12-17); kept to bring it back in one place. */
private const val PLEBZ_SHOW_INFO = false

private const val STAGE_MS = 220
private const val HEADER_FADE_MS = 160
private const val MINUTE_MILLIS = 60_000L
private const val FACT_SEP = " · "
private const val MAX_HERO_GENRES = 3

private const val CORNER_WIDTH = 0.68f
private const val CORNER_HEIGHT = 0.72f
private const val BROWSE_TOP_SHARE = 0.50f
private const val HERO_WIDTH_SHARE = 0.60f
private const val BROWSE_HEADER_WIDTH_SHARE = 0.58f

private val TOP_CLEARANCE = 64.dp
private val HOME_TOP_INSET = 18.dp
private val LIST_TOP_RING_PAD = 8.dp
private val ACTION_BOTTOM_INSET = 72.dp
private val HERO_WORDS_ABOVE_ACTIONS = 20.dp
private val RESUME_LINE_DROP = 22.dp
private val PLAY_HEIGHT = 36.dp
private val PLAY_ICON_LEADING_INSET = 12.dp
private val ACTION_GLYPH_SIZE = 36.dp
private val ACTION_CONN_WIDTH = 36.dp
private val ACTION_GLYPH_ICON = 18.dp
private val HERO_LOGO_WIDTH = 260.dp
private val HERO_LOGO_HEIGHT = 74.dp
private val COMPACT_LOGO_WIDTH = 190.dp
private val COMPACT_LOGO_HEIGHT = 48.dp
private val SUMMARY_MAX_WIDTH = 520.dp
private val EPISODE_GAP = 16.dp
private val EPISODE_ROW_RING_PAD = 6.dp
