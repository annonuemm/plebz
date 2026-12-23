package com.edde746.plezy.ui.app

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlebzLogoGeometry as Logo
import com.edde746.plezy.ui.theme.groundPicture
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Plebz: the start intro, "Lichtquelle" (the user's pick 2026-12-19). The red
 * dot lights up first, alone and close; the line grows out of it, lit by it and casting a soft shadow
 * on the wall behind, while the camera draws back; the ring that leaves the dot sets "Plebz". While the app is still
 * starting the dot breathes; once it is [ready] (and the logo stands) the room's light comes on, the ground the app
 * opens on ([room]), the logo steps back and the intro hands over ([onDone]). [skipped] (a key, a tap: [PlezyRoot]
 * reads them over the app starting underneath) brings that on at once. [onSettled] says once that the logo stands (or the
 * intro was skipped): [PlezyRoot] composes the app only then, so its first heavy frame falls on a still logo.
 *
 * Drawn per frame from one clock in frames of 60 per second ([PlebzIntroTimeline]); the wall's and the dot's glows are
 * prepared once, never a screen-sized gradient per frame (the box's GPU). With [reducedMotion] the logo stands still
 * from the start. [status] is the start's step (`StartupUiState.status`), shown under the logo while it waits.
 */
@Composable
internal fun PlebzIntro(
    ready: Boolean,
    skipped: Boolean,
    room: Color,
    reducedMotion: Boolean,
    status: String?,
    onDone: () -> Unit,
    onSettled: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var frames by remember { mutableFloatStateOf(if (reducedMotion) PlebzIntroTimeline.SETTLED else 0f) }
    var exitAt by remember { mutableStateOf<Float?>(null) }
    val isReady by rememberUpdatedState(ready)
    val isSkipped by rememberUpdatedState(skipped)
    val done by rememberUpdatedState(onDone)
    val settled by rememberUpdatedState(onSettled)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        // Black until the frames come smoothly (a cold start's first frames take hundreds of ms on the box), at most
        // WARM_UP; then the clock starts, so the ignition is seen.
        var last = withFrameNanos { it }
        val first = last
        var smooth = 0
        while (smooth < 3 && last - first < WARM_UP_NANOS && !isSkipped) {
            val now = withFrameNanos { it }
            smooth = if (now - last < SMOOTH_NANOS) smooth + 1 else 0
            last = now
        }
        var settledSaid = false
        while (true) {
            val now = withFrameNanos { it }
            // A slow frame (the app composing underneath) holds the intro back rather than letting it jump ahead.
            frames += min((now - last) / 1_000_000_000f * PlebzIntroTimeline.FPS, MAX_STEP)
            last = now
            if (!settledSaid && (isSkipped || frames >= PlebzIntroTimeline.SETTLED)) {
                settledSaid = true
                settled()
            }
            val exit = exitAt
            if (exit == null && (isSkipped || isReady && frames >= PlebzIntroTimeline.SETTLED)) exitAt = frames
            if (exit != null && frames >= exit + PlebzIntroTimeline.EXIT) {
                done()
                break
            }
        }
    }
    val paths = remember { IntroPaths() }
    val glows = remember { IntroGlows() }
    Box(
        modifier
            .fillMaxSize()
            .layoutProbe("intro", reportsFocus = false)
            // Holds the focus until the app takes it underneath, so keys reach PlezyRoot's skip from the first frame.
            .focusRequester(focus)
            .focusable(),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawIntro(frames, exitAt, room, paths, glows)
        }
        val waiting = status != null && exitAt == null && frames > PlebzIntroTimeline.SETTLED + 30f
        if (waiting) {
            Text(
                status.orEmpty(),
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 64.dp).layoutProbe("startup.status"),
                color = Color(0xFF8A8C91),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val WARM_UP_NANOS = 1_500_000_000L
private const val SMOOTH_NANOS = 34_000_000L

/** The most the clock moves in one frame, in frames: a long frame slows the intro down instead of skipping it. */
private const val MAX_STEP = 2f

/** Plebz: the intro's timeline in frames of 60 per second. */
internal object PlebzIntroTimeline {
    const val FPS = 60f
    const val IGNITE = 12f
    const val ALONE = 46f
    const val LINE_END = 118f
    const val WORD = 112f
    const val RING = 54f

    /** The logo stands, the word set: the earliest the room's light comes on, the app ready. */
    const val SETTLED = 160f

    /** From the room's light coming on to the hand-over. */
    const val EXIT = 46f
}

/** Where the lockup stands on a [width] x [height] screen: mark units to pixels ([u]) and its origin ([x0], [y0]). */
internal class IntroLayout(val width: Float, val height: Float) {
    val ws = 0.5f * MARK_HEIGHT / Logo.CAP
    val wordX = Logo.RIGHT + 0.24f * MARK_HEIGHT - Logo.WORD_LEFT * ws
    val baseline = MARK_MIDDLE + 0.5f * MARK_HEIGHT / 2f
    private val total = (Logo.RIGHT - Logo.LEFT) + 0.24f * MARK_HEIGHT + (Logo.WORD_RIGHT - Logo.WORD_LEFT) * ws

    /** The mark 250/1080 of the screen's height, as in the drafts; narrower screens fit the whole lockup in 82 %. */
    val u = min(height * 250f / 1080f / MARK_HEIGHT, width * 0.82f / total)
    val x0 = (width - total * u) / 2f - Logo.LEFT * u
    val y0 = height / 2f - MARK_MIDDLE * u
    val dot = Offset(x0 + Logo.DOT_X * u, y0 + Logo.DOT_Y * u)

    /** How far the word ring runs from the dot to clear the word. */
    val reach = Logo.WORD_RIGHT * ws + wordX - Logo.DOT_X + 40f

    private companion object {
        const val MARK_HEIGHT = 131f
        const val MARK_MIDDLE = 52f
    }
}

private class IntroPaths {
    val fromDot: Path = PathParser().parsePathString(Logo.MARK_FROM_DOT).toPath()
    val mark: Path = PathParser().parsePathString(Logo.MARK).toPath()
    val glyphs: List<Path> = Logo.word.map { PathParser().parsePathString(it.path).toPath() }
    val measure = PathMeasure().apply { setPath(fromDot, false) }
    val length = measure.length
    val segment = Path()
}

/** The wall's and the dot's glows, prepared once as small pictures and drawn scaled. */
private class IntroGlows {
    val wall: ImageBitmap = radial(256, listOf(0f to 0.15f, 0.3f to 0.05f, 1f to 0f))
    val halo: ImageBitmap = radial(128, listOf(0f to 0.6f, 0.35f to 0.18f, 1f to 0f))

    private fun radial(px: Int, stops: List<Pair<Float, Float>>): ImageBitmap {
        val image = ImageBitmap(px, px)
        val canvas = androidx.compose.ui.graphics.Canvas(image)
        val c = px / 2f
        val paint = Paint().apply {
            shader = RadialGradientShader(Offset(c, c), c, stops.map { RED.copy(alpha = it.second) }, stops.map { it.first })
        }
        canvas.drawRect(0f, 0f, px.toFloat(), px.toFloat(), paint)
        return image
    }
}

private val RED = Color(0xFFFF5C5C)
private val INK = Color(0xFFF3F4F6)
private val BezierLine = CubicBezierEasing(0.6f, 0f, 0.2f, 1f)
private val BezierGrow = CubicBezierEasing(0.55f, 0f, 0.25f, 1f)
private val OutCubic = Easing { 1f - (1f - it).pow(3) }
private val InCubic = Easing { it * it * it }
private val InOutQuad = Easing { if (it < 0.5f) 2f * it * it else 1f - (-2f * it + 2f).pow(2) / 2f }

private fun prog(f: Float, a: Float, b: Float, easing: Easing): Float = easing.transform(((f - a) / (b - a)).coerceIn(0f, 1f))

/** A damped settle [t] frames after an impact: 1 at rest. */
private fun settle(t: Float, depth: Float): Float = if (t < 0f) 1f else 1f - depth * exp(-t / 5f) * cos(t * 0.5f)

private fun backOut(t: Float, s: Float = 2.2f): Float {
    val x = t - 1f
    return 1f + (s + 1f) * x * x * x + s * x * x
}

private fun DrawScope.drawIntro(f: Float, exitAt: Float?, room: Color, paths: IntroPaths, glows: IntroGlows) {
    val t = PlebzIntroTimeline
    val layout = IntroLayout(size.width, size.height)
    val x = exitAt?.let { f - it } ?: -1f
    val roomOn = if (x >= 0f) prog(x, 0f, 30f, InOutQuad) else 0f
    val fade = if (x >= 0f) prog(x, 14f, 36f, InCubic) else 0f
    val handOver = if (x >= 0f) prog(x, 34f, t.EXIT, InOutQuad) else 0f
    val whole = 1f - handOver
    drawRect(Color.Black, alpha = whole)
    if (roomOn > 0f) {
        val ground = groundPicture(room, IntSize(size.width.roundToInt(), size.height.roundToInt()))
        if (ground != null) {
            drawImage(ground, alpha = roomOn * whole)
        } else {
            drawRect(room, alpha = roomOn * whole)
        }
    }
    val alpha = (1f - fade) * whole
    if (alpha <= 0f) return

    // The dot: ignition with an overshoot, then a quiet breath while the app is still starting.
    val dotScale = when {
        f < t.IGNITE -> 0f
        f - t.IGNITE < 8f -> backOut((f - t.IGNITE) / 8f)
        else -> settle(f - t.IGNITE - 8f, 0.08f)
    } * (1f + breath(f, exitAt))
    val flash = if (f >= t.IGNITE) exp(-(f - t.IGNITE) / 10f) else 0f
    val grow = prog(f, t.ALONE, t.LINE_END, BezierGrow)
    val flat = prog(f, 150f, 230f, InOutQuad)
    val wall = min(1f, dotScale) * (1f - 0.55f * roomOn)
    val lead = if (f >= t.WORD) Logo.DOT_R + layout.reach * OutCubic.transform(((f - t.WORD) / t.RING).coerceIn(0f, 1f)) else 0f

    // The camera: close on the dot, drawing back to the lockup as the line grows.
    val e = prog(f, t.ALONE - 6f, t.LINE_END + 6f, BezierLine)
    val z = 2.4f + (1f - 2.4f) * e
    val focusX = layout.dot.x + (size.width / 2f - layout.dot.x) * e
    val focusY = layout.dot.y + (size.height / 2f - layout.dot.y) * e
    val stepBack = 1f - 0.03f * fade
    withTransform({
        scale(stepBack, stepBack, Offset(size.width / 2f, size.height / 2f))
        translate(size.width / 2f, size.height / 2f)
        scale(z, z, Offset.Zero)
        translate(-focusX, -focusY)
        translate(layout.x0, layout.y0)
        scale(layout.u, layout.u, Offset.Zero)
    }) {
        val dot = Offset(Logo.DOT_X, Logo.DOT_Y)
        // The wall the dot lights.
        if (wall > 0f) drawGlow(glows.wall, dot, 460f, wall * alpha)
        if (f < PlebzIntroTimeline.ALONE) prime(paths, dot, layout)
        if (grow > 0f) {
            val weight = Logo.STROKE * (0.3f + 0.7f * OutCubic.transform(min(1f, grow / 0.15f)))
            val emerge = min(1f, grow / 0.05f)
            paths.segment.reset()
            paths.measure.getSegment(0f, grow * paths.length, paths.segment, true)
            // The shadow the line casts on the wall: the line pushed away from the lamp, soft.
            val shadow = 0.85f * (1f - roomOn) * emerge * alpha
            if (shadow > 0f) {
                withTransform({ scale(1.09f, 1.09f, dot) }) {
                    for ((extra, a) in listOf(20f to 0.12f, 12f to 0.16f, 5f to 0.22f, 0f to 0.3f)) {
                        drawPath(paths.segment, Color.Black, alpha = a * shadow, style = Stroke(weight + extra, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            // The line, lit by the dot: warm and bright beside it, falling off away from it.
            if (flat < 1f) {
                drawPath(
                    paths.segment,
                    Brush.radialGradient(
                        0f to Color(0xFFFFD9D9), 0.16f to Color.White, 0.55f to Color(0xFFC4C6CA), 1f to Color(0xFF5E6065),
                        center = dot, radius = 170f,
                    ),
                    alpha = emerge * alpha,
                    style = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        if (flat > 0f) drawPath(paths.mark, INK, alpha = flat * alpha, style = Stroke(Logo.STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawRings(f, exitAt, layout, alpha)
        drawWord(lead, flat, layout, paths, alpha)
        // The dot itself: its halo, its lit core.
        if (dotScale > 0f) {
            drawGlow(glows.halo, dot, Logo.DOT_R * (3.2f + 4f * flash), (0.55f + 0.45f * flash) * (1f - 0.6f * roomOn) * min(1f, dotScale) * alpha)
            val r = Logo.DOT_R * dotScale
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFFF9A9A), 0.55f to RED, 1f to Color(0xFFE84848),
                    center = Offset(dot.x - 0.16f * r, dot.y - 0.24f * r), radius = 1.4f * r,
                ),
                radius = r,
                center = dot,
                alpha = alpha,
            )
        }
    }
}

/**
 * Each kind of paint the line, its shadow and the word will use, drawn all but invisibly while the screen is still black
 * and the dot alone: the GPU builds its programs then, not as the line sets off (that stood the picture still for
 * about ¾ s on the box, 2026-12-20).
 */
private fun DrawScope.prime(paths: IntroPaths, dot: Offset, layout: IntroLayout) {
    val faint = 0.004f
    val stroke = Stroke(Logo.STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
    paths.segment.reset()
    paths.measure.getSegment(0f, 2f, paths.segment, true)
    withTransform({ scale(1.09f, 1.09f, dot) }) {
        drawPath(paths.segment, Color.Black, alpha = faint, style = Stroke(Logo.STROKE + 12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawPath(
        paths.segment,
        Brush.radialGradient(0f to Color(0xFFFFD9D9), 0.16f to Color.White, 0.55f to Color(0xFFC4C6CA), 1f to Color(0xFF5E6065), center = dot, radius = 170f),
        alpha = faint,
        style = stroke,
    )
    drawPath(paths.segment, INK, alpha = faint, style = stroke)
    drawCircle(RED, Logo.DOT_R + 4f, dot, alpha = faint, style = Stroke(2f))
    withTransform({
        translate(layout.wordX, layout.baseline)
        scale(layout.ws, layout.ws, Offset.Zero)
    }) {
        val glyph = paths.glyphs[0]
        drawPath(glyph, Brush.radialGradient(0f to Color.White, 1f to Color(0xFF7A7C81), center = Offset.Zero, radius = 380f / layout.ws), alpha = faint)
        drawPath(glyph, INK, alpha = faint)
    }
}

/** The dot's breath while the app is still starting: a slow swell every 1.5 s. */
private fun breath(f: Float, exitAt: Float?): Float {
    val w = f - PlebzIntroTimeline.SETTLED
    if (w <= 0f || exitAt != null) return 0f
    return 0.06f * max(0f, sin((w % 90f) / 90f * kotlin.math.PI.toFloat())).pow(2)
}

/** [image] (a prepared glow) over a circle of [radius] round [center], scaled smoothly, never in whole-pixel steps. */
private fun DrawScope.drawGlow(image: ImageBitmap, center: Offset, radius: Float, alpha: Float) {
    if (alpha <= 0f) return
    withTransform({
        translate(center.x, center.y)
        scale(2f * radius / image.width, 2f * radius / image.height, Offset.Zero)
    }) {
        drawImage(image, topLeft = Offset(-image.width / 2f, -image.height / 2f), alpha = alpha.coerceIn(0f, 1f))
    }
}

/** The ring that sets the word as the line closes, a fainter one after it, and while waiting a faint ring now and then. */
private fun DrawScope.drawRings(f: Float, exitAt: Float?, layout: IntroLayout, alpha: Float) {
    val dot = Offset(Logo.DOT_X, Logo.DOT_Y)
    val since = f - PlebzIntroTimeline.WORD
    for ((delay, scale, life, strength) in listOf(listOf(0f, 1f, 54f, 0.5f), listOf(8f, 0.75f, 50f, 0.25f))) {
        val u = (since - delay) / life
        if (u < 0f || u > 1f) continue
        drawCircle(
            RED,
            radius = Logo.DOT_R + layout.reach * scale * OutCubic.transform(u),
            center = dot,
            alpha = (1f - u).pow(1.6f) * strength * alpha,
            style = Stroke(2.2f - 1.6f * u),
        )
    }
    val w = f - PlebzIntroTimeline.SETTLED
    if (w > 0f && exitAt == null) {
        val idle = (w % 90f) / 70f
        if (idle <= 1f) {
            drawCircle(RED, radius = Logo.DOT_R + 36f * OutCubic.transform(idle), center = dot, alpha = 0.25f * (1f - idle).pow(1.5f) * alpha, style = Stroke(1.3f))
        }
    }
}

/** "Plebz", each letter set as the ring passes it, lit by the dot until the logo turns even ([flat]). */
private fun DrawScope.drawWord(lead: Float, flat: Float, layout: IntroLayout, paths: IntroPaths, alpha: Float) {
    if (lead <= 0f) return
    val lit = Brush.radialGradient(
        0f to Color.White, 0.45f to Color(0xFFD6D8DB), 1f to Color(0xFF7A7C81),
        center = Offset((Logo.DOT_X - layout.wordX) / layout.ws, (Logo.DOT_Y - layout.baseline) / layout.ws),
        radius = 380f / layout.ws,
    )
    Logo.word.forEachIndexed { i, glyph ->
        val mid = layout.wordX + (glyph.left + glyph.right) / 2f * layout.ws - Logo.DOT_X
        val p = OutCubic.transform(((lead - mid + 30f) / 70f).coerceIn(0f, 1f))
        if (p <= 0f) return@forEachIndexed
        withTransform({
            translate(layout.wordX, layout.baseline)
            scale(layout.ws, layout.ws, Offset.Zero)
            translate(0f, (1f - p) * 9f)
        }) {
            if (flat < 1f) drawPath(paths.glyphs[i], lit, alpha = p * (1f - flat) * alpha)
            if (flat > 0f) drawPath(paths.glyphs[i], INK, alpha = p * flat * alpha)
        }
    }
}
