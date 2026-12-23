package com.edde746.plezy.ui.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.ui.probe.layoutProbe
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * Plebz: the start film's stagings, one per screen shape, in
 * pixels. A screen shows its film filled, never with bars; [safeWidth] is the middle share of the width that has to stay
 * in sight for the logo.
 */
enum class PlebzIntroFilm(val width: Int, val height: Int, private val safeWidth: Float) {
    WIDE(1920, 1080, 0.6f),
    TABLET_WIDE(1728, 1080, 0.65f),
    TABLET_TALL(1080, 1728, 0.8f),
    TALL(886, 1920, 0.88f),
    ;

    val aspect: Float get() = width.toFloat() / height

    companion object {
        /** The film nearest in shape to a [width] x [height] screen that keeps its whole logo in sight there. */
        fun of(width: Float, height: Float): PlebzIntroFilm {
            val screen = width / height
            return entries.sortedBy { abs(ln(it.aspect / screen)) }.firstOrNull { min(1f, screen / it.aspect) >= it.safeWidth } ?: TALL
        }
    }
}

/**
 * Plebz: the start intro as a film ("Welten", 2026-12-22): a turning brain is wrung into the logo's red dot, and every cut
 * carries the one movement on into another art style; at [christmas] through a wintry set of them, the dot a bauble.
 * Played silently by the platform ([PlezyPlatform.StartFilm]) in the staging for the screen's shape. It ends on the standing logo and holds it until the app is [ready], then fades into the
 * app; [skipped] fades at once. [onSettled] says once that the logo stands (or the film was skipped): the app composes
 * only then. [onFailed] where no picture came within [START_LIMIT]: the caller plays [PlebzIntro] instead.
 */
@Composable
internal fun PlebzIntroFilmPlayer(
    platform: PlezyPlatform,
    ready: Boolean,
    skipped: Boolean,
    christmas: Boolean,
    status: String?,
    onDone: () -> Unit,
    onSettled: () -> Unit,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var started by remember { mutableStateOf(false) }
    var standing by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    val level = remember { Animatable(1f) }
    val focus = remember { FocusRequester() }
    val done by rememberUpdatedState(onDone)
    val settled by rememberUpdatedState(onSettled)
    val failed by rememberUpdatedState(onFailed)
    val leaving = skipped || standing && ready
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(started) {
        if (!started) {
            delay(START_LIMIT)
            if (!skipped) failed()
        } else {
            // A film that stalls midway never holds the app back.
            delay(LENGTH_LIMIT)
            standing = true
        }
    }
    LaunchedEffect(skipped || standing) {
        if (!skipped && !standing) return@LaunchedEffect
        settled()
        delay(STATUS_AFTER)
        waiting = true
    }
    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        level.animateTo(0f, tween(FADE_MILLIS, easing = FastOutSlowInEasing))
        done()
    }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = level.value }
            .background(Color.Black)
            .layoutProbe("intro", reportsFocus = false)
            // Holds the focus until the app takes it underneath, so keys reach PlezyRoot's skip from the first frame.
            .focusRequester(focus)
            .focusable(),
    ) {
        // The staging the film began with stays, whatever the window does meanwhile.
        val film = remember { PlebzIntroFilm.of(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()) }
        platform.StartFilm(
            film = film,
            christmas = christmas,
            onStarted = { started = true },
            onStanding = { standing = true },
            onFailed = { if (started) standing = true else failed() },
            modifier = Modifier.fillMaxSize(),
        )
        if (waiting && status != null && !leaving) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 64.dp)) {
                Text(status, Modifier.fillMaxWidth().layoutProbe("startup.status"), color = Color(0xFFB4B6BB), fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

private val START_LIMIT = 2.seconds
private val LENGTH_LIMIT = 8.seconds
private val STATUS_AFTER = 500.milliseconds
private const val FADE_MILLIS = 600
