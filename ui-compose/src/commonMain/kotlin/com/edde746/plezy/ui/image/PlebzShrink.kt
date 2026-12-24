package com.edde746.plezy.ui.image

import coil3.request.Options
import coil3.size.Dimension
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Plebz: how an image much larger than its place on screen gets there without losing pixels: decoded at 1/[sample],
 * then halved [halvings] times (each pixel the average of four), then drawn to the size, less than twice smaller.
 */
internal data class PlebzShrink(val sample: Int, val halvings: Int)

/**
 * The way from a [width] × [height] image to [targetWidth] × [targetHeight]. [codecAverages]: the codec itself shrinks
 * by 2, 4 and 8 with every pixel counted (JPEG); any other (PNG) keeps one pixel in several when sampled, so it is
 * decoded whole, unless that takes more than [MAX_WHOLE_PIXELS].
 */
internal fun plebzShrink(width: Int, height: Int, targetWidth: Int, targetHeight: Int, codecAverages: Boolean): PlebzShrink {
    fun covers(by: Int) = width / by >= targetWidth && height / by >= targetHeight
    var sample = 1
    if (codecAverages) {
        while (sample < 8 && covers(sample * 2)) sample *= 2
    } else {
        while (width.toLong() / sample * (height / sample) > MAX_WHOLE_PIXELS && covers(sample * 2)) sample *= 2
    }
    var halvings = 0
    while (covers(sample shl (halvings + 1))) halvings++
    return PlebzShrink(sample, halvings)
}

/** 12 megapixels, 48 MB decoded: above any poster, crest or logo seen; a full 4K picture still decodes whole. */
private const val MAX_WHOLE_PIXELS = 12_000_000L

/**
 * Plebz: the part of a memory cache key that says about how large the image was decoded. Without it a picture held for
 * a larger place (a channel's logo in "Jetzt live") serves a smaller one too (the guide's), and the GPU shrinks it by
 * dropping pixels. One step is a quarter larger than the last, so places of nearly one size still share a picture.
 */
internal fun plebzSizeStep(options: Options): String {
    val sides = listOf(options.size.width, options.size.height).filterIsInstance<Dimension.Pixels>().map { it.px }
    val longest = sides.maxOrNull() ?: return ""
    return "#" + (ln(max(longest, 1).toDouble()) / ln(SIZE_STEP)).roundToInt()
}

private const val SIZE_STEP = 1.25
