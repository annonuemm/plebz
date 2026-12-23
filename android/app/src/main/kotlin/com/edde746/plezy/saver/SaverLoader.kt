package com.edde746.plezy.saver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.homerows.HomeRowsFiles
import com.edde746.plezy.launcher.saver.SaverPaused
import com.edde746.plezy.launcher.saver.SaverPlan
import com.edde746.plezy.launcher.saver.SaverScene
import com.edde746.plezy.log.Log
import java.io.File
import java.util.Calendar
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Plebz: a scene with everything it takes to draw it. [ground] is a little larger than the screen, to drift. */
internal class SaverFrame(
    val scene: SaverScene,
    val ground: Bitmap? = null,
    val logo: Bitmap? = null,
    val home: Bitmap? = null,
    val away: Bitmap? = null,
    val spot: SaverSpot = SaverSpot.BOTTOM_LEFT,
    val corner: SaverCorner = SaverCorner.TOP_RIGHT,
) {
    fun recycle() = listOfNotNull(ground, logo, home, away).forEach(Bitmap::recycle)
}

/**
 * Plebz: picks the screensaver's next scene and makes its pictures ready, one thread for all of it ([SaverPlan] lives
 * there alone). Dimming and the shade under the words are painted into the picture once, so a frame on screen is one
 * copy of it. [done] is called on that thread.
 */
