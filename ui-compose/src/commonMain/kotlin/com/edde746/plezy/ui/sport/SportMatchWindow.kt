package com.edde746.plezy.ui.sport

// Plebz: Plebz 2.x's match window (lib/screens/sport/sport_match_sheet.dart): the clubs' colours at its head, both
// crests and the score, the goals, and where the game is on.

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.image.ImageKind
import com.edde746.plezy.presentation.sport.SportLeagueUiState
import com.edde746.plezy.presentation.sport.SportMatchSheet
import com.edde746.plezy.presentation.sport.SportStore
import com.edde746.plezy.presentation.sport.SportText
import com.edde746.plezy.sport.SportBroadcast
import com.edde746.plezy.sport.SportBroadcastKind
import com.edde746.plezy.sport.SportCrestFallback
import com.edde746.plezy.sport.SportScore
import com.edde746.plezy.sport.SportTeam
import com.edde746.plezy.sport.sportLeagueName
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import kotlin.time.Clock

/** How long after its start a programme counts as begun, for "Von vorne" (the guide's rule). */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SportMatchWindow(
    sheet: SportMatchSheet,
    league: SportLeagueUiState,
    crests: SportCrestFallback,
    clock24: Boolean,
    app: AppSession,
    store: SportStore,
) {
    val match = sheet.match
    val now = league.now.takeIf { it > 0 } ?: Clock.System.now().epochSeconds
    val live = match.isLive(now)
    val firstAction = remember(match.id) { FocusRequester() }
    // Plebz: the window in the theme's own colours, light under Light, without the clubs' colours (the user's call
    // 2026-12-17).
    ModalOverlay(null, store::closeMatch, initialFocus = firstAction, maxWidth = 600.dp, padded = false) {
        // The first broadcast's button taking focus leaves the head in view.
        val platformScroll = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        val stayInView = remember(platformScroll) { com.edde746.plezy.ui.focus.StayInViewSpec(platformScroll) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides stayInView) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            // The head: date, crests, kickoff or score, on the window's club colours.
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(SportText.sheetHead(match, sheet.league, clock24), style = SportType.body, color = SportType.muted)
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        SheetClub(match.home, league, crests, Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 110.dp)) {
                            Text(
                                SportText.scoreOrKickoff(match, now, clock24),
                                style = SportType.score(),
                                color = if (live) PlezyColors.Live else PlezyColors.Text,
                            )
                            val state = when {
                                live -> T.plebzSport.live
                                !match.isFinished && now < match.kickoff -> T.plebzSport.notStarted
                                else -> SportText.stateLine(match, now)
                            }
                            state?.let { Text(it, style = SportType.body, color = if (live) PlezyColors.Live else SportType.muted, fontWeight = if (live) FontWeight.Bold else FontWeight.Normal) }
                            match.halftimeAt(now)?.let { half ->
                                Text("${T.plebzSport.halftime} ${half.home}:${half.away}", style = SportType.caption, color = SportType.muted)
                            }
                        }
                        SheetClub(match.away, league, crests, Modifier.weight(1f))
                    }
                }
            }
            // The TV's docked panel keeps its own margin; the card elsewhere needs one.
            Column(Modifier.padding(horizontal = if (com.edde746.plezy.ui.theme.LocalAppearance.current.tv) 0.dp else 24.dp, vertical = 12.dp)) {
                if (match.goals.isNotEmpty()) {
                    Text(T.plebzSport.goals, style = SportType.heading, color = PlezyColors.Text)
                    Spacer(Modifier.height(6.dp))
                    var before = SportScore(0, 0)
                    match.goals.forEach { goal ->
                        val byHome = goal.scoredByHome(before)
                        before = goal.score
                        val notes = listOfNotNull(
                            T.plebzSport.ownGoal.takeIf { goal.isOwnGoal },
                            T.plebzSport.penalty.takeIf { goal.isPenalty },
                        )
                        val words = listOfNotNull(goal.minute?.let { "$it'" }, goal.scorer, notes.takeIf { it.isNotEmpty() }?.joinToString(", ", "(", ")")).joinToString(" ")
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (byHome) words else "", Modifier.weight(1f), style = SportType.body, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${goal.score.home}:${goal.score.away}", Modifier.width(56.dp), style = SportType.body, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            Text(if (byHome) "" else words, Modifier.weight(1f), style = SportType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                } else if (live) {
                    Text(T.plebzSport.noGoals, style = SportType.body, color = SportType.muted)
                    Spacer(Modifier.height(12.dp))
                }
                val broadcasts = sheet.broadcasts
                if (broadcasts != null) {
                    Text(T.plebzSport.broadcast, style = SportType.heading, color = PlezyColors.Text)
                    Spacer(Modifier.height(8.dp))
                    when {
                        sheet.searching -> Text(T.plebzSport.searchingGuide, style = SportType.body, color = SportType.muted)
                        broadcasts.isEmpty -> Text(T.plebzSport.notInGuide, style = SportType.body, color = SportType.muted)
                        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Plebz: the first button takes focus once the broadcasts are found: the window opened while
                            // the guide was searched had nothing to focus, and focus stayed on the page behind.
                            androidx.compose.runtime.LaunchedEffect(Unit) {
                                androidx.compose.runtime.withFrameNanos { }
                                runCatching { firstAction.requestFocus() }
                            }
                            var first = true
                            broadcasts.broadcasts.forEach { broadcast ->
                                BroadcastLine(broadcast, now, clock24, app, store, if (first) firstAction else null)
                                first = false
                            }
                            if (broadcasts.leagueChannels.isNotEmpty()) {
                                Text(
                                    T.plebzSport.leagueChannels(sportLeagueName(sheet.league)),
                                    Modifier.padding(top = 8.dp, bottom = 2.dp),
                                    style = SportType.body,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SportType.muted,
                                )
                                broadcasts.leagueChannels.forEach { broadcast ->
                                    BroadcastLine(broadcast, now, clock24, app, store, if (first) firstAction else null)
                                    first = false
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SheetClub(team: SportTeam, league: SportLeagueUiState, crests: SportCrestFallback, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        SportCrest(team, crests, 64.dp)
        Spacer(Modifier.height(10.dp))
        Text(team.name, style = SportType.heading, color = PlezyColors.Text, textAlign = TextAlign.Center, maxLines = 2)
        league.tableRowOf(team.id)?.let { row ->
            Text("${T.plebzSport.place(row.position.toString())} · ${row.points} ${T.plebzSport.points}", style = SportType.caption, color = SportType.muted)
        }
    }
}

/** One channel: its logo, "18:15–20:55 · Konferenz" (or the programme's title), and its button at the right. */
@Composable
private fun BroadcastLine(
    broadcast: SportBroadcast,
    now: Long,
    clock24: Boolean,
    app: AppSession,
    store: SportStore,
    focus: FocusRequester?,
) {
    val channel = broadcast.channel
    val program = broadcast.program
    val begins = program?.beginsAt
    val ends = program?.endsAt
    // Live only (the user's call): no archive or from-the-start playback, only the channel as it airs.
    val onAir = program == null || (begins != null && begins <= now && (ends == null || ends > now))
    val title = when (broadcast.kind) {
        SportBroadcastKind.CONFERENCE -> T.plebzSport.conference
        else -> program?.title
    }
    // A row of its own: a quiet plate on the club colours, the logo in a fixed box so the names line up, the buttons
    // small capsules at the right edge (Plebz 2.x's television sheet); in a window too narrow for them, under the words.
    val buttons = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val first = (focus?.let { Modifier.focusRequester(it) } ?: Modifier).layoutProbe("sport.watch")
            // Plebz: one round play button whatever airs, its words for the screen reader (the user's call 2026-12-17).
            WatchButton(if (onAir) T.plebzSport.watch else T.plebzSport.watchChannel, first) { store.watch(broadcast) }
        }
    }
    val words = @Composable { modifier: Modifier ->
        Column(modifier) {
            Text(channel.displayName, style = SportType.body, fontWeight = FontWeight.SemiBold, color = PlezyColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(SportText.span(begins, ends, clock24), title?.takeIf { it.isNotBlank() }).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = SportType.body, color = SportType.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PlezyColors.SurfaceHigh).padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 60.dp, height = 34.dp), contentAlignment = Alignment.Center) {
                com.edde746.plezy.ui.livetv.ChannelLogo(app.liveTvArtwork(channel.serverId, channel.thumb, ImageKind.THUMB), Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            words(Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            buttons()
        }
    }
}

/** A broadcast's round play button at its row's right edge, on a plate in the text colour; focused, the focus fill. */
@Composable
private fun WatchButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    com.edde746.plezy.ui.components.PlezySurface(
        onClick = onClick,
        modifier = modifier.size(36.dp).semantics { contentDescription = label },
        shape = androidx.compose.foundation.shape.CircleShape,
        color = PlezyColors.Text.copy(alpha = 0.12f),
        contentColor = PlezyColors.Text,
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(PlezyIcons.PlayArrow, contentDescription = null, Modifier.size(20.dp))
    }
}
