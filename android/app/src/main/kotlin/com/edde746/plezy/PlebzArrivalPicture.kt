package com.edde746.plezy

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import com.edde746.plezy.homerows.HomeRowsFiles
import com.edde746.plezy.log.Log
import kotlin.math.max

/**
 * Plebz: the picture a title was opened with ([com.edde746.plezy.ui.app.PlebzArrival]). Only the app's own home-row
 * artwork counts, named by its key; anything else an intent may carry is ignored.
 */
internal object PlebzArrivalPicture {
    const val EXTRA = "app.plebz.extra.STAGE"

    fun key(context: Context, intent: Intent): String? {
        val uri = intent.getStringExtra(EXTRA)?.let(Uri::parse) ?: return null
        val segments = uri.pathSegments
        return segments.getOrNull(1).takeIf { uri.scheme == "content" && uri.authority == HomeRowsFiles.authority(context) && segments.size == 2 && segments[0] == "art" }
    }

    fun address(context: Context, key: String): String = "content://${HomeRowsFiles.authority(context)}/art/$key"

    /** [key]'s picture with the detail page's ground over it, as a launcher's stage has it. Blocks; null where there is none. */
    fun load(context: Context, key: String): Bitmap? = runCatching {
        val file = HomeRowsFiles.art(context, key)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= WIDTH && bounds.outHeight / (sample * 2) >= HEIGHT) sample *= 2
        val source = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scale = max(WIDTH / source.width.toFloat(), HEIGHT / source.height.toFloat())
        canvas.drawColor(GROUND)
        canvas.drawBitmap(
            source,
            Matrix().apply {
                setScale(scale, scale)
                postTranslate((WIDTH - source.width * scale) / 2, (HEIGHT - source.height * scale) / 2 - HEIGHT * 0.063f)
            },
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        source.recycle()
        val w = WIDTH.toFloat()
        val h = HEIGHT.toFloat()
        fall(canvas, 0f, 0f, 0f, h * 0.15f, floatArrayOf(0.62f, 0f))
        fall(canvas, 0f, 0f, w * 0.62f, 0f, floatArrayOf(0.92f, 0.64f, 0f), floatArrayOf(0f, 0.42f, 1f))
        fall(canvas, 0f, h * 0.4f, 0f, h * 0.78f, floatArrayOf(0f, 0.5f, 1f), floatArrayOf(0f, 0.45f, 1f))
        out
    }.onFailure { Log.d("Arrival") { "No picture: ${it::class.simpleName}" } }.getOrNull()

    private fun fall(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, levels: FloatArray, stops: FloatArray? = null) {
        val colours = IntArray(levels.size) { (GROUND and 0xFFFFFF) or ((levels[it] * 255).toInt() shl 24) }
        canvas.drawPaint(Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(x0, y0, x1, y1, colours, stops, Shader.TileMode.CLAMP) })
    }

    private const val WIDTH = 1280
    private const val HEIGHT = 720
    private const val GROUND = 0xFF191C20.toInt()
}