internal class SaverLoader(private val context: Context, private val options: SaverOptions, private val width: Int, private val height: Int) {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "saver").apply { priority = Thread.MIN_PRIORITY + 1 } }
    private val unit = height / 540f
    private val use24 = DateFormat.is24HourFormat(context)
    private val plan = SaverPlan(options.shows, clock = { clockTime(it / 1000, use24) }, localHour = ::localHour)
    private val fetches = ArrayDeque<Long>()
    private var lastSpot: SaverSpot? = null
    private var lastCorner: SaverCorner? = null

    fun begin(paused: SaverPaused?) = executor.execute { plan.pause(paused) }

    /** The next scene; [skip] frees a scene made ready before and not shown. */
    fun next(done: (SaverFrame) -> Unit) = run {
        read()
        val now = System.currentTimeMillis()
        repeat(TRIES) {
            val scene = plan.next(now)
            if (scene.isClock) return@run done(SaverFrame(scene))
            prepare(scene)?.let { return@run done(it) }
        }
        done(SaverFrame(SaverScene.CLOCK))
    }

    /** The scene before; [ahead]: one more was made ready already and is given back. Null when there is none. */
    fun previous(ahead: Boolean, done: (SaverFrame?) -> Unit) = run {
        read()
        val now = System.currentTimeMillis()
        if (ahead) plan.previous(now)
        while (true) {
            val scene = plan.previous(now) ?: return@run done(null)
            prepare(scene)?.let { return@run done(it) }
        }
    }

    /** What the rows say of [id] by now; null when it no longer holds. */
    fun refresh(id: String, done: (SaverScene?) -> Unit) = run {
        read()
        done(plan.find(id, System.currentTimeMillis()))
    }

    fun close() = executor.shutdownNow().let {}

    private fun run(block: () -> Unit) {
        if (executor.isShutdown) return
        executor.execute {
            try {
                block()
            } catch (e: Exception) {
                Log.w(TAG, e) { "screensaver scene failed" }
            }
        }
    }

    private fun read() = plan.take(HomeRowsFiles.store(context).snapshot())

    private fun prepare(scene: SaverScene): SaverFrame? = try {
        when {
            scene.game != null -> {
                val home = colour(scene.game!!.home.colour, 0x3A4048)
                val away = colour(scene.game!!.away.colour, 0x2B3036)
                SaverFrame(
                    scene, hardware(clubs(home, away)),
                    home = scene.game!!.home.crest?.let { fitted(it, CREST * unit, CREST * unit) },
                    away = scene.game!!.away.crest?.let { fitted(it, CREST * unit, CREST * unit) },
                )
            }
            scene.picture != null -> picture(scene)
            else -> SaverFrame(scene)
        }
    } catch (e: Exception) {
        Log.d(TAG) { "no picture for a scene (${e.javaClass.simpleName})" }
        null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG) { "no memory for a scene" }
        null
    }

    private fun picture(scene: SaverScene): SaverFrame? {
        val source = decode(scene.picture!!, groundWidth, groundHeight) ?: return null
        val small = Bitmap.createScaledBitmap(source, SaverCalm.WIDTH, SaverCalm.HEIGHT, true)
        val pixels = IntArray(SaverCalm.WIDTH * SaverCalm.HEIGHT).also { small.getPixels(it, 0, SaverCalm.WIDTH, 0, 0, SaverCalm.WIDTH, SaverCalm.HEIGHT) }
        if (small !== source) small.recycle()
        val calm = SaverCalm(pixels)
        val spot = calm.spot(lastSpot)
        val corner = calm.corner(spot, lastCorner)
        lastSpot = spot
        lastCorner = corner

        val ground = Bitmap.createBitmap(groundWidth, groundHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(ground)
        val scale = max(groundWidth / source.width.toFloat(), groundHeight / source.height.toFloat())
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((groundWidth - source.width * scale) / 2, (groundHeight - source.height * scale) / 2)
        }
        canvas.drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        source.recycle()
        canvas.drawColor(Color.argb(((1 - calm.dim) * 255).roundToInt(), 0, 0, 0))
        val shade = Paint(Paint.DITHER_FLAG)
        val w = groundWidth.toFloat()
        val h = groundHeight.toFloat()
        shade.shader = when (spot.row) {
            0 -> LinearGradient(0f, 0f, 0f, h * SHADE, SHADED, 0, Shader.TileMode.CLAMP)
            2 -> LinearGradient(0f, h, 0f, h * (1 - SHADE), SHADED, 0, Shader.TileMode.CLAMP)
            else -> if (spot.right) LinearGradient(w, 0f, w * (1 - SHADE), 0f, SHADED, 0, Shader.TileMode.CLAMP) else LinearGradient(0f, 0f, w * SHADE, 0f, SHADED, 0, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, shade)
        return SaverFrame(scene, hardware(ground), logo = scene.logo?.let { runCatching { fitted(it, LOGO_W * unit, LOGO_H * unit) }.getOrNull() }, spot = spot, corner = corner)
    }

    /** The clubs' colours as two soft lights on black, for a game. */
    private fun clubs(home: Int, away: Int): Bitmap {
        val ground = Bitmap.createBitmap(groundWidth, groundHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(ground)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.DITHER_FLAG)
        val radius = groundHeight * 0.62f
        for ((x, colour) in listOf(groundWidth * 0.17f to home, groundWidth * 0.83f to away)) {
            paint.shader = RadialGradient(x, groundHeight / 2f, radius, colour and 0xffffff or (0x8C shl 24), colour and 0xffffff, Shader.TileMode.CLAMP)
            canvas.drawCircle(x, groundHeight / 2f, radius, paint)
        }
        return ground
    }

    private fun fitted(key: String, maxWidth: Float, maxHeight: Float): Bitmap? {
        val source = decode(key, maxWidth.roundToInt(), maxHeight.roundToInt()) ?: return null
        val scale = min(maxWidth / source.width, maxHeight / source.height)
        val made = Bitmap.createScaledBitmap(source, max(1, (source.width * scale).roundToInt()), max(1, (source.height * scale).roundToInt()), true)
        if (made !== source) source.recycle()
        return made
    }

    private fun decode(key: String, wantedWidth: Int, wantedHeight: Int): Bitmap? {
        val file = file(key) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        val options = BitmapFactory.Options()
        while (bounds.outWidth / (options.inSampleSize.coerceAtLeast(1) * 2) >= wantedWidth && bounds.outHeight / (options.inSampleSize.coerceAtLeast(1) * 2) >= wantedHeight) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        return BitmapFactory.decodeFile(file.path, options)
    }

    /** The artwork from the app's own store; from the server only [FETCHES] times an hour. */
    private fun file(key: String): File? {
        HomeRowsFiles.store(context).artFile(key)?.takeIf { it.isFile }?.let { return it }
        val now = SystemClock.elapsedRealtime()
        while (fetches.isNotEmpty() && now - fetches.first() > 3_600_000) fetches.removeFirst()
        if (fetches.size >= FETCHES) return null
        fetches.addLast(now)
        return HomeRowsFiles.art(context, key)
    }

    /** On the graphics chip, where the device can: no second copy in the app's memory. */
    private fun hardware(bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return bitmap
        val copy = runCatching { bitmap.copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: return bitmap
        bitmap.recycle()
        return copy
    }

    private val groundWidth get() = (width * OVERSIZE).roundToInt()
    private val groundHeight get() = (height * OVERSIZE).roundToInt()

    companion object {
        private const val TAG = "Saver"
        private const val TRIES = 6
        private const val FETCHES = 12
        const val OVERSIZE = 1.06f
        const val CREST = 128f
        const val LOGO_W = 340f
        const val LOGO_H = 96f
        private const val SHADE = 0.5f
        private const val SHADED = 0xB8000000.toInt()

        fun localHour(epochMillis: Long): Int = Calendar.getInstance().apply { timeInMillis = epochMillis }.get(Calendar.HOUR_OF_DAY)

        /** A club's colour, light enough to be seen on black. */
        private fun colour(rgb: Int?, fallback: Int): Int {
            val hsv = FloatArray(3)
            Color.colorToHSV((rgb ?: fallback) or (0xff shl 24), hsv)
            hsv[2] = hsv[2].coerceIn(0.4f, 0.78f)
            return Color.HSVToColor(hsv)
        }
    }
}
