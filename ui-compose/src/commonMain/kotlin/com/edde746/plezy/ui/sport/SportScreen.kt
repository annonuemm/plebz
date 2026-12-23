package com.edde746.plezy.ui.sport

import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.semantics.contentDescription

import androidx.compose.ui.semantics.semantics

import com.edde746.plezy.sport.SportFormResult

import com.edde746.plezy.sport.SportLiveRow

// Plebz: the Sport destination, after Plebz 2.x's board (lib/screens/sport/) and its own design plan: the matchday bar in the page's head, a stage for the game
// that counts (the one the cursor rests on in the row below) with one button to watch it, remind of it or open it, the
// whole matchday in one row of tiles, and the table at the foot (a cup's rounds for the DFB-Pokal).

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.navigation.PlaceTop
import com.edde746.plezy.ui.navigation.statusBarOverlap
import com.edde746.plezy.ui.navigation.PlebzPageActions
import com.edde746.plezy.ui.navigation.PlebzPageAction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.edde746.plezy.iptv.stationDisplayName
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.livetv.localDay
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.presentation.sport.SportLeagueUiState
import com.edde746.plezy.presentation.sport.SportMatchSheet
import com.edde746.plezy.presentation.sport.SportStore
import com.edde746.plezy.presentation.sport.SportText
import com.edde746.plezy.sport.SportBoardRow
import com.edde746.plezy.sport.SportCrestFallback
import com.edde746.plezy.sport.SportLeague
import com.edde746.plezy.sport.SportMatch
import com.edde746.plezy.sport.SportStage
import com.edde746.plezy.sport.SportTableRow
import com.edde746.plezy.sport.SportTeam
import com.edde746.plezy.sport.clubColourFor
import com.edde746.plezy.sport.sportLeagueName
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.PLEBZ_TV_MARGIN
import com.edde746.plezy.ui.adaptive.plebzTvArrangement
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezyChip
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.use24HourClock
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.navigation.PlebzPlaceShown
import com.edde746.plezy.ui.navigation.PlebzRailEntry
import com.edde746.plezy.ui.navigation.PlebzRailSubmenu
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.drawPrepared
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.focusRing
import kotlinx.coroutines.launch

@Composable
fun SportScreen(app: AppSession, modifier: Modifier = Modifier) {
    val covered by remember(app) { app.navigator.covered(Route.Sport) }.collectAsState(false)
    SportPage(app.sport, app.sportCrests, covered, modifier) { sheet, league, clock24 ->
        SportMatchWindow(sheet, league, app.sportCrests, clock24, app, app.sport)
    }
}

/** The Sport destination's page on [store] (apart from the app, for the tests); [matchWindow] draws an open game. */
@Composable
internal fun SportPage(
    store: SportStore,
    crests: SportCrestFallback,
    covered: Boolean,
    modifier: Modifier = Modifier,
    matchWindow: @Composable (SportMatchSheet, SportLeagueUiState, Boolean) -> Unit,
) {
    val ui by store.state.collectAsState()
    val sheet by store.sheet.collectAsState()
    DisposableEffect(store) { onDispose { store.setShown(false) } }
    LaunchedEffect(covered) { store.setShown(!covered) }
    val clock24 = use24HourClock()
    val tv = LocalAppearance.current.tv && plebzTvArrangement
    var managing by remember { mutableStateOf(false) }
    var choosingMatchday by remember { mutableStateOf(false) }
    val league = ui.league
    val stageFocus = remember { FocusRequester() }

    if (tv) {
        PlebzPlaceShown(TopLevelDestination.SPORT)
        // Plebz: the leagues are Sport's card in the navigation island; managing and reloading stand at the page's top
        // right (Monochrom, design audit 2026-12-17).
        PlebzRailSubmenu(
            TopLevelDestination.SPORT,
            ui.leagues.map { entry ->
                PlebzRailEntry("league_${entry.shortcut}", sportLeagueName(entry), entry == ui.selected) { store.select(entry) }
            },
            subtitle = T.plebzNav.leagueCount(ui.leagues.size),
        )
    }

    // A phone's top-level screen lies under the status bar: the page starts below it.
    Box(modifier.fillMaxSize().padding(top = statusBarOverlap)) {
        when {
            // Plebz: the page's shape at once, never a spinner on the stage (design plan 2026-12-19).
            league.loading && league.matches.isEmpty() -> SportSkeleton(league.league, tv, if (tv) PLEBZ_TV_MARGIN else 16.dp)
            league.failed -> ErrorState(T.plebzSport.loadFailed, title = T.plebzSport.loadFailedTitle, onRetry = store::refresh)
            else -> SportBoard(
                store = store,
                league = league,
                leagues = ui.leagues,
                crests = crests,
                tv = tv,
                clock24 = clock24,
                stageFocus = stageFocus,
                onChooseMatchday = { choosingMatchday = true },
                onManage = { managing = true },
            )
        }
        if (tv && !league.failed && league.matches.isNotEmpty()) {
            // Plebz: the matchday belongs to the place, so it stands beside its chip (design 2026-12-19, A).
            val places = com.edde746.plezy.ui.navigation.LocalPlebzPlaces.current
            SportMatchdayPill(
                league,
                { choosingMatchday = true },
                store::showMatchday,
                // Plebz: Down from the pill goes back to the stage's button; nothing lies straight under it, so the
                // cursor stayed (Bugs & Fixes 1, 2026-12-19).
                Modifier.align(Alignment.TopStart).onPreviewKeyEvent { event ->
                    event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown &&
                        runCatching { stageFocus.requestFocus() }.isSuccess
                }.offset {
                    val end = places?.placeEnd ?: 0f
                    val x = if (end > 0f) end + 8.dp.toPx() else PLEBZ_TV_MARGIN.toPx()
                    IntOffset(x.toInt(), PlaceTop.roundToPx())
                },
            )
        }
        if (tv) {
            PlebzPageActions(
                listOf(
                    PlebzPageAction("manage", PlezyIcons.Tune, T.plebzSport.manageLeagues) { managing = true },
                    PlebzPageAction("refresh", PlezyIcons.Refresh, T.plebzSport.refresh) { store.refresh() },
                ),
                Modifier.align(Alignment.TopEnd).padding(end = PLEBZ_TV_MARGIN, top = PlaceTop),
            )
        }
    }
    // Entering the destination: the stage's button, what one comes here to look at.
    LaunchedEffect(tv, league.league, league.matches.isNotEmpty()) {
        if (tv && league.matches.isNotEmpty()) runCatching { stageFocus.requestFocus() }
    }

    sheet?.let { matchWindow(it, league, clock24) }
    if (choosingMatchday) SportMatchdayList(league, onPick = { store.showMatchday(it); choosingMatchday = false }, onDismiss = { choosingMatchday = false })
    if (managing) SportLeagueManagement(ui.layout, store, onDismiss = { managing = false })
}

