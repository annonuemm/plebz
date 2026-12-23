package com.edde746.plezy.ui.sport

// Plebz: the home screen's spotlight beside a game of "Jetzt live" (the user's pick B,
// 2026-12-19): a game has no picture, so its corner shows the scoreboard of
// the Sport page's stage on the light of the clubs' colours, the channel that shows it, and the table around both clubs.

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.sport.SportText
import com.edde746.plezy.sport.SportLiveRow
import com.edde746.plezy.sport.SportSpotlightGame
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import com.edde746.plezy.ui.theme.PreparedBySize
import com.edde746.plezy.ui.theme.drawPrepared
import kotlinx.coroutines.delay
import kotlin.time.Clock

/** Plebz: what the home spotlight shows beside a "Jetzt live" game ([AppSession.plebzSportSpotlight]); none in tests. */
val LocalPlebzSportSpotlight = staticCompositionLocalOf<(suspend (cardId: String, withBroadcast: Boolean) -> SportSpotlightGame?)?> { null }

private val BOARD_WIDTH = 420.dp
private val BOARD_END = 36.dp
private val BOARD_TOP = 46.dp
private val CREST = 76.dp
private val CREST_GAP = 26.dp
private val SCORE_ROOM = 124.dp
private val DIFF_COLUMN = 38.dp
private val POINTS_COLUMN = 32.dp

/**
 * The spotlight's corner for the game [card]: drawn at once from the card (crests, score or kickoff, the clubs' light),
 * the full names, the channel and the table around both clubs fading in as they come; while the game is played it is
 * asked again every minute.
 */
