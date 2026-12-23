package com.edde746.plezy.ui.sport

// Plebz: the goal moment (the user's call 2026-12-19, design plan "Tor-Moment"): for ten seconds after a goal is seen a
// tile says "TOR" and its plate takes the scorer's colour; the score on a stage counts up. No sound, no window.

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import com.edde746.plezy.image.flatGroundColour
import com.edde746.plezy.sport.SportGoalWatch
import com.edde746.plezy.ui.theme.LocalPlezyColors
import kotlinx.coroutines.delay
import kotlin.time.Clock

/** Whether a goal seen at [at] (epoch seconds) is to be shown now; turns false by itself once its ten seconds are over. */
@Composable
internal fun rememberGoalShown(at: Long?): Boolean {
    var shown by remember(at) { mutableStateOf(false) }
    LaunchedEffect(at) {
        if (at == null) return@LaunchedEffect
        val left = SportGoalWatch.SHOWN * 1000 - (Clock.System.now().toEpochMilliseconds() - at * 1000)
        if (left <= 0) return@LaunchedEffect
        shown = true
        delay(left)
        shown = false
    }
    return shown
}

/**
 * A tile's plate: [rest], or while [shown] the scorer's [colour] made calm (dark on a dark ground, light on a light one,
 * so the tile's words stay readable), cross-faded in 300 ms.
 */
@Composable
internal fun goalPlate(shown: Boolean, colour: Color?, rest: Color): Color {
    val dark = LocalPlezyColors.current.isDark
    val target = if (shown && colour != null) Color(flatGroundColour(colour.toArgb(), if (dark) 0.3f else 0.86f)) else rest
    return animateColorAsState(target, tween(300), label = "goalPlate").value
}

/** [text] (a score or kickoff) that slides up to its new value when it changes, as a scoreboard turns. */
@Composable
internal fun TurningScore(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = text,
        modifier = modifier,
        transitionSpec = { (slideInVertically(tween(350)) { it } + fadeIn(tween(350))) togetherWith (slideOutVertically(tween(350)) { -it } + fadeOut(tween(200))) },
        label = "score",
    ) { shown ->
        Text(shown, style = style, color = color, maxLines = 1, softWrap = false)
    }
}