/** The page: bar, stage, rows, table; one scrolling column, its clubs' colours behind it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SportBoard(
    store: SportStore,
    league: SportLeagueUiState,
    leagues: List<SportLeague>,
    crests: SportCrestFallback,
    tv: Boolean,
    clock24: Boolean,
    stageFocus: FocusRequester,
    onChooseMatchday: () -> Unit,
    onManage: () -> Unit,
) {
    val scroll = rememberScrollState()
    // Focus on the matchday bar or the stage shows the page from its top (Plebz 2.x): coming back up from the rows, the
    // bar would otherwise stay half under the place capsule.
    val scrollScope = androidx.compose.runtime.rememberCoroutineScope()
    val toTop = Modifier.onFocusChanged { if (it.hasFocus && scroll.value > 0) scrollScope.launch { scroll.animateScrollTo(0) } }
    val stage = league.stage
    val margin = if (tv) PLEBZ_TV_MARGIN else 16.dp
    // The cursor resting on a game of the row brings it on stage, as Home's spotlight follows its row (150 ms).
    var resting by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(resting) {
        val id = resting ?: return@LaunchedEffect
        kotlinx.coroutines.delay(STAGE_SETTLE_MILLIS)
        store.showOnStage(id)
    }
    val tileFocus = remember(league.league, league.matchday) { HashMap<Int, FocusRequester>() }
    val tileFor: (Int) -> FocusRequester = { id -> tileFocus.getOrPut(id) { FocusRequester() } }
    val rowFocus = remember(league.league) { HashMap<Int, FocusRequester>() }
    val rowFor: (Int) -> FocusRequester = { id -> rowFocus.getOrPut(id) { FocusRequester() } }
    val hasTable = league.league.hasTable && league.table.isNotEmpty()
    // Back from the row or the table goes to the stage's button first, then out of the page (design plan 2026-12-19).
    var below by remember { mutableStateOf(false) }
    com.edde746.plezy.ui.components.SystemBackHandler(enabled = tv && below) { runCatching { stageFocus.requestFocus() } }
    val ground = PlezyColors.Background
    // Plebz: a plain ground in every mode, no wash of the clubs' colours (the user's call 2026-12-17).
    Box(
        Modifier.fillMaxSize(),
    ) {
        // The stage's button taking focus as the page opens leaves it at its top, the matchday bar in view (Plebz 2.x).
        val platformScroll = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        val stayInView = remember(platformScroll) { com.edde746.plezy.ui.focus.StayInViewSpec(platformScroll) }
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides stayInView) {
        // Plebz: crests and scores fade in over the shapes that stood while the league loaded.
        val appear = remember(league.league) { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(league.league) { appear.animateTo(1f, androidx.compose.animation.core.tween(250)) }
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value }
                // Plebz: once the page has scrolled, its top under the place words fades into the ground, so what
                // scrolls up never runs into them (the place has no pill of its own, the user's call 2026-12-17).
                .drawWithContent {
                    drawContent()
                    if (!tv || scroll.value == 0) return@drawWithContent
                    val solid = 50.dp.toPx()
                    val fade = 28.dp.toPx()
                    drawRect(ground, size = androidx.compose.ui.geometry.Size(size.width, solid))
                    drawRect(
                        Brush.verticalGradient(*com.edde746.plezy.ui.components.fadeStops(ground, 0f, 1f, from = 1f), startY = solid, endY = solid + fade),
                        topLeft = Offset(0f, solid),
                        size = androidx.compose.ui.geometry.Size(size.width, fade),
                    )
                }
                .verticalScroll(scroll)
                .padding(top = if (tv) 46.dp else 8.dp, bottom = if (tv) 24.dp else 32.dp),
        ) {
            if (!tv) SportLeagueChips(leagues, league.league, store, onManage, Modifier.padding(horizontal = margin))
            // On a TV the bar stands in the page's head (SportPage).
            if (!tv) SportMatchdayBar(league, tv, onChooseMatchday, store::showMatchday, Modifier.padding(horizontal = margin).then(toTop))
            // Plebz: old results while OpenLigaDB does not answer, said quietly above them.
            league.unreachableSince?.takeIf { !league.failed }?.let { since ->
                Text(
                    T.plebzSport.unreachableSince(time = if (since > 0) SportText.time(since, clock24) else "–"),
                    Modifier.padding(horizontal = margin).padding(top = if (tv) 0.dp else 8.dp, bottom = 4.dp).layoutProbe("sport.unreachable"),
                    style = SportType.body,
                    color = PlezyColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Plebz: what follows the games (the table, a cup's rounds) stays where it is while another matchday loads,
            // so the cursor on a round keeps its place.
            val showsGames = !league.dayLoading && league.matches.isNotEmpty()
            when {
                league.dayLoading -> SportSkeletonBody(league.league, tv, margin)
                league.matches.isEmpty() -> Text(
                    T.plebzSport.noMatches,
                    Modifier.padding(horizontal = margin, vertical = 40.dp),
                    color = PlezyColors.TextMuted,
                )
                stage != null -> SportStageBlock(store, league, stage, crests, tv, clock24, stageFocus, margin, { stage.match.id.let(tileFor) }, toTop)
            }
            Column(Modifier.onFocusChanged { below = it.hasFocus }) {
            if (showsGames) {
                // Plebz: two rows, the games still to come (live ones first, as they kicked off first) over the ones
                // already played, newest first (the user's call 2026-12-20).
                val now = league.now
                val (played, coming) = league.matches.partition { it.isFinished || (now >= it.kickoff && !it.isLive(now)) }
                val table: (SportMatch) -> FocusRequester? = { match -> if (hasTable) rowFor(match.home.id) else null }
                if (coming.isNotEmpty()) {
                    SportStrip(
                        store, league, coming, T.plebzSport.rowUpcoming, newestFirst = false, crests, tv, clock24, margin, stageFocus, tileFor,
                        tableBelow = if (played.isEmpty()) table else { _ -> null },
                        probe = "sport.strip.upcoming",
                    ) { resting = it }
                }
                if (played.isNotEmpty()) {
                    SportStrip(
                        store, league, played, T.plebzSport.rowPlayed, newestFirst = true, crests, tv, clock24, margin,
                        stageFocus.takeIf { coming.isEmpty() }, tileFor, table,
                        probe = "sport.strip.played",
                    ) { resting = it }
                }
            }
            when {
                hasTable -> SportTableBlock(
                    store,
                    league,
                    crests,
                    tv,
                    margin,
                    { stage?.match?.id?.let(tileFor) },
                    rowFor,
                    onResting = { resting = it },
                    onStageShown = { scrollScope.launch { scroll.animateScrollTo(0) } },
                )
                league.league == SportLeague.DFB_POKAL && league.matchdays.isNotEmpty() -> SportRounds(league, store, tv, margin)
            }
            if (league.league == SportLeague.EUROPA_LEAGUE) {
                Text(T.plebzSport.europaLeagueLate, Modifier.padding(horizontal = margin, vertical = 12.dp), color = PlezyColors.TextMuted, style = SportType.body)
            }
            }
        }
        }
    }
}

/** A phone's or a tablet's league choice: chips, then "Ligen verwalten" and refresh. */
@Composable
private fun SportLeagueChips(leagues: List<SportLeague>, selected: SportLeague, store: SportStore, onManage: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            leagues.forEach { league ->
                PlezyChip(sportLeagueName(league), selected = league == selected, onClick = { store.select(league) })
            }
        }
        PlezyIconButton(PlezyIcons.Tune, T.plebzSport.manageLeagues, onClick = onManage)
        PlezyIconButton(PlezyIcons.Refresh, T.plebzSport.refresh, onClick = store::refresh)
    }
}