@Composable
fun BoxScope.PlebzSpotlightGameBoard(card: MediaCardUi) {
    val game = card.sportGame ?: return
    val lookup = LocalPlebzSportSpotlight.current
    val clock24 = com.edde746.plezy.ui.components.use24HourClock()
    var data by remember(card.id) { mutableStateOf<SportSpotlightGame?>(null) }
    var now by remember { mutableStateOf(Clock.System.now().epochSeconds) }
    LaunchedEffect(card.id, lookup) {
        if (lookup == null) return@LaunchedEffect
        runCatching { lookup(card.id, false) }.getOrNull()?.let { data = it }
        while (true) {
            runCatching { lookup(card.id, true) }.getOrNull()?.let { data = it }
            now = Clock.System.now().epochSeconds
            if (data?.match?.isLive(now) != true) break
            delay(60_000)
        }
    }
    val match = data?.match
    val text = PlezyColors.Text
    val neutral = Color(0xFF9AA0A8)
    val homeColour = game.homeColour?.let { Color(it) } ?: neutral
    val awayColour = game.awayColour?.let { Color(it) } ?: neutral
    val light = PlezyColors.Background.luminance() > 0.5f
    val tintedGround = com.edde746.plezy.ui.home.ultraBlurOn()
    val strength = if (light) 0.22f else 0.34f
    val prepared = remember(homeColour, awayColour, strength) {
        PreparedBySize {
            val boardStart = size.width - (BOARD_END + BOARD_WIDTH).toPx()
            val inset = ((BOARD_WIDTH - (CREST * 2 + CREST_GAP * 2 + SCORE_ROOM)) / 2 + CREST / 2).toPx()
            val y = (BOARD_TOP + CREST / 2).toPx()
            val radius = 240.dp.toPx()
            listOf(homeColour to Offset(boardStart + inset, y), awayColour to Offset(size.width - BOARD_END.toPx() - inset, y)).forEach { (colour, centre) ->
                drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = strength), colour.copy(alpha = 0f)), centre, radius), radius, centre)
            }
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = size.width * 0.45f), blendMode = BlendMode.DstIn)
            drawRect(Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }
    }
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .fillMaxWidth(0.66f)
            .fillMaxHeight(0.72f)
            .layoutProbe("home.spotlight.game", reportsFocus = false)
            // Plebz: while the ground itself takes the clubs' colours, no light of its own (2.x: colours run straight
            // into each other, no glows).
            .drawBehind { if (!tintedGround) drawPrepared(prepared.of(this)) },
    ) {
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = BOARD_TOP, end = BOARD_END).width(BOARD_WIDTH),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val live = match?.isLive(now) ?: game.live
            val started = match?.let { live || it.isFinished || now >= it.kickoff } ?: game.started
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CREST_GAP)) {
                BoardCrest(match?.home?.iconUrl ?: game.homeCrest)
                Column(Modifier.width(SCORE_ROOM), horizontalAlignment = Alignment.CenterHorizontally) {
                    // Plebz: the card's score (the row's minute tick), turning to its new value at a goal.
                    TurningScore(
                        game.score,
                        style = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = if (started) 46.sp else 38.sp, fontWeight = FontWeight.Bold),
                        color = if (started) text else text.copy(alpha = 0.66f),
                    )
                    val under = when {
                        live -> "● ${T.plebzSport.live}" + (match?.let { " · ${SportText.phase(it, now)}" } ?: "")
                        match?.isFinished == true -> SportText.stateLine(match, now) ?: T.plebzSport.ended
                        match != null -> SportText.startsIn(match.kickoff, now) ?: SportText.weekday(match.kickoff)
                        else -> game.under
                    }
                    under?.let {
                        Text(it, fontSize = 11.5.sp, color = if (live) PlezyColors.Live else text.copy(alpha = 0.66f), fontWeight = if (live) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    }
                }
                BoardCrest(match?.away?.iconUrl ?: game.awayCrest)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.width(CREST * 2 + CREST_GAP * 2 + SCORE_ROOM + 40.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(match?.home?.name ?: game.homeName, match?.away?.name ?: game.awayName).forEach { name ->
                    Text(name, Modifier.width(CREST + 46.dp), fontSize = 12.sp, color = text.copy(alpha = 0.66f), textAlign = TextAlign.Center, maxLines = 2, lineHeight = 14.sp)
                }
            }
            val broadcast = data?.broadcast
            val channelAlpha by animateFloatAsState(if (broadcast != null) 1f else 0f, tween(250))
            Box(Modifier.height(26.dp).alpha(channelAlpha), contentAlignment = Alignment.Center) {
                if (broadcast != null && match != null) {
                    val begins = broadcast.program?.beginsAt
                    val onAir = live || (begins != null && begins <= now)
                    Text(
                        if (onAir || begins == null) T.plebzSport.onChannel(broadcast.channel.displayName)
                        else T.plebzSport.channelShows(broadcast.channel.displayName, SportText.time(begins, clock24)),
                        fontSize = 12.sp,
                        color = text.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val excerpt = data?.excerpt.orEmpty()
            val tableAlpha by animateFloatAsState(if (excerpt.isNotEmpty()) 1f else 0f, tween(250))
            if (excerpt.isNotEmpty()) {
                val marked = setOfNotNull(match?.home?.id, match?.away?.id)
                Column(
                    Modifier
                        .padding(top = 6.dp)
                        .width(300.dp)
                        .alpha(tableAlpha)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PlezyColors.Surface.copy(alpha = 0.9f))
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                ) {
                    excerpt.forEachIndexed { index, run ->
                        if (index > 0) Spacer(Modifier.height(7.dp))
                        run.forEach { line -> BoardTableLine(line, line.row.team.id in marked) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardCrest(url: String?) {
    // Plebz: a crest keeps its colours when the artwork turns grey.
    androidx.compose.runtime.CompositionLocalProvider(com.edde746.plezy.ui.image.LocalPlebzArtworkGreys provides false) {
        RemoteImage(
            Artwork.fixed(url),
            contentDescription = null,
            modifier = Modifier.size(CREST),
            contentScale = ContentScale.Fit,
            error = { Box(Modifier.size(CREST).clip(CircleShape).background(PlezyColors.Text.copy(alpha = 0.12f))) },
        )
    }
}

@Composable
private fun BoardTableLine(line: SportLiveRow, marked: Boolean) {
    val row = line.row
    val text = PlezyColors.Text
    Row(
        Modifier
            .fillMaxWidth()
            .height(23.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (marked) text.copy(alpha = 0.09f) else Color.Transparent)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${row.position}", Modifier.width(22.dp), fontSize = 11.sp, color = text.copy(alpha = 0.6f))
        // Plebz: the name and its marks take the room left; diff and points have fixed columns, so they end in one line.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.team.shortName,
                Modifier.weight(1f, fill = false),
                fontSize = 11.5.sp,
                fontWeight = if (marked) FontWeight.SemiBold else FontWeight.Normal,
                color = if (marked) text else text.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (line.playing) {
                Spacer(Modifier.width(5.dp))
                Box(Modifier.size(5.dp).clip(CircleShape).background(PlezyColors.Live))
            }
            if (line.moved != 0) {
                Spacer(Modifier.width(4.dp))
                Text(if (line.moved > 0) "↑" else "↓", fontSize = 10.sp, color = text.copy(alpha = 0.7f))
            }
        }
        val diff = row.goalDifference
        Text(if (diff > 0) "+$diff" else "$diff", Modifier.width(DIFF_COLUMN), fontSize = 11.sp, color = text.copy(alpha = 0.6f), textAlign = TextAlign.End, maxLines = 1)
        Text("${row.points}", Modifier.width(POINTS_COLUMN), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 1)
    }
}
