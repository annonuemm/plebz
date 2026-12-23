package com.edde746.plezy.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.edde746.plezy.ui.image.argbBitmap
import com.edde746.plezy.ui.image.toComposeBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Plebz: the ground of the dark and light Monochrom themes is not one flat colour but a soft fall of light from the top
 * start corner, sinking a little towards the bottom end, with a fine colourless grain (the user's pick "A, Hauch",
 * 2026-12-18). OLED stays plain black.
 *
 * Drawn once: the picture is computed off the main thread at the screen's pixel size, then only copied (one image draw,
 * as cheap as the flat fill). A screen-sized gradient drawn live cost a TV box some 25 ms a frame
 * (PlebzPreparedImage); the grain needs every pixel, so this one is made at full size, not a quarter.
 */

/** Whether screens draw the [plebzGround] picture; provided in the product's [AppContent], off elsewhere (tests). */
val LocalPlebzGround = compositionLocalOf { false }

/** How much lighter the top start corner, darker the bottom end, and how strong the grain (fractions of white/black). */
private class GroundLook(val lift: Float, val sink: Float, val grain: Float)

private val DarkGround = Color(0xFF191C20)
private val LightGround = Color(0xFFDEE1E5)

/** The look for [ground], or null for a ground that stays flat (OLED's black, any other). */
private fun lookFor(ground: Color): GroundLook? = when (ground) {
    DarkGround -> GroundLook(lift = 0.05f, sink = 0.03f, grain = 0.015f)
    LightGround -> GroundLook(lift = 0.045f, sink = 0.035f, grain = 0.015f)
    else -> null
}

/** [colour] as the screen's ground: the prepared picture over it where the theme has one ([LocalPlebzGround]). */
@Composable
fun Modifier.plebzGround(colour: Color): Modifier {
    val flat = background(colour)
    if (!LocalPlebzGround.current) return flat
    val look = lookFor(colour) ?: return flat
    return flat.drawBehind {
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()
        if (width <= 0 || height <= 0) return@drawBehind
        val image = PreparedGrounds.get(GroundKey(width, height, colour.toArgb()), look) ?: return@drawBehind
        drawPrepared(image)
    }
}

/**
 * Plebz: the ground [plebzGround] paints for [colour] (its picture where [picture] and the theme has one), drawn at this
 * scope's size, for what must match the screen's ground exactly (the corners over the guide's preview picture).
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPlebzGround(colour: Color, picture: Boolean) {
    val look = if (picture) lookFor(colour) else null
    val width = size.width.roundToInt()
    val height = size.height.roundToInt()
    val image = if (look != null && width > 0 && height > 0) PreparedGrounds.get(GroundKey(width, height, colour.toArgb()), look) else null
    if (image != null) drawPrepared(image) else drawRect(colour)
}

/**
 * Plebz: the window's ground picture for [colour] at the window's size [window] (the one the root's [plebzGround] paints),
 * or null where the theme keeps it flat or it is not made yet: for what must lie on the screen's ground exactly where it
 * stands, as a scroll edge does ([com.edde746.plezy.ui.navigation.scrollEdge]).
 */
internal fun groundPicture(colour: Color, window: androidx.compose.ui.unit.IntSize): ImageBitmap? {
    val look = lookFor(colour) ?: return null
    if (window.width <= 0 || window.height <= 0) return null
    return PreparedGrounds.get(GroundKey(window.width, window.height, colour.toArgb()), look)
}

/**
 * Plebz: a veil of [colour] that ends in the screen's ground exactly: [veil] draws its shape in [colour] (only its alpha
 * counts), and where the theme lays its ground picture ([LocalPlebzGround]) that very picture, as it stands under this
 * element in the window, takes the colour's place. A detail page's backdrop fading into a flat [colour] left a hard edge
 * where the lit ground of "Dunkel" took over below it (the user's report 2026-12-20).
 */
@Composable
fun Modifier.plebzGroundVeil(
    colour: Color,
    veil: androidx.compose.ui.draw.CacheDrawScope.() -> (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit),
): Modifier {
    if (!LocalPlebzGround.current || lookFor(colour) == null) return drawWithCache { val draw = veil(); onDrawBehind { draw() } }
    // Read as state while drawing, so a scrolled backdrop draws again with the picture where it now stands.
    val origin = remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    val window = remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    return onGloballyPositioned {
        origin.value = it.positionInRoot()
        window.value = it.findRootCoordinates().size
    }.drawWithCache {
        val draw = veil()
        onDrawBehind {
            val at = origin.value
            val image = if (at != null) groundPicture(colour, window.value) else null
            if (at == null || image == null) {
                draw()
                return@onDrawBehind
            }
            drawIntoCanvas { canvas ->
                canvas.saveLayer(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, size), Paint())
                draw()
                translate(-at.x, -at.y) { drawImage(image, blendMode = BlendMode.SrcIn) }
                canvas.restore()
            }
        }
    }
}

private data class GroundKey(val width: Int, val height: Int, val colour: Int)

/**
 * The pictures made so far, a few sizes at most; a missing one is made in the background and the ground redrawn. [get]
 * runs on the main thread (drawing); the background only stores the finished picture, through a snapshot.
 */
private object PreparedGrounds {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ready = mutableStateMapOf<GroundKey, ImageBitmap>()

    // Asked for, oldest first; main thread only.
    private val asked = LinkedHashSet<GroundKey>()

    fun get(key: GroundKey, look: GroundLook): ImageBitmap? {
        // Read as state: the ground draws again once its picture is there.
        ready[key]?.let { return it }
        if (!asked.add(key)) return null
        while (asked.size > MAX_GROUNDS) {
            val oldest = asked.first()
            asked.remove(oldest)
            ready.remove(oldest)
        }
        scope.launch {
            val image = argbBitmap(groundPixels(key.width, key.height, Color(key.colour), look), key.width, key.height).toComposeBitmap()
            Snapshot.withMutableSnapshot { ready[key] = image }
        }
        return null
    }

    private const val MAX_GROUNDS = 3
}

/** The ground's pixels (ARGB): [ground] lifted towards white at the top start, sunk towards black at the bottom end, grained. */
private fun groundPixels(width: Int, height: Int, ground: Color, look: GroundLook): IntArray {
    val pixels = IntArray(width * height)
    val r0 = ground.red * 255f
    val g0 = ground.green * 255f
    val b0 = ground.blue * 255f
    // A fixed seed: the same grain every time it is made.
    var seed = 7L
    for (y in 0 until height) {
        val fy = y / height.toFloat()
        for (x in 0 until width) {
            val fx = x / width.toFloat()
            val light = smooth(max(0f, 1f - hypot(fx * 0.9f, fy * 1.25f) / 1.05f))
            val shade = smooth(max(0f, 1f - hypot(1f - fx, (1f - fy) * 1.2f) / 0.95f))
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val noise = (seed / 4294967296f - 0.5f) * 2f * look.grain
            val k = look.lift * light - look.sink * shade + noise
            pixels[y * width + x] = (0xFF shl 24) or (mix(r0, k) shl 16) or (mix(g0, k) shl 8) or mix(b0, k)
        }
    }
    return pixels
}

private fun smooth(t: Float) = t * t * (3f - 2f * t)

private fun mix(channel: Float, k: Float): Int =
    (if (k >= 0f) channel + (255f - channel) * k else channel * (1f + k)).roundToInt().coerceIn(0, 255)
