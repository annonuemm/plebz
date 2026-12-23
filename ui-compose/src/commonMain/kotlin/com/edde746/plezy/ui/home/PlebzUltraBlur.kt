package com.edde746.plezy.ui.home

import com.edde746.plezy.ui.theme.LocalPlezyColors
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.edde746.plezy.ui.theme.CornerBlend
import com.edde746.plezy.ui.theme.drawCornerBlend
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.plex.UltraBlurColors
import com.edde746.plezy.plex.UltraBlurColorsOf
import com.edde746.plezy.ui.theme.LocalAppearance
import kotlinx.coroutines.delay

/** Plebz: where the TV ground of Home and Explore gets the UltraBlur colours from; null where there are none. */
val LocalUltraBlur = staticCompositionLocalOf<UltraBlurColorsOf?> { null }

/**
 * Plebz: the UltraBlur colours of [artwork] (the spotlight's picture), once focus has rested a little longer than the
 * spotlight waits ([ULTRA_BLUR_SETTLE_MS], Plebz 2.x's 400 ms in all, so scrolling a row doesn't wash the screen); null
 * while the switch is off, off a TV, or for a picture without colours (another server's, a miss).
 */
@Composable
internal fun rememberUltraBlur(artwork: Artwork?, ground: UltraBlurColors? = null): State<UltraBlurColors?> {
    val source = LocalUltraBlur.current
    val on = ultraBlurOn()
    val colors = remember { mutableStateOf<UltraBlurColors?>(null) }
    LaunchedEffect(on, artwork?.key, ground) {
        if (!on || (artwork == null && ground == null)) {
            colors.value = null
            return@LaunchedEffect
        }
        delay(ULTRA_BLUR_SETTLE_MS)
        // Plebz: colours of its own (a game's clubs, a service's logo) before the server's of a picture.
        colors.value = ground ?: artwork?.let { source?.colors(it) }
    }
    return colors
}

/**
 * Plebz: whether the TV ground takes a picture's colours ("Hintergrund in Posterfarben" on, a source for them, and only on
 * a dark ground: Monochrom's Hell, and Automatisch by day, keep their plain ground).
 */
@Composable
internal fun ultraBlurOn(): Boolean = LocalAppearance.current.ultraBlur && LocalUltraBlur.current != null && LocalPlezyColors.current.isDark

/**
 * Plebz: the ground in [colors]' four corners, blended across the screen as Plex's apps do (the four colours at the
 * corners, bilinear between them), dimmed [DIM] toward black so words and cards stand out; a new set fades over the last
 * in [FADE_MS], and the layer fades out when [colors] is null. Harness tag `home.spotlight.ultraBlur`, whose state is the
 * shown colours as hex. Returns how much of it shows (0 to 1), for the scrims over it.
 */
@Composable
internal fun UltraBlurLayer(colors: UltraBlurColors?, modifier: Modifier = Modifier): Float {
    var last by remember { mutableStateOf<UltraBlurColors?>(null) }
    if (colors != null) last = colors
    val shown by animateFloatAsState(if (colors != null) 1f else 0f, tween(FADE_MS), label = "ultraBlur")
    val target = colors ?: last ?: return 0f
    // Plebz: in greys with the artwork ([com.edde746.plezy.presentation.theme.Appearance.greyArtwork]).
    val grey = com.edde746.plezy.ui.theme.LocalAppearance.current.greyArtwork
    val tone = { argb: Int -> Color(argb).let { if (grey) plebzGrey(it) else it } }
    val topLeft by animateColorAsState(tone(target.topLeft), tween(FADE_MS), label = "ultraBlur.topLeft")
    val topRight by animateColorAsState(tone(target.topRight), tween(FADE_MS), label = "ultraBlur.topRight")
    val bottomRight by animateColorAsState(tone(target.bottomRight), tween(FADE_MS), label = "ultraBlur.bottomRight")
    val bottomLeft by animateColorAsState(tone(target.bottomLeft), tween(FADE_MS), label = "ultraBlur.bottomLeft")
    if (shown <= 0f) return 0f
    // Plebz: one copy of a 2×2 picture of the dimmed corners (PlebzPreparedImage), not three screen-sized gradients
    // and a layer of their own drawn on every frame: same blend, a fraction of the box's GPU time.
    val corners = remember { CornerBlend() }
    Box(
        modifier
            .fillMaxSize()
            .testTag("home.spotlight.ultraBlur")
            .semantics { stateDescription = if (colors == null) "" else hex(colors) }
            .drawBehind {
                val dim = { colour: Color -> lerp(colour, Color.Black, DIM) }
                corners.set(dim(topLeft), dim(topRight), dim(bottomRight), dim(bottomLeft))
                drawCornerBlend(corners, alpha = shown)
            },
    )
    return shown
}

private fun hex(colors: UltraBlurColors): String =
    listOf(colors.topLeft, colors.topRight, colors.bottomRight, colors.bottomLeft)
        .joinToString(" ") { (it and 0xFFFFFF).toString(16).padStart(6, '0') }

/** Focus rests this much longer than the spotlight's [SPOTLIGHT_SETTLE_MS] before the ground follows. */
internal const val ULTRA_BLUR_SETTLE_MS = 250L

/** Plebz 2.x's cross-fade between two sets of colours. */
private const val FADE_MS = 450

/** Plebz 2.x's dimming of the colours toward black. */
private const val DIM = 0.3f

/** Plebz: [colour] as the grey of its luminance (Rec. 709), as the artwork's grey filter draws it. */
private fun plebzGrey(colour: Color): Color {
    val l = 0.2126f * colour.red + 0.7152f * colour.green + 0.0722f * colour.blue
    return Color(l, l, l, colour.alpha)
}