/** The league's name, then "‹ Spieltag 14 · Fr., 18. Dez. – So., 20. Dez. · aktuell ›"; the middle opens the season. */
@Composable
private fun SportMatchdayBar(league: SportLeagueUiState, tv: Boolean, onChoose: () -> Unit, onShow: (Int) -> Unit, modifier: Modifier) {
    val order = league.matchday ?: return
    val accent = LocalPlebzSignalAccent.current
    Row(modifier.fillMaxWidth().height(if (tv) 40.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
        // Plebz: no league name before the matchday: the place chip above names it (Sport › 1. Bundesliga).
        SportArrow(PlezyIcons.ChevronLeft, T.plebzSport.previousMatch, league.previousMatchday?.let { { onShow(it) } }, "sport.matchday.previous")
        PlezySurface(
            onClick = onChoose,
            modifier = Modifier.padding(horizontal = 8.dp).weight(1f, fill = false).layoutProbe("sport.matchday"),
            shape = CircleShape,
            color = Color.Transparent,
            grows = false,
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(SportText.matchdayLabel(league.league, order, league.matchdayName), style = SportType.heading, maxLines = 1)
                SportText.matchdayDates(league.matches)?.let {
                    Text(" · $it", style = SportType.heading, color = LocalContentColor.current.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (order == league.currentMatchday) {
                    Text(" · ", style = SportType.heading, color = LocalContentColor.current.copy(alpha = 0.7f))
                    Text(T.plebzSport.current, style = SportType.heading, fontWeight = FontWeight.SemiBold, color = if (LocalContentColor.current.luminance() < 0.5f) LocalContentColor.current else accent)
                }
            }
        }
        SportArrow(PlezyIcons.ChevronRight, T.plebzSport.nextOnStage, league.nextMatchday?.let { { onShow(it) } }, "sport.matchday.next")
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/**
 * On a TV, the matchday beside the place chip, as high as it and in the same ground pill: "‹ Spieltag 14 ›"; another
 * matchday than the current one names the current after it ("Spieltag 12 · aktuell 14"). The middle opens the season.
 */
@Composable
private fun SportMatchdayPill(league: SportLeagueUiState, onChoose: () -> Unit, onShow: (Int) -> Unit, modifier: Modifier) {
    val order = league.matchday ?: return
    val colors = LocalPlezyColors.current
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 14.sp)
    Row(
        modifier.height(com.edde746.plezy.ui.navigation.PlaceHeight).background(colors.background, CircleShape).padding(horizontal = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SportArrow(PlezyIcons.ChevronLeft, T.plebzSport.previousMatch, league.previousMatchday?.let { { onShow(it) } }, "sport.matchday.previous", 28.dp)
        PlezySurface(
            onClick = onChoose,
            modifier = Modifier.height(28.dp).layoutProbe("sport.matchday"),
            shape = CircleShape,
            color = Color.Transparent,
            grows = false,
            contentAlignment = Alignment.Center,
        ) {
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(SportText.matchdayLabel(league.league, order, league.matchdayName), style = style.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                val current = league.currentMatchday
                if (current != null && current != order && league.league.hasTable) {
                    Text(
                        " · ${T.plebzSport.current} $current",
                        style = style.copy(fontWeight = FontWeight.Medium),
                        color = LocalContentColor.current.copy(alpha = 0.8f),
                        maxLines = 1,
                    )
                }
            }
        }
        SportArrow(PlezyIcons.ChevronRight, T.plebzSport.nextOnStage, league.nextMatchday?.let { { onShow(it) } }, "sport.matchday.next", 28.dp)
    }
}

/** An arrow of the bar: at either end of the season it stays, dimmed and inert, so focus never falls through. */
@Composable
private fun SportArrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: (() -> Unit)?,
    probe: String,
    size: Dp = 32.dp,
) {
    PlezySurface(
        onClick = { onClick?.invoke() },
        modifier = Modifier.size(size).layoutProbe(probe).alpha(if (onClick == null) 0.35f else 1f),
        shape = CircleShape,
        color = Color.Transparent,
        grows = false,
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(18.dp))
    }
}

/** How long the cursor rests on a game of the row before it comes on stage (Home's spotlight settles alike). */
private const val STAGE_SETTLE_MILLIS = 150L

/** What the stage's button does for the game on it. */
private enum class StageAction { WATCH, REMIND, INFO, LAST_MATCHDAY }

/**
 * The stage: why and when above the clubs ("● LIVE · 2. Halbzeit · BayArena"), "Leverkusen – Frankfurt" on one line, what
 * it means ("3. gegen 6. · Halbzeit 1:0"), then one button for what fits the game now: watch it on the
 * viewer's channel, remind of its broadcast, or open it; crests and score at the right on the light of the clubs' colours.
 */
@Composable
private fun SportStageBlock(
    store: SportStore,
    league: SportLeagueUiState,
    stage: SportStage,
    crests: SportCrestFallback,
    tv: Boolean,
    clock24: Boolean,
    focus: FocusRequester,
    margin: Dp,
    tileBelow: () -> FocusRequester,
    toTop: Modifier,
) {
    val match = stage.match
    val now = league.now
    val live = match.isLive(now)
    val over = match.isFinished || (now >= match.kickoff && !live)
    val watch = league.stageWatch?.takeIf { it.matchId == match.id }
    val best = watch?.best
    val reminderKeys by store.reminderKeys.collectAsState()
    val reminderBroadcast = remember(watch, now) { if (store.offersReminders) store.stageReminderBroadcast() else null }
    val onAir = best != null && (live || best.program?.beginsAt?.let { it <= now } == true)
    // Plebz: a pause (winter, summer) brings the last matchday within one press; its games are weeks away.
    val pause = league.pause
    val lastMatchday = league.currentMatchday?.takeIf { pause != null && it > 1 }?.minus(1)
    val action = when {
        lastMatchday != null -> StageAction.LAST_MATCHDAY
        over -> StageAction.INFO
        onAir -> StageAction.WATCH
        live && watch?.searching == true -> StageAction.WATCH
        reminderBroadcast != null -> StageAction.REMIND
        else -> StageAction.INFO
    }
    val reminded = reminderBroadcast?.let(store::reminderKeyOf)?.let { it in reminderKeys } == true
    // Plebz: channels by their station's name, without the copy's tags ("Sky Bundesliga", not "… HDraw").
    val hint = when {
        pause != null -> null
        action == StageAction.WATCH && best != null -> listOfNotNull(
            T.plebzSport.onChannel(stationDisplayName(best.channel.displayName)),
            when (watch.others) {
                0 -> null
                1 -> T.plebzSport.moreChannel
                else -> T.plebzSport.moreChannels(watch.others.toString())
            },
        ).joinToString(" · ")
        watch?.searching == true -> T.plebzSport.searchingChannels
        action == StageAction.REMIND && reminderBroadcast != null -> T.plebzSport.channelShows(
            stationDisplayName(reminderBroadcast.channel.displayName),
            SportText.time(reminderBroadcast.program?.beginsAt ?: match.kickoff, clock24),
        )
        !over && watch?.result?.let { it.searched && it.isEmpty } == true -> T.plebzSport.noBroadcastFound
        else -> null
    }
    val downToRow = Modifier.focusProperties { down = tileBelow() }
    val text = PlezyColors.Text
    val started = live || match.isFinished || now >= match.kickoff
    val liveMark = @Composable {
        Box(Modifier.size(7.dp).clip(CircleShape).background(PlezyColors.Live))
        Spacer(Modifier.width(6.dp))
        Text(T.plebzSport.live, style = SportType.body, color = PlezyColors.Live, fontWeight = FontWeight.SemiBold)
        Text(" · ", style = SportType.body, color = SportType.muted)
    }
    val actions = @Composable { wide: Boolean ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            // One button whose words change with the game: the same node keeps the cursor when they do.
            PlezyButton(
                when (action) {
                    StageAction.WATCH -> T.plebzSport.watchNow
                    StageAction.REMIND -> if (reminded) T.plebzSport.reminderOn else T.plebzSport.remind
                    StageAction.INFO -> T.plebzSport.matchInfo
                    StageAction.LAST_MATCHDAY -> if (league.league == SportLeague.DFB_POKAL) T.plebzSport.lastRound else T.plebzSport.lastMatchday
                },
                {
                    when (action) {
                        StageAction.WATCH -> if (best != null) store.watchStage() else store.openMatch(match)
                        StageAction.REMIND -> store.toggleStageReminder()
                        StageAction.INFO -> store.openMatch(match)
                        StageAction.LAST_MATCHDAY -> lastMatchday?.let(store::showMatchday)
                    }
                },
                // Plebz: on a phone the stage is a card and its button runs its full width (design plan 7).
                Modifier.then(if (wide) Modifier else Modifier.weight(1f)).focusRequester(focus).then(downToRow).layoutProbe("sport.stage.open"),
                style = ButtonStyle.PRIMARY,
                icon = when (action) {
                    StageAction.WATCH -> PlezyIcons.PlayArrow
                    StageAction.REMIND -> PlezyIcons.NotificationsActive
                    StageAction.INFO -> PlezyIcons.Info
                    StageAction.LAST_MATCHDAY -> PlezyIcons.History
                },
                grows = false,
            )
            if (action != StageAction.INFO) {
                Spacer(Modifier.width(8.dp))
                PlezyIconButton(
                    PlezyIcons.Info,
                    T.plebzSport.matchInfo,
                    onClick = { store.openMatch(match) },
                    modifier = downToRow.layoutProbe("sport.stage.info"),
                    style = com.edde746.plezy.ui.components.IconButtonStyle.PLAIN,
                )
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().then(toTop)) {
        val wide = maxWidth >= 600.dp
        // Plebz: the clubs' colours across the stage's whole width, up behind the page's head (the user's call
        // 2026-12-19); on a phone from the card's top.
        SportStageLight(match.home, match.away, lift = if (tv) 46.dp else 0.dp, Modifier.matchParentSize())
        if (wide) {
            // Plebz: the scoreboard is the stage's title, centred on the page: "Bayern ⬤ 2:0 ⬤ Bremen" (crests inward,
            // the user's call), one line saying when, what it means and where it airs, then the button (design
            // 2026-12-19, A). The scorers stand in the match window alone, a pause is named once, in that line (the
            // user's calls 2026-12-22). Every game takes the same height, so the rows below stay put as the cursor
            // walks them.
            val crest = if (tv) 56.dp else 44.dp
            val title = SportType.score(tv)
            val scoreWidth = if (tv) 128.dp else 104.dp
            Column(
                Modifier.fillMaxWidth().padding(start = margin, end = margin, top = if (tv) 16.dp else 12.dp, bottom = if (tv) 20.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                        Text(match.home.shortName, Modifier.weight(1f, fill = false), style = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        SportCrest(match.home, crests, crest)
                    }
                    Box(Modifier.width(scoreWidth), contentAlignment = Alignment.Center) {
                        // Plebz: the score turns to its new value (the goal moment).
                        TurningScore(
                            SportText.scoreOrKickoff(match, now, clock24),
                            style = title,
                            color = if (started) text else SportType.muted,
                        )
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
                        SportCrest(match.away, crests, crest)
                        Text(match.away.shortName, Modifier.weight(1f, fill = false), style = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (live) liveMark()
                    val line = SportText.stageLine(
                        match,
                        now,
                        league.placeOf(match.home.id),
                        league.placeOf(match.away.id),
                        league.favouriteClub,
                        pause?.let(SportText::pauseHead),
                        hint,
                    )
                    Text(line, style = SportType.body, color = SportType.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(18.dp))
                actions(true)
            }
        } else {
            Column(Modifier.padding(horizontal = margin, vertical = 12.dp)) {
                Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        SportCrest(match.home, crests, 56.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 96.dp)) {
                            TurningScore(
                                SportText.scoreOrKickoff(match, now, clock24),
                                style = SportType.score(),
                                color = if (started) text else SportType.muted,
                            )
                            val under = when {
                                live -> null
                                started -> SportText.stateLine(match, now)
                                else -> SportText.startsIn(match.kickoff, now) ?: SportText.weekday(match.kickoff)
                            }
                            under?.let { Text(it, style = SportType.body, color = SportType.muted) }
                        }
                        SportCrest(match.away, crests, 56.dp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (live) liveMark()
                    Text(
                        pause?.let { SportText.pauseEyebrow(match, it, clock24) } ?: SportText.stageEyebrow(match, now, clock24, league.favouriteClub),
                        style = SportType.body,
                        color = SportType.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("${match.home.shortName} – ${match.away.shortName}", style = SportType.score(wideTv = false).copy(fontSize = 20.sp, lineHeight = 26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                SportText.stageFacts(match, league.placeOf(match.home.id), league.placeOf(match.away.id), now)?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = SportType.body, color = SportType.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(12.dp))
                actions(false)
                hint?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = SportType.body, color = SportType.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * The light of the clubs' colours across the stage: the home club's from the start, the away club's from the end,
 * running straight into each other (as Plebz 2.x's game grounds), full from the top ([lift] up behind the page's head)
 * and fading out towards the row below. Painted once into a small picture ([PreparedBySize]) and only copied after, as
 * the box's GPU wants it.
 */
@Composable
private fun SportStageLight(home: SportTeam, away: SportTeam, lift: Dp, modifier: Modifier) {
    val neutral = Color(0xFF9AA0A8)
    val homeColour = clubColour(home) ?: neutral
    val awayColour = clubColour(away) ?: neutral
    val light = PlezyColors.Background.luminance() > 0.5f
    val strength = if (light) 0.2f else 0.32f
    val prepared = remember(homeColour, awayColour, strength) {
        com.edde746.plezy.ui.theme.PreparedBySize {
            drawRect(
                Brush.horizontalGradient(
                    0f to homeColour.copy(alpha = strength),
                    0.3f to homeColour.copy(alpha = strength),
                    0.7f to awayColour.copy(alpha = strength),
                    1f to awayColour.copy(alpha = strength),
                ),
            )
            drawRect(
                Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black, 1f to Color.Transparent),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
        }
    }
    Box(
        modifier
            .layout { measurable, constraints ->
                val up = lift.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + up))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -up) }
            }
            .drawBehind { drawPrepared(prepared.of(this)) },
    )
}

/**
 * A row of the matchday's [matches] (its games to come, or the ones played: [newestFirst]) under [heading]: the
 * ones to come under their day ("Sa., 9. Jan."; the tile names the kickoff), the played ones under their kickoff
 * ("Sa. 15:30"; the tile shows the score); a game the cursor rests on comes on stage ([onResting]). Up goes
 * to [stageFocus] where given (the top row), else to the row above.
 */
@Composable
private fun SportStrip(
    store: SportStore,
    league: SportLeagueUiState,
    matches: List<SportMatch>,
    heading: String,
    newestFirst: Boolean,
    crests: SportCrestFallback,
    tv: Boolean,
    clock24: Boolean,
    margin: Dp,
    stageFocus: FocusRequester?,
    tileFor: (Int) -> FocusRequester,
    tableBelow: (SportMatch) -> FocusRequester?,
    probe: String,
    onResting: (Int) -> Unit,
) {
    val now = league.now
    val goals by store.goals.moments.collectAsState()
    val order = compareBy<SportMatch>({ it.kickoff }, { it.id })
    val games = matches.sortedWith(if (newestFirst) compareByDescending<SportMatch> { it.kickoff }.thenBy { it.id } else order)
    val slots = games.fold(ArrayList<MutableList<SportMatch>>()) { slots, game ->
        val first = slots.lastOrNull()?.first()?.kickoff
        val together = first != null && if (newestFirst) first == game.kickoff else SportText.sameDay(first, game.kickoff)
        if (together) slots.last() += game else slots += mutableListOf(game)
        slots
    }
    val liveCount = games.count { it.isLive(now) }
    Row(Modifier.padding(start = margin, end = margin, top = if (tv) 4.dp else 12.dp, bottom = 6.dp).layoutProbe(probe), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(heading, Modifier.alignByBaseline(), style = SportType.heading)
        if (liveCount > 0) {
            Text(T.plebzSport.liveCount(liveCount.toString()), Modifier.alignByBaseline(), style = SportType.body, color = PlezyColors.Live, fontWeight = FontWeight.SemiBold)
        }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = margin, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 16.dp else 12.dp),
    ) {
        slots.forEach { slot ->
            Column {
                Text(
                    slot.first().kickoff.let { if (newestFirst) SportText.slotLabel(it, now, clock24) else SportText.dayLabel(it, now) },
                    Modifier.padding(start = 2.dp, bottom = 6.dp),
                    style = SportType.caption,
                    color = SportType.muted,
                    maxLines = 1,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(if (tv) 10.dp else 8.dp)) {
                    slot.forEach { match ->
                        SportStripTile(
                            match,
                            league,
                            crests,
                            clock24,
                            tv,
                            goals[match.id]?.at,
                            goals[match.id]?.home ?: true,
                            Modifier.focusRequester(tileFor(match.id)).focusProperties {
                                stageFocus?.let { up = it }
                                tableBelow(match)?.let { down = it }
                            },
                            onFocused = { onResting(match.id) },
                        ) {
                            // Plebz: on touch the first tap brings the game on stage, the second opens it (design plan 7).
                            if (!tv && league.stage?.match?.id != match.id) store.showOnStage(match.id) else store.openMatch(match)
                        }
                    }
                }
            }
        }
    }
}

/**
 * A game in the row (2.6 : 1, as "Jetzt live" on Home): a quiet plate, crest and short name either side, the score or
 * kickoff between, "● Live" in red while it is played, "Ende" after; a hairline in both clubs' colours at its foot, the
 * same on every tile (colour names the clubs, never the state). The viewer's club carries a star; focus is a ring.
 */
@Composable
private fun SportStripTile(
    match: SportMatch,
    league: SportLeagueUiState,
    crests: SportCrestFallback,
    clock24: Boolean,
    tv: Boolean,
    goalAt: Long?,
    goalHome: Boolean,
    modifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val now = league.now
    val goal = rememberGoalShown(goalAt)
    val live = match.isLive(now)
    val started = live || match.isFinished || now >= match.kickoff
    val shape = com.edde746.plezy.ui.theme.PlebzTileShape
    val text = PlezyColors.Text
    val neutral = text.copy(alpha = 0.25f)
    val homeColour = clubColour(match.home) ?: neutral
    val awayColour = clubColour(match.away) ?: neutral
    val height = if (tv) 70.dp else 60.dp
    val favourite = league.favouriteClub != 0 && (match.home.id == league.favouriteClub || match.away.id == league.favouriteClub)
    Box(
        modifier
            .layoutProbe("sport.tile.${match.id}")
            .width(height * 2.6f)
            .height(height)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusRing(shape)
            .clip(shape)
            // Plebz: for ten seconds after a goal the plate takes the scorer's colour.
            .background(goalPlate(goal, clubColour(if (goalHome) match.home else match.away), text.copy(alpha = 0.07f)))
            .clickable(role = Role.Button, onClick = onClick)
            .drawBehind {
                val bar = 3.dp.toPx()
                drawRect(homeColour, topLeft = Offset(0f, size.height - bar), size = androidx.compose.ui.geometry.Size(size.width / 2, bar))
                drawRect(awayColour, topLeft = Offset(size.width / 2, size.height - bar), size = androidx.compose.ui.geometry.Size(size.width / 2, bar))
            },
    ) {
        if (favourite) {
            Icon(PlezyIcons.Star, T.plebzSport.yourClub, Modifier.align(Alignment.TopStart).padding(6.dp).size(10.dp), tint = text.copy(alpha = 0.85f))
        }
        // A scoreboard in two lines, so the eye reads it level: crest, score or kickoff, crest; under them the names and
        // between them "Ende" or "Live". Centred in the room above the clubs' foot line.
        val under = when {
            goal -> T.plebzSport.goal
            live -> "● ${T.plebzSport.live}"
            match.isFinished -> SportText.decidedLine(match) ?: T.plebzSport.ended
            else -> null
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 4.dp).padding(bottom = 3.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        ) {
            Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { SportCrest(match.home, crests, 24.dp) }
                Box(Modifier.width(TILE_MIDDLE), contentAlignment = Alignment.Center) {
                    TurningScore(
                        SportText.scoreOrKickoff(match, now, clock24),
                        style = SportType.tileScore,
                        color = if (started) text else SportType.muted,
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { SportCrest(match.away, crests, 24.dp) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SportTileName(match.home, Modifier.weight(1f))
                Box(Modifier.width(TILE_MIDDLE), contentAlignment = Alignment.Center) {
                    under?.let {
                        Text(
                            it,
                            style = SportType.caption,
                            color = when {
                                goal -> text
                                live -> PlezyColors.Live
                                else -> SportType.muted
                            },
                            fontWeight = if (live || goal) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                SportTileName(match.away, Modifier.weight(1f))
            }
        }
    }
}

/** The room between a tile's two clubs: the score or kickoff, and "Ende" or "Live" under it. */
private val TILE_MIDDLE = 50.dp

@Composable
private fun SportTileName(team: SportTeam, modifier: Modifier) {
    Text(
        team.shortName,
        modifier,
        style = SportType.caption,
        color = PlezyColors.Text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

/**
 * "Tabelle   nach Spieltag n" ("· live gerechnet" while games run), then the table in panels of at most ten places, two
 * in view, side by side. Each line takes the cursor: the stage then shows that club's game of the matchday, OK opens it;
 * the stage's two clubs are marked. Up from a panel's first line goes to the stage's game in the row.
 */
@Composable
private fun SportTableBlock(
    store: SportStore,
    league: SportLeagueUiState,
    crests: SportCrestFallback,
    tv: Boolean,
    margin: Dp,
    stageTile: () -> FocusRequester?,
    rowFor: (Int) -> FocusRequester,
    onResting: (Int) -> Unit,
    onStageShown: () -> Unit = {},
) {
    val table = league.shownTable
    val live = league.liveTable != null
    Row(Modifier.padding(start = margin, end = margin, top = 24.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(T.plebzSport.table, Modifier.alignByBaseline(), style = SportType.heading)
        val after = listOfNotNull(
            T.plebzSport.tableAfter(league.tableAfter.toString()).takeIf { league.tableAfter > 0 },
            T.plebzSport.liveCounted.takeIf { live },
        ).joinToString(" · ")
        if (after.isNotEmpty()) Text(after, Modifier.alignByBaseline(), style = SportType.body, color = SportType.muted)
    }
    val zones = sportTableZones(league.league, table.size)
    val stage = league.stage?.match
    val marked = setOfNotNull(stage?.home?.id, stage?.away?.id)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Plebz: a league phase of 36 stands whole in three columns on a TV.
        val inView = when {
            table.size > LEAGUE_PHASE_FROM && maxWidth >= 840.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
        }
        val gap = if (tv) 24.dp else 12.dp
        val panelWidth = (maxWidth - margin * 2 - gap * (inView - 1)) / inView
        val withForm = panelWidth >= 380.dp && league.form.isNotEmpty()
        // Plebz: a phone shows the table as one column, read downwards, not panels to swipe (design plan 7).
        val panels = if (inView == 1 && !tv) listOf(table.indices) else sportTablePanels(table.size)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            panels.forEachIndexed { index, range ->
                SportTablePanel(
                    rows = table.subList(range.first, range.last + 1),
                    zones = zones,
                    crests = crests,
                    form = if (withForm) league.form else null,
                    marked = marked,
                    favouriteClub = league.favouriteClub,
                    rowFor = rowFor,
                    stageTile = stageTile,
                    onFocused = { teamId -> league.matchOf(teamId)?.let { onResting(it.id) } },
                    onOpen = { teamId ->
                        league.matchOf(teamId)?.let { match ->
                            // Plebz: on touch the first tap brings the club's game on stage (and the page to it).
                            if (!tv && league.stage?.match?.id != match.id) {
                                store.showOnStage(match.id)
                                onStageShown()
                            } else {
                                store.openMatch(match)
                            }
                        }
                    },
                    modifier = Modifier.width(panelWidth).layoutProbe("sport.table.$index", reportsFocus = false),
                )
            }
        }
    }
}

/**
 * The places in [count] split into panels of at most ten, as evenly as can be (18: 9 and 9); a European cup's league
 * phase of 36 in three of twelve (Etappe 4, design plan 2026-12-19).
 */
internal fun sportTablePanels(count: Int): List<IntRange> {
    if (count <= 0) return emptyList()
    if (count > LEAGUE_PHASE_FROM) return (0 until count step 12).map { it until minOf(it + 12, count) }
    val panels = (count + 9) / 10
    val per = (count + panels - 1) / panels
    return (0 until count step per).map { it until minOf(it + per, count) }
}

/** How a zone's mark stands out: the places at the top brightest, the next ones dimmer, the drop dashed. */
internal enum class SportZoneLevel { TOP, NEXT, DOWN }

/** A zone of the table: the places it covers, how its mark reads, and its name (for the screen reader). */
internal data class SportTableZone(val places: IntRange, val level: SportZoneLevel, val label: String)

/** The zones of [league]'s table of [count] places, as 2.x marks them; none for a table of another size. */
internal fun sportTableZones(league: SportLeague, count: Int): List<SportTableZone> = when {
    league == SportLeague.BUNDESLIGA_1 && count == 18 -> listOf(
        SportTableZone(1..4, SportZoneLevel.TOP, T.plebzSport.zoneChampionsLeague),
        SportTableZone(5..6, SportZoneLevel.NEXT, T.plebzSport.zoneEurope),
        SportTableZone(16..18, SportZoneLevel.DOWN, T.plebzSport.zoneRelegation),
    )
    league == SportLeague.BUNDESLIGA_2 && count == 18 -> listOf(
        SportTableZone(1..2, SportZoneLevel.TOP, T.plebzSport.zonePromotion),
        SportTableZone(3..3, SportZoneLevel.NEXT, T.plebzSport.zonePlayoff),
        SportTableZone(16..18, SportZoneLevel.DOWN, T.plebzSport.zoneRelegation),
    )
    league == SportLeague.LIGA_3 && count == 20 -> listOf(
        SportTableZone(1..2, SportZoneLevel.TOP, T.plebzSport.zonePromotion),
        SportTableZone(3..3, SportZoneLevel.NEXT, T.plebzSport.zonePlayoff),
        SportTableZone(17..20, SportZoneLevel.DOWN, T.plebzSport.zoneRelegation),
    )
    league.isEuropean && count == 36 -> listOf(
        SportTableZone(1..8, SportZoneLevel.TOP, T.plebzSport.zoneRoundOf16),
        SportTableZone(9..24, SportZoneLevel.NEXT, T.plebzSport.zoneKnockoutPlayoff),
        SportTableZone(25..36, SportZoneLevel.DOWN, T.plebzSport.zoneEliminated),
    )
    else -> emptyList()
}

/** Plebz: a table longer than this is a European cup's league phase, shown in columns of twelve. */
private const val LEAGUE_PHASE_FROM = 30

private val TABLE_ROW_HEIGHT = 26.dp
private val FORM_WIDTH = 52.dp

/**
 * One panel of the table: a flat tonal card of lines, hairlines where a zone ends. A line with the cursor is the focus
 * pill (Monochrom); the stage's clubs carry a faint wash; a zone shows as a short mark before the place, never a colour.
 */
@Composable
private fun SportTablePanel(
    rows: List<SportLiveRow>,
    zones: List<SportTableZone>,
    crests: SportCrestFallback,
    form: Map<Int, List<SportFormResult>>?,
    marked: Set<Int>,
    favouriteClub: Int,
    rowFor: (Int) -> FocusRequester,
    stageTile: () -> FocusRequester?,
    onFocused: (Int) -> Unit,
    onOpen: (Int) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val muted = SportType.muted
    Column(
        modifier
            .clip(shape)
            .background(PlezyColors.Surface.copy(alpha = 0.85f))
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(T.plebzSport.position, Modifier.width(34.dp), style = SportType.caption, color = muted)
            Text(T.plebzSport.club, Modifier.weight(1f), style = SportType.caption, color = muted)
            Text(T.plebzSport.played, Modifier.width(30.dp), style = SportType.caption, color = muted, textAlign = TextAlign.End)
            Text(T.plebzSport.difference, Modifier.width(38.dp), style = SportType.caption, color = muted, textAlign = TextAlign.End)
            Text(T.plebzSport.points, Modifier.width(34.dp), style = SportType.caption, color = muted, textAlign = TextAlign.End)
            if (form != null) Text(T.plebzSport.form, Modifier.width(FORM_WIDTH + 12.dp), style = SportType.caption, color = muted, textAlign = TextAlign.End)
        }
        rows.forEachIndexed { index, line ->
            val row = line.row
            val zone = zones.firstOrNull { row.position in it.places }
            val previousZone = rows.getOrNull(index - 1)?.let { above -> zones.firstOrNull { above.row.position in it.places } }
            if (index > 0 && zone != previousZone) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(1.dp).background(PlezyColors.Text.copy(alpha = 0.08f)))
            }
            SportTableLine(
                line,
                zone,
                crests,
                form?.get(row.team.id).orEmpty().takeIf { form != null },
                marked = row.team.id in marked,
                favourite = favouriteClub != 0 && row.team.id == favouriteClub,
                modifier = Modifier
                    .focusRequester(rowFor(row.team.id))
                    .then(if (index == 0) Modifier.focusProperties { stageTile()?.let { up = it } } else Modifier),
                onFocused = { onFocused(row.team.id) },
                onOpen = { onOpen(row.team.id) },
            )
        }
    }
}

@Composable
private fun SportTableLine(
    line: SportLiveRow,
    zone: SportTableZone?,
    crests: SportCrestFallback,
    form: List<SportFormResult>?,
    marked: Boolean,
    favourite: Boolean,
    modifier: Modifier,
    onFocused: () -> Unit,
    onOpen: () -> Unit,
) {
    val row = line.row
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TABLE_ROW_HEIGHT / 2)
    // Monochrom focus: the pill opposite the ground, its words in the ground's colour; the crest keeps its own.
    val ink = if (focused) PlezyColors.Background else PlezyColors.Text
    val fill = when {
        focused -> PlezyColors.Text
        marked -> PlezyColors.Text.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    Row(
        modifier
            .layoutProbe("sport.row.${row.team.id}")
            .fillMaxWidth()
            .height(TABLE_ROW_HEIGHT)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clip(shape)
            .background(fill)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(34.dp), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SportZoneMark(zone?.level, ink)
                Spacer(Modifier.width(6.dp))
                Text("${row.position}", style = SportType.body, color = if (zone != null) ink else ink.copy(alpha = 0.66f), fontWeight = if (zone != null) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        SportCrest(row.team, crests, 16.dp)
        Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.team.shortName,
                Modifier.weight(1f, fill = false),
                style = SportType.body,
                color = ink,
                fontWeight = if (marked || focused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (favourite) {
                Spacer(Modifier.width(4.dp))
                Icon(PlezyIcons.Star, T.plebzSport.yourClub, Modifier.size(9.dp), tint = ink.copy(alpha = 0.85f))
            }
            if (line.playing) {
                Spacer(Modifier.width(5.dp))
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (focused) PlezyColors.LiveOnVideo else PlezyColors.Live))
            }
            if (line.moved != 0) {
                Spacer(Modifier.width(4.dp))
                Text(if (line.moved > 0) "↑" else "↓", style = SportType.caption, color = ink.copy(alpha = 0.66f))
            }
        }
        Text("${row.played}", Modifier.width(30.dp), style = SportType.body, textAlign = TextAlign.End, color = ink)
        val diff = row.goalDifference
        Text(if (diff > 0) "+$diff" else "$diff", Modifier.width(38.dp), style = SportType.body, textAlign = TextAlign.End, color = ink)
        Text("${row.points}", Modifier.width(34.dp), style = SportType.body, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, color = ink)
        if (form != null) {
            Spacer(Modifier.width(12.dp))
            SportFormDots(form, ink, Modifier.width(FORM_WIDTH))
        }
    }
}

/** A zone's mark before the place: a short line, bright for the top places, dim for the next, dashed for the drop. */
@Composable
private fun SportZoneMark(level: SportZoneLevel?, ink: Color) {
    Box(
        Modifier.size(width = 3.dp, height = 14.dp).drawBehind {
            if (level == null) return@drawBehind
            val colour = ink.copy(alpha = if (level == SportZoneLevel.TOP) 0.9f else 0.45f)
            val radius = androidx.compose.ui.geometry.CornerRadius(size.width / 2)
            if (level == SportZoneLevel.DOWN) {
                val dash = size.height / 5
                for (i in 0 until 3) {
                    drawRoundRect(colour, topLeft = Offset(0f, i * dash * 2), size = androidx.compose.ui.geometry.Size(size.width, dash), cornerRadius = radius)
                }
            } else {
                drawRoundRect(colour, cornerRadius = radius)
            }
        },
    )
}

/** The last five games as dots, oldest first, the latest at the right: full a win, half a draw, a ring a loss. */
@Composable
private fun SportFormDots(form: List<SportFormResult>, ink: Color, modifier: Modifier) {
    Box(
        modifier.height(10.dp).drawBehind {
            val dot = 7.dp.toPx()
            val gap = (size.width - dot * 5) / 4
            val stroke = 1.2.dp.toPx()
            val start = 5 - form.size
            form.forEachIndexed { index, result ->
                val centre = Offset((start + index) * (dot + gap) + dot / 2, size.height / 2)
                val r = dot / 2
                when (result) {
                    SportFormResult.WIN -> drawCircle(ink.copy(alpha = 0.9f), r, centre)
                    SportFormResult.DRAW -> {
                        drawCircle(ink.copy(alpha = 0.55f), r - stroke / 2, centre, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                        drawArc(ink.copy(alpha = 0.9f), 90f, 180f, true, topLeft = Offset(centre.x - r, centre.y - r), size = androidx.compose.ui.geometry.Size(dot, dot))
                    }
                    SportFormResult.LOSS -> drawCircle(ink.copy(alpha = 0.55f), r - stroke / 2, centre, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                }
            }
        }.semantics {
            contentDescription = form.joinToString(", ") {
                when (it) {
                    SportFormResult.WIN -> T.plebzSport.formWin
                    SportFormResult.DRAW -> T.plebzSport.formDraw
                    SportFormResult.LOSS -> T.plebzSport.formLoss
                }
            }
        },
    )
}

/**
 * Plebz: a cup's way to the final (Etappe 4, design plan 2026-12-19): its rounds as pills in a line, the one on show in
 * the place fill (Monochrom: never a colour for state), rounds played with a check; OK shows a round's games above.
 */
@Composable
private fun SportRounds(league: SportLeagueUiState, store: SportStore, tv: Boolean, margin: Dp) {
    val colors = LocalPlezyColors.current
    Text(T.plebzSport.roadToFinal, Modifier.padding(start = margin, end = margin, top = 24.dp, bottom = 10.dp), style = SportType.heading)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = margin, vertical = 4.dp).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        league.matchdays.forEach { round ->
            val shown = round.order == league.matchday
            val played = league.currentMatchday?.let { round.order < it } == true
            var focused by remember { mutableStateOf(false) }
            PlezySurface(
                onClick = { store.showMatchday(round.order) },
                modifier = Modifier
                    .height(if (tv) 34.dp else 36.dp)
                    .then(if (shown && colors.placeBorder.alpha > 0f) Modifier.border(1.dp, colors.placeBorder, CircleShape) else Modifier)
                    .onFocusChanged { focused = it.isFocused }
                    .layoutProbe("sport.round.${round.order}"),
                shape = CircleShape,
                color = if (shown) colors.place else Color.Transparent,
                contentColor = colors.text,
                role = Role.Tab,
                selected = shown,
                contentAlignment = Alignment.Center,
                grows = false,
            ) {
                val ink = if (focused || shown) LocalContentColor.current else colors.textMuted
                Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (played) Icon(PlezyIcons.Check, contentDescription = T.plebzSport.roundPlayed, Modifier.size(14.dp), tint = ink)
                    Text(
                        SportText.matchdayLabel(league.league, round.order, round.name),
                        style = SportType.body,
                        fontWeight = if (shown) FontWeight.SemiBold else FontWeight.Medium,
                        color = ink,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A club's crest, or a plain disc where it has none; a dead link is taken from the club's Wikipedia article instead. */
@Composable
internal fun SportCrest(team: SportTeam, crests: SportCrestFallback, size: Dp) {
    var url by remember(team.id, team.iconUrl) { mutableStateOf(team.iconUrl) }
    var triedFallback by remember(team.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val placeholder = @Composable {
        Box(Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text(team.shortName.take(1), fontSize = (size.value * 0.4f).sp, color = Color.White.copy(alpha = 0.7f))
        }
    }
    if (url == null && triedFallback) {
        placeholder()
        return
    }
    // Plebz: a crest keeps its colours when the artwork turns grey.
    androidx.compose.runtime.CompositionLocalProvider(com.edde746.plezy.ui.image.LocalPlebzArtworkGreys provides false) {
    RemoteImage(
        Artwork.fixed(url),
        contentDescription = null,
        modifier = Modifier.size(size),
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        onResult = { _, loaded ->
            if (!loaded && !triedFallback) {
                triedFallback = true
                scope.launch { url = crests.crestFor(team) }
            }
        },
        error = placeholder,
    )
    }
    if (url == null && !triedFallback) {
        LaunchedEffect(team.id) {
            triedFallback = true
            url = crests.crestFor(team)
        }
    }
}

/** The club's colour, or null for one in black and white or not listed. */
internal fun clubColour(team: SportTeam): Color? = clubColourFor(team)?.let { Color(it) }


/** The season's matchdays, the one on show focused, the current one marked "aktuell". */
@Composable
private fun SportMatchdayList(league: SportLeagueUiState, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val shownFocus = remember { FocusRequester() }
    ModalOverlay(T.plebzSport.chooseMatchday, onDismiss, initialFocus = shownFocus, maxWidth = 420.dp) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            val days = league.matchdays.ifEmpty { listOfNotNull(league.matchday?.let { com.edde746.plezy.sport.SportMatchday(it, "") }) }
            days.forEach { day ->
                val shown = day.order == league.matchday
                PlezySurface(
                    onClick = { onPick(day.order) },
                    modifier = Modifier.fillMaxWidth().then(if (shown) Modifier.focusRequester(shownFocus) else Modifier).layoutProbe("sport.matchdays.${day.order}"),
                    color = if (shown) PlezyColors.SurfaceHigh else Color.Transparent,
                    grows = false,
                    selected = shown,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(SportText.matchdayLabel(league.league, day.order, day.name.takeIf { it.isNotBlank() }), Modifier.weight(1f))
                        if (day.order == league.currentMatchday) Text(T.plebzSport.current, style = SportType.body, color = PlezyColors.MutedContent)
                    }
                }
            }
        }
    }
}

/** "Ligen verwalten": each competition shown or hidden, moved up or down; the last one on show stays. */
@Composable
private fun SportLeagueManagement(layout: com.edde746.plezy.sport.SportLeagueLayout, store: SportStore, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    ModalOverlay(T.plebzSport.manageLeagues, onDismiss, initialFocus = first, maxWidth = 520.dp) {
        Column {
            layout.order.forEachIndexed { index, league ->
                val hidden = layout.isHidden(league)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PlezySurface(
                        onClick = { store.setHidden(league, !hidden) },
                        modifier = Modifier.weight(1f).then(if (index == 0) Modifier.focusRequester(first) else Modifier).layoutProbe("sport.manage.${league.shortcut}"),
                        color = Color.Transparent,
                        grows = false,
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (league.isDomestic) PlezyIcons.SportsSoccer else PlezyIcons.Star, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(sportLeagueName(league), color = if (hidden) PlezyColors.MutedContent else LocalContentColor.current)
                                if (league == SportLeague.EUROPA_LEAGUE) Text(T.plebzSport.europaLeagueLate, style = SportType.body, color = PlezyColors.MutedContent)
                            }
                            Text(if (hidden) T.plebzSport.showLeague else T.plebzSport.hideLeague, style = SportType.body, color = PlezyColors.MutedContent)
                        }
                    }
                    PlezyIconButton(PlezyIcons.ArrowUpward, T.liveTv.moveUp, onClick = { store.move(league, -1) }, enabled = index > 0)
                    PlezyIconButton(PlezyIcons.ArrowDownward, T.liveTv.moveDown, onClick = { store.move(league, 1) }, enabled = index < layout.order.size - 1)
                }
            }
        }
    }
}

/** Plebz: how many games a matchday of [league] holds, for the page's shape while it loads. */
private fun skeletonGames(league: SportLeague): Int = when (league) {
    SportLeague.DFB_POKAL -> 8
    else -> if (league.hasTable) 9 else 8
}

/** Plebz: the page while its first data loads: the stage's room and the row's tiles as empty shapes, no spinner. */
@Composable
private fun SportSkeleton(league: SportLeague, tv: Boolean, margin: Dp) {
    Column(Modifier.fillMaxSize().padding(top = if (tv) 46.dp else 8.dp).layoutProbe("sport.skeleton")) {
        SportSkeletonBody(league, tv, margin)
    }
}

/** Plebz: the stage's room, then a row of empty tiles in the number the matchday holds. */
@Composable
private fun SportSkeletonBody(league: SportLeague, tv: Boolean, margin: Dp) {
    val height = if (tv) 70.dp else 60.dp
    val plate = PlezyColors.Text.copy(alpha = 0.05f)
    Spacer(Modifier.height(if (tv) 184.dp else 220.dp))
    Text(T.plebzSport.fixtures, Modifier.padding(start = margin, end = margin, top = if (tv) 4.dp else 12.dp, bottom = 6.dp), style = SportType.heading)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), enabled = false).padding(horizontal = margin, vertical = 4.dp).padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 10.dp else 8.dp),
    ) {
        repeat(skeletonGames(league)) {
            Box(Modifier.width(height * 2.6f).height(height).clip(com.edde746.plezy.ui.theme.PlebzTileShape).background(plate))
        }
    }
}
