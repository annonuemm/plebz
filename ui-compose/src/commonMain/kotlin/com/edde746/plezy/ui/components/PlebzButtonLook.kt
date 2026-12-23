package com.edde746.plezy.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.edde746.plezy.ui.adaptive.LocalPlebzTvArrangement
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColorSet
import dev.edde746.focus.isFocusVisible

/**
 * Plebz: how a button is drawn (the user's call 2026-12-21, "Feinschliff"): lower
 * pills, one main action per place, material from a fine edge of light instead of grey fills. Focus is one thing on every
 * one of them: the pill opposite the ground, a hair lighter at its top, on a soft shadow. Nothing grows; a press gives
 * way a little.
 */
enum class PlebzButtonLook {
    /** The main action: on TV the place fill with an edge of light along its top, elsewhere the filled pill. */
    EDGE,

    /** Every other action with words: a hairline alone. */
    LINE,

    /** A symbol or a tab: nothing at rest but what its own colour gives. */
    BARE,
}

/** Plebz: whether buttons take [PlebzButtonLook]; Plezy's own tests, which leave its arrangement, keep Plezy's fills. */
val plebzButtons: Boolean
    @Composable @ReadOnlyComposable
    get() = LocalPlebzTvArrangement.current

/** Plebz: a button's height: in an [ActionRow] the row's, on TV [PLEBZ_BUTTON], elsewhere the control height. */
@Composable
@ReadOnlyComposable
internal fun buttonHeight(): Dp {
    val dimens = LocalPlezyDimens.current
    return dimens.actionHeight ?: if (plebzButtons && dimens.focusGrows) PLEBZ_BUTTON else dimens.controlHeight
}

/** Plebz: a button's and a glyph button's height on TV. */
internal val PLEBZ_BUTTON = 36.dp

/** Plebz: the gap between glyph buttons side by side. */
internal val PLEBZ_BUTTON_GAP = 4.dp

/** Plebz: how much of a button's content colour the watched part inside it takes ([plebzWash]). */
private const val WASH = 0.09f

/** Plebz: the watched part of a Resume button as a wash inside it, from its leading edge, in [tone]. */
internal fun Modifier.plebzWash(progress: Float?, tone: Color): Modifier = if (progress == null || progress <= 0f) {
    this
} else {
    drawBehind {
        val width = size.width * progress.coerceIn(0f, 1f)
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
        drawRect(tone.copy(alpha = tone.alpha * WASH), topLeft = Offset(left, 0f), size = Size(width, size.height))
    }
}

/** What a [PlebzButtonLook] draws with in its current state; [rest], [focus] and [press] are read while drawing. */
internal class PlebzLookState(
    val look: PlebzButtonLook,
    val rest: State<Color>,
    val focus: State<Float>,
    val press: State<Float>,
    val content: Color,
    val ring: Color?,
    /** The main action off TV: the focus gradient is its rest. */
    val filled: Boolean,
    val enabled: Boolean,
    val colors: PlezyColorSet,
)

@Composable
internal fun plebzLookState(
    look: PlebzButtonLook,
    interactions: MutableInteractionSource,
    color: Color,
    contentColor: Color,
    enabled: Boolean,
    drawnFocused: Boolean,
    ringFocus: Color?,
): PlebzLookState {
    val focusedRaw by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val focusVisible = isFocusVisible()
    val focused = enabled && (focusedRaw && focusVisible || drawnFocused)
    val colors = LocalPlezyColors.current
    val filled = look == PlebzButtonLook.EDGE && !LocalPlezyDimens.current.focusGrows
    val lit = focused && ringFocus == null
    val spec = effectMillis(if (lit) FOCUS_IN else FOCUS_OUT)
    val rest = when {
        !enabled -> Color.Transparent
        (pressed || hovered) && !lit -> colors.hoverTint.compositeOver(color)
        else -> color
    }
    val content = when {
        !enabled -> colors.textFaint
        lit || filled -> colors.onFocusFill(tv = true)
        else -> contentColor
    }
    return PlebzLookState(
        look = look,
        rest = animateColorAsState(rest, tween(spec), label = "rest"),
        focus = animateFloatAsState(if (enabled && (lit || filled)) 1f else 0f, tween(spec), label = "focus"),
        press = animateFloatAsState(if (enabled && pressed) PRESSED else 1f, tween(effectMillis(FOCUS_IN)), label = "press"),
        content = animateColorAsState(content, tween(spec), label = "content").value,
        ring = ringFocus.takeIf { focused },
        filled = filled,
        enabled = enabled,
        colors = colors,
    )
}

