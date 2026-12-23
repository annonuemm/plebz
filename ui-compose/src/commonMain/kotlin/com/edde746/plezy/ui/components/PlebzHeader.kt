package com.edde746.plezy.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import kotlin.time.Clock
import kotlinx.coroutines.delay

/** Plebz: a glyph button in the TV arrangement's header (Home's top end), as small as Plebz 2.x's. */
val PlebzHeaderGlyph = 36.dp

/**
 * Plebz: the clock at the end of the TV arrangement's header, as Plebz 2.x's: the time of day in the glyphs' ink at
 * Plebz's 22 at 1920 ([size] and [color] for the player's, larger and over the video), on the platform's 12- or
 * 24-hour clock, turning over on the minute. Harness name `plebz.clock`.
 */
@Composable
fun PlebzClock(modifier: Modifier = Modifier, size: TextUnit = 11.sp, color: Color = PlezyColors.Text.copy(alpha = 0.75f)) {
    val use24 = use24HourClock()
    var now by remember { mutableLongStateOf(Clock.System.now().epochSeconds) }
    LaunchedEffect(Unit) {
        while (true) {
            val millis = Clock.System.now().toEpochMilliseconds()
            delay(MINUTE_MILLIS - millis % MINUTE_MILLIS)
            now = Clock.System.now().epochSeconds
        }
    }
    Text(
        clockTime(now, use24),
        modifier.layoutProbe("plebz.clock", reportsFocus = false),
        style = MaterialTheme.typography.labelLarge.copy(fontSize = size, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
        color = color,
        maxLines = 1,
    )
}

/**
 * Plebz: a page header's clock, bare words on the place capsule's line (the user's call 2026-12-18; the pill of
 * 2026-12-17 is gone again).
 */
@Composable
fun PlebzHeaderClock(modifier: Modifier = Modifier) {
    val colors = com.edde746.plezy.ui.theme.LocalPlezyColors.current
    androidx.compose.foundation.layout.Box(
        modifier.height(com.edde746.plezy.ui.navigation.PlaceHeight),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { PlebzClock(size = 12.sp, color = colors.text) }
}

private const val MINUTE_MILLIS = 60_000L
