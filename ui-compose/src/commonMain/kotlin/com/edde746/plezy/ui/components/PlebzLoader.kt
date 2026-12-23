package com.edde746.plezy.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.PlebzLogoGeometry as Logo
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow

/**
 * Plebz's loading animation, in place of Material's spinners everywhere (the user's call 2026-12-19):
 * the logo's line writes itself in [color] over a faint trace of itself, the red
 * dot lands on its end with a small settle, holds, then the line runs on into the dot and both go, every 1.6 s. Indeterminate
 * (its semantics say so, as the spinners' did). [color] defaults to the content colour, [dot] to live red.
 */
@Composable
fun PlebzLoader(modifier: Modifier = Modifier, color: Color = Color.Unspecified, dot: Color = Color.Unspecified) {
    val ink = if (color.isSpecified) color else LocalContentColor.current
    val red = if (dot.isSpecified) dot else LocalPlezyColors.current.live
    val clock by rememberInfiniteTransition(label = "loader").animateFloat(
        initialValue = 0f,
        targetValue = LOOP,
        animationSpec = infiniteRepeatable(tween((LOOP / 60f * 1000f).toInt(), easing = LinearEasing), RepeatMode.Restart),
        label = "loader frame",
    )
    val line = remember { LoaderLine() }
    Canvas(modifier.size(48.dp).progressSemantics()) {
        drawLoader(clock, ink, red, line)
    }
}

/** One loop in frames of 60 per second. */
private const val LOOP = 96f

private class LoaderLine {
    val path: Path = PathParser().parsePathString(Logo.MARK).toPath()
    val measure = PathMeasure().apply { setPath(path, false) }
    val length = measure.length
    val segment = Path()
}

private val Write = CubicBezierEasing(0.65f, 0f, 0.25f, 1f)
private val InCubic = Easing { it * it * it }
private val InQuad = Easing { it * it }
private val InOutCubic = Easing { if (it < 0.5f) 4f * it * it * it else 1f - (-2f * it + 2f).pow(3) / 2f }

private fun prog(f: Float, a: Float, b: Float, easing: Easing) = easing.transform(((f - a) / (b - a)).coerceIn(0f, 1f))

private fun DrawScope.drawLoader(f: Float, ink: Color, red: Color, line: LoaderLine) {
    // The mark's box with a little room (118 x 132 units), fitted by its height and centred.
    val u = min(size.height / 132f, size.width / 118f)
    val stroke = Stroke(Logo.STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
    withTransform({
        translate((size.width - 118f * u) / 2f + 14.5f * u, (size.height - 132f * u) / 2f + 14.5f * u)
        scale(u, u, Offset.Zero)
    }) {
        val centre = Offset(Logo.DOT_X, Logo.DOT_Y)
        drawPath(line.path, ink, alpha = 0.1f, style = stroke)
        drawCircle(ink, Logo.DOT_R, centre, alpha = 0.1f)
        val write = prog(f, 0f, 40f, Write)
        val leave = prog(f, 76f, 92f, InOutCubic)
        if (write > 0f && leave < 1f) {
            line.segment.reset()
            line.measure.getSegment(leave * line.length, write * line.length, line.segment, true)
            drawPath(line.segment, ink, style = stroke)
        }
        val land = prog(f, 38f, 50f, InCubic)
        val scale = if (f < 50f) 2.4f - 1.4f * land else 1f - 0.12f * exp(-(f - 50f) / 5f) * cos((f - 50f) * 0.5f)
        val shown = if (f < 38f) 0f else (if (f < 50f) land else 1f) * (1f - prog(f, 86f, 95f, InQuad))
        if (shown > 0f) drawCircle(red, Logo.DOT_R * scale, centre, alpha = shown)
    }
}
