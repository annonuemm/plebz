package com.edde746.plezy.ui.sport

// Plebz: a game of the "Jetzt live" row, drawn as the Sport page's scoreboard tile (design plan 2026-12-19): a calm plate,
// crest, score or kickoff, crest on one line, the names and "Live" or "Ende" on the next, a hairline in both clubs' colours
// at its foot. Colour names the clubs, never the state.

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.browse.SportCardGame
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.theme.PlezyColors

@Composable
fun SportGameArtwork(game: SportCardGame, modifier: Modifier) {
    val text = PlezyColors.Text
    val neutral = text.copy(alpha = 0.25f)
    val home = game.homeColour?.let { Color(it) } ?: neutral
    val away = game.awayColour?.let { Color(it) } ?: neutral
    // Plebz: the goal moment: "TOR" and the scorer's colour for ten seconds.
    val goal = rememberGoalShown(game.goalAt)
    val under = when {
        goal -> T.plebzSport.goal
        game.live -> "● ${T.plebzSport.live}"
        else -> game.under
    }
    Box(
        modifier
            .background(goalPlate(goal, if (game.goalHome) game.homeColour?.let { Color(it) } else game.awayColour?.let { Color(it) }, PlezyColors.SurfaceHigh))
            .drawBehind {
                val bar = 3.dp.toPx()
                drawRect(home, topLeft = Offset(0f, size.height - bar), size = Size(size.width / 2, bar))
                drawRect(away, topLeft = Offset(size.width / 2, size.height - bar), size = Size(size.width / 2, bar))
            },
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 4.dp).padding(bottom = 3.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        ) {
            Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { GameCrest(game.homeCrest) }
                Box(Modifier.width(GAME_MIDDLE), contentAlignment = Alignment.Center) {
                    TurningScore(
                        game.score,
                        style = androidx.compose.material3.LocalTextStyle.current.copy(
                            fontSize = if (game.started) 19.sp else 16.sp,
                            fontWeight = if (game.started) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = when {
                            game.live -> text
                            game.started -> text.copy(alpha = 0.78f)
                            else -> text.copy(alpha = 0.62f)
                        },
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { GameCrest(game.awayCrest) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GameName(game.homeName, Modifier.weight(1f))
                Box(Modifier.width(GAME_MIDDLE), contentAlignment = Alignment.Center) {
                    under?.let {
                        Text(
                            it,
                            fontSize = 9.5.sp,
                            color = when {
                                goal -> text
                                game.live -> PlezyColors.Live
                                else -> text.copy(alpha = 0.5f)
                            },
                            fontWeight = if (game.live || goal) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = if (goal) 1.2.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                GameName(game.awayName, Modifier.weight(1f))
            }
        }
    }
}

/** The room between the clubs: the score or kickoff, "Live" or "Ende" under it (the Sport page's tile keeps the same). */
private val GAME_MIDDLE = 48.dp

@Composable
private fun GameCrest(crest: String?) {
    // Plebz: a crest keeps its colours when the artwork turns grey.
    androidx.compose.runtime.CompositionLocalProvider(com.edde746.plezy.ui.image.LocalPlebzArtworkGreys provides false) {
        RemoteImage(
            Artwork.fixed(crest),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            contentScale = ContentScale.Fit,
            error = { Box(Modifier.size(28.dp).clip(CircleShape).background(PlezyColors.Text.copy(alpha = 0.12f))) },
        )
    }
}

@Composable
private fun GameName(name: String, modifier: Modifier) {
    Text(
        name,
        modifier,
        fontSize = 9.5.sp,
        color = PlezyColors.Text.copy(alpha = 0.72f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}