/** The press and the focus pill's soft shadow: outside the control's clip. */
internal fun Modifier.plebzLookOutside(state: PlebzLookState): Modifier = drawWithContent {
    val pressed = state.press.value
    // A filled main action off TV lies on the page: only what focus lifts casts a shadow.
    val lifted = if (state.filled || pressed < 1f) 0f else state.focus.value
    if (lifted > 0f) {
        val strength = (if (state.colors.isDark) SHADOW_DARK else SHADOW_LIGHT) * lifted
        val drop = 3.dp.toPx()
        // Pills laid over each other, each a little wider: a blur's falloff without its cost on a TV's GPU.
        for (step in SHADOW_SPREADS) {
            val spread = step.dp.toPx()
            val height = size.height + spread * 2
            drawRoundRect(
                Color.Black.copy(alpha = strength / SHADOW_SPREADS.size),
                topLeft = Offset(-spread, drop - spread),
                size = Size(size.width + spread * 2, height),
                cornerRadius = CornerRadius(height / 2),
            )
        }
    }
    if (pressed == 1f) drawContent() else scale(pressed) { this@drawWithContent.drawContent() }
}

/** The fill, the edge of light or the hairline, and the focus gradient over them: inside the control's clip. */
internal fun Modifier.plebzLookInside(state: PlebzLookState, shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val line = 1.dp.toPx()
    val inner = shape.createOutline(Size((size.width - line).coerceAtLeast(0f), (size.height - line).coerceAtLeast(0f)), layoutDirection, this)
    val colors = state.colors
    val focusFill = Brush.verticalGradient(if (colors.isDark) FOCUS_ON_DARK else FOCUS_ON_LIGHT, 0f, size.height)
    val edge = when {
        !state.enabled -> Brush.verticalGradient(listOf(colors.text.copy(alpha = 0.1f), colors.text.copy(alpha = 0.1f)))
        state.look == PlebzButtonLook.EDGE && colors.isDark -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.03f)), 0f, size.height)
        state.look == PlebzButtonLook.EDGE -> Brush.verticalGradient(listOf(Color.White, colors.text.copy(alpha = 0.12f)), 0f, size.height)
        else -> (if (colors.isDark) 0.2f else 0.26f).let { Brush.verticalGradient(listOf(colors.text.copy(alpha = it), colors.text.copy(alpha = it))) }
    }
    val edged = state.look != PlebzButtonLook.BARE && !(state.filled && state.enabled)
    onDrawBehind {
        val focus = state.focus.value
        val rest = state.rest.value
        if (rest.alpha > 0f && focus < 1f) drawOutline(outline, rest)
        if (edged && focus < 1f) translate(line / 2, line / 2) { drawOutline(inner, edge, alpha = 1f - focus, style = Stroke(line)) }
        if (focus > 0f) drawOutline(outline, focusFill, alpha = focus)
    }
}

private const val FOCUS_IN = 90
private const val FOCUS_OUT = 160
private const val PRESSED = 0.97f
private const val SHADOW_DARK = 0.36f
private const val SHADOW_LIGHT = 0.22f
private val SHADOW_SPREADS = floatArrayOf(-1.5f, 0.5f, 2.5f, 4.5f, 7f)
private val FOCUS_ON_DARK = listOf(Color(0xFFFFFFFF), Color(0xFFEBEDF0))
private val FOCUS_ON_LIGHT = listOf(Color(0xFF23272C), Color(0xFF17191D))
