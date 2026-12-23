package com.edde746.plezy.ui.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Plebz: grounds drawn once into a picture and then only copied (performance audit 2026-12-18 on a TV box). A
 * screen-sized gradient costs that box's GPU some 25 ms on every frame it is drawn live, and the spotlight's ground,
 * veils and mask were six of them: Home stood at 200 ms a frame while a row was walked, 18 ms without them. A picture of
 * the same gradients, scaled up with bilinear filtering, is one cheap copy. Plebz 2.x found and fixed the same
 * (PreparedGrounds, 2026-10-15).
 */

/**
 * [draw] painted once on the CPU into a picture [scale] times [size] (at least 1×1), with the density scaled alike, so
 * gradients sized from the scope's size and from dp come out as they would at full size. Smooth grounds only: the
 * picture is scaled up again by [drawPrepared].
 */
internal fun preparedImage(
    size: Size,
    density: Density,
    layoutDirection: LayoutDirection,
    scale: Float = PREPARED_SCALE,
    draw: DrawScope.() -> Unit,
): ImageBitmap {
    val width = max(1, ceil(size.width * scale).toInt())
    val height = max(1, ceil(size.height * scale).toInt())
    val image = ImageBitmap(width, height)
    val scaled = Density(density.density * width / size.width.coerceAtLeast(1f), density.fontScale)
    CanvasDrawScope().draw(scaled, layoutDirection, Canvas(image), Size(width.toFloat(), height.toFloat()), draw)
    return image
}

/** [image] from [preparedImage] stretched over the scope with bilinear filtering. */
internal fun DrawScope.drawPrepared(image: ImageBitmap, alpha: Float = 1f, blendMode: BlendMode = BlendMode.SrcOver) {
    drawImage(
        image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        blendMode = blendMode,
        filterQuality = FilterQuality.Low,
    )
}

/**
 * The bilinear blend between four corner colours over the scope, as one copy of a 2×2 picture: drawn at twice the
 * scope's size from half of it before its start, so with bilinear filtering the texel centres fall on the corners and
 * the colours run straight between them.
 */
internal fun DrawScope.drawCornerBlend(corners: CornerBlend, alpha: Float = 1f) {
    val width = size.width.roundToInt()
    val height = size.height.roundToInt()
    clipRect {
        drawImage(
            corners.image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(2, 2),
            dstOffset = IntOffset(-width / 2, -height / 2),
            dstSize = IntSize(width * 2, height * 2),
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }
}

/** A 2×2 picture of four corner colours for [drawCornerBlend], painted again only when a colour changes. */
internal class CornerBlend {
    private var colours: List<Color>? = null
    private var picture: ImageBitmap? = null
    private val paint = Paint().apply { blendMode = BlendMode.Src }

    /** The picture last [set]. */
    val image: ImageBitmap get() = picture ?: set(Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent)

    fun set(topLeft: Color, topRight: Color, bottomRight: Color, bottomLeft: Color): ImageBitmap {
        val wanted = listOf(topLeft, topRight, bottomRight, bottomLeft)
        picture?.let { if (wanted == colours) return it }
        // A new picture each time: the one drawn last may still be on its way to the GPU.
        val image = ImageBitmap(2, 2)
        val canvas = Canvas(image)
        fun pixel(x: Int, y: Int, colour: Color) {
            paint.color = colour
            canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
        }
        pixel(0, 0, topLeft)
        pixel(1, 0, topRight)
        pixel(1, 1, bottomRight)
        pixel(0, 1, bottomLeft)
        colours = wanted
        picture = image
        return image
    }
}

/** Prepared grounds are painted at a quarter of their size: smooth gradients lose nothing scaled up again. */
internal const val PREPARED_SCALE = 0.25f

/** [draw] prepared ([preparedImage]) for the size of the scope it is asked from, painted again only when that changes. */
internal class PreparedBySize(private val draw: DrawScope.() -> Unit) {
    private var size: Size? = null
    private var image: ImageBitmap? = null

    fun of(scope: DrawScope): ImageBitmap {
        image?.let { if (size == scope.size) return it }
        return preparedImage(scope.size, scope, scope.layoutDirection, draw = draw).also {
            image = it
            size = scope.size
        }
    }
}
