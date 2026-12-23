package com.edde746.plezy.image

import com.edde746.plezy.plex.UltraBlurColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Plebz: grounds in a picture's colours where the server gives none ("Hintergrund in Posterfarben"): a game's in its
// clubs' colours (Plebz 2.x's liveNowGameGround), a streaming service's or studio's in its logo's.

/** [argb] as a calm ground: its hue, saturation at most 0.85, lightness [lightness] (Plebz 2.x's `ClubColourGround.flatColour`). */
fun flatGroundColour(argb: Int, lightness: Float = 0.24f): Int {
    val (h, s, _) = hsl(argb)
    return fromHsl(h, min(s, 0.85f), lightness)
}

/** A game's ground: the home club's colour on the start side, the away club's on the end side, [plain] for one without. */
fun gameGround(home: Int?, away: Int?, plain: Int): UltraBlurColors? {
    if (home == null && away == null) return null
    val start = home?.let(::flatGroundColour) ?: plain
    val end = away?.let(::flatGroundColour) ?: plain
    return UltraBlurColors(topLeft = start, topRight = end, bottomRight = end, bottomLeft = start)
}

/**
 * A logo's ground: its main colour on the end side (where the spotlight's picture stands), its second colour (or the
 * main one, darker) on the start side. Null for a logo without colour (a white or black mark), which keeps the plain ground.
 */
fun logoGround(colours: List<Int>): UltraBlurColors? {
    val main = colours.firstOrNull() ?: return null
    val end = flatGroundColour(main)
    val start = colours.getOrNull(1)?.let { flatGroundColour(it, 0.18f) } ?: flatGroundColour(main, 0.14f)
    return UltraBlurColors(topLeft = start, topRight = end, bottomRight = end, bottomLeft = start)
}

/**
 * The colours a logo is made of, the most used first, at most two: opaque pixels with colour enough (saturation 0.3 on,
 * neither near black nor near white), grouped by hue in 24 steps, each group's average. A second colour counts only with at
 * least a quarter of the first's weight and a hue at least 30° away. Empty when under 4 % of the visible pixels have colour.
 * [pixels] ARGB, read every [stride]th pixel in both directions.
 */
fun logoColours(pixels: IntArray, width: Int, height: Int, stride: Int = 2): List<Int> {
    val weight = FloatArray(BINS)
    val red = FloatArray(BINS)
    val green = FloatArray(BINS)
    val blue = FloatArray(BINS)
    var visible = 0
    var coloured = 0
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            val p = pixels[y * width + x]
            if ((p ushr 24) >= 200) {
                visible++
                val (h, s, l) = hsl(p)
                if (s >= 0.3f && l in 0.12f..0.9f) {
                    coloured++
                    val bin = ((h / 360f) * BINS).toInt().coerceIn(0, BINS - 1)
                    val w = s
                    weight[bin] += w
                    red[bin] += ((p shr 16) and 0xFF) * w
                    green[bin] += ((p shr 8) and 0xFF) * w
                    blue[bin] += (p and 0xFF) * w
                }
            }
            x += stride
        }
        y += stride
    }
    if (visible == 0 || coloured < visible * 0.04f) return emptyList()
    // Neighbouring steps are one colour: each step counts with its two neighbours.
    val smooth = FloatArray(BINS) { i -> weight[i] + 0.5f * (weight[(i + 1) % BINS] + weight[(i + BINS - 1) % BINS]) }
    val first = smooth.indices.maxBy { smooth[it] }
    val colour = { i: Int ->
        val group = listOf((i + BINS - 1) % BINS, i, (i + 1) % BINS)
        val w = group.sumOf { weight[it].toDouble() }.toFloat()
        val r = group.sumOf { red[it].toDouble() }.toFloat() / w
        val g = group.sumOf { green[it].toDouble() }.toFloat() / w
        val b = group.sumOf { blue[it].toDouble() }.toFloat() / w
        (0xFF shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
    }
    val apart = { i: Int -> min(abs(i - first), BINS - abs(i - first)) >= 2 }
    val second = smooth.indices.filter(apart).maxByOrNull { smooth[it] }?.takeIf { smooth[it] >= smooth[first] * 0.25f }
    return listOfNotNull(colour(first), second?.let(colour))
}

private const val BINS = 24

private fun hsl(argb: Int): Triple<Float, Float, Float> {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val hi = max(r, max(g, b))
    val lo = min(r, min(g, b))
    val l = (hi + lo) / 2f
    val d = hi - lo
    if (d == 0f) return Triple(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (hi) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return Triple(h, s.coerceIn(0f, 1f), l)
}

private fun fromHsl(h: Float, s: Float, l: Float): Int {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val byte = { v: Float -> ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255) }
    return (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
}
