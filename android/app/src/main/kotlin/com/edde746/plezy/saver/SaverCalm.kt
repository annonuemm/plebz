package com.edde746.plezy.saver

/** Plebz: where the screensaver's words stand on a picture. [row]: 0 top, 1 middle, 2 bottom. */
internal enum class SaverSpot(val right: Boolean, val row: Int) {
    BOTTOM_LEFT(false, 2), TOP_LEFT(false, 0), MIDDLE_LEFT(false, 1), BOTTOM_RIGHT(true, 2), TOP_RIGHT(true, 0), MIDDLE_RIGHT(true, 1);

    /** The clock's corners that keep clear of the words here: on the other side, or above or below them. */
    fun corners(): List<SaverCorner> = SaverCorner.entries.filter { it.right != right || (row != 1 && it.top != (row == 0)) }
}

internal enum class SaverCorner(val right: Boolean, val top: Boolean) { TOP_RIGHT(true, true), BOTTOM_RIGHT(true, false), TOP_LEFT(false, true), BOTTOM_LEFT(false, false) }

/**
 * Plebz: reads a picture once, as it loads, from a small copy ([WIDTH] × [HEIGHT] pixels): where it is calm enough for
 * words and clock, and how far it is dimmed so the screen stays at most [BRIGHTEST] bright on average.
 */
internal class SaverCalm(pixels: IntArray) {
    private val luma = FloatArray(pixels.size) { i ->
        val p = pixels[i]
        ((p shr 16 and 0xff) * 0.2126f + (p shr 8 and 0xff) * 0.7152f + (p and 0xff) * 0.0722f) / 255f
    }

    init {
        require(pixels.size == WIDTH * HEIGHT)
    }

    /** What the picture's brightness is multiplied by: never brighter than [FULL], less where the picture is light. */
    val dim: Float = luma.average().toFloat().let { mean -> if (mean * FULL <= BRIGHTEST) FULL else BRIGHTEST / mean }

    /** The calmest spot for the words, [last] only when nothing else will do. */
    fun spot(last: SaverSpot?): SaverSpot = SaverSpot.entries.filter { it != last }.minBy { spot ->
        val top = when (spot.row) { 0 -> 1; 1 -> 6; else -> HEIGHT - 6 }
        restlessness(if (spot.right) WIDTH - 16 else 1, top, 15, 5) + spot.ordinal * PREFERENCE
    }

    /** The clock's corner beside words at [spot]: the calmest, off a face, and rather not [last] or under the words. */
    fun corner(spot: SaverSpot, last: SaverCorner?): SaverCorner = spot.corners().minBy {
        restlessness(if (it.right) WIDTH - 6 else 1, if (it.top) 0 else HEIGHT - 3, 5, 3) + (if (it == last) AGAIN else 0f) + (if (it.right == spot.right) SAME_SIDE else 0f)
    }

    /** Light and uneven is bad ground for words: the area's mean brightness and how far its neighbours differ. */
    private fun restlessness(left: Int, top: Int, width: Int, height: Int): Float {
        var sum = 0f
        var steps = 0f
        for (y in top until top + height) for (x in left until left + width) {
            val here = luma[y * WIDTH + x]
            sum += here
            if (x > left) steps += kotlin.math.abs(here - luma[y * WIDTH + x - 1])
            if (y > top) steps += kotlin.math.abs(here - luma[(y - 1) * WIDTH + x])
        }
        return sum / (width * height) + 3 * steps / (width * height)
    }

    companion object {
        const val WIDTH = 32
        const val HEIGHT = 18
        const val BRIGHTEST = 0.35f
        private const val FULL = 0.86f

        /** Between equally calm spots the earlier one wins. */
        private const val PREFERENCE = 0.004f

        /** How much calmer a corner must be to hold the clock twice in a row, or on the words' own side. */
        private const val AGAIN = 0.06f
        private const val SAME_SIDE = 0.08f
    }
}
