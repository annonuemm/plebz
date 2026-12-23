package com.edde746.plezy.saver

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.edde746.plezy.R
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.launcher.saver.SaverGame
import com.edde746.plezy.launcher.saver.SaverOk
import com.edde746.plezy.launcher.saver.SaverPaused
import com.edde746.plezy.launcher.saver.SaverPlan
import com.edde746.plezy.launcher.saver.SaverScene
import com.edde746.plezy.settings.SaverShows
import com.edde746.plezy.strings.T
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plebz: the screensaver "Leinwand" (the user's call 2026-12-21). A picture of the libraries fills the screen and one
 * sentence says why it is there; between two pictures the screen is black but for the logo's red dot, which goes ahead
 * to where the next words will stand while their picture loads. It stays only on what is live. At night the dot is the
 * colon of a dark clock.
 *
 * Drawn by hand in the system's own views, so it can also run as Android's screensaver without the app: at most
 * [FRAME_MS] apart, one prepared picture and the words each, never two pictures over each other; the clock draws once a
 * minute. The [Host] owns the window.
 */
@SuppressLint("ViewConstructor")
internal class SaverStage(context: Context, private val options: SaverOptions, private val host: Host) : View(context) {
    interface Host {
        /** Opens [link] in the app; the stage then keeps the picture for a moment and calls [ended]. */
        fun open(link: String, picture: String?)

        /** The paused title plays on. */
        fun resume()

        /** The stage is faded away. */
        fun ended()

        /** Whether the screen shines as usual; at night it does not need to. */
        fun setBright(bright: Boolean)
    }

    private enum class Phase { ENTER, BLACK, SHOW, CLOCK, OFF, OPENING, LEAVE }

    private var phase = Phase.ENTER
    private var since = 0L
    private var loader: SaverLoader? = null
    private var frame: SaverFrame? = null
    private var ahead: SaverFrame? = null
    private var loading = false
    private var generation = 0
    private var startedAt = 0L

    /** The dot's way from [from] to [to], begun at [moveSince]; 0 while it waits. */
    private var from = PointF()
    private var to = PointF()
    private var moveSince = 0L

    /** A scene cut short fades from here on. */
    private var cutSince = 0L
    private var step: (() -> Unit)? = null

    private var clockPlace = -1
    private var clockLoops = 0
    private var nightSince = 0L
    private var hintSince = 0L
    private var hinted = false
    private var refreshedAt = 0L
    private var goalSince = 0L
    private var goalText: String? = null
    private var scoreBefore: String? = null
    private var tonights = 0
    private var running = false
    private var lastDraw = 0L

    private val use24 = DateFormat.is24HourFormat(context)
    private val inter: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.inter_variable) }.getOrNull()
    private val title = text(46f, 700, -0.02f)

    /** The title drawn last, broken into its lines. */
    private var lines: Pair<String, List<String>>? = null
    private val heading = text(34f, 700, -0.015f)
    private val line = text(19f, 500)
    private val name = text(19f, 600)
    private val clock = text(27f, 500, figures = true)
    private val time = text(26f, 700, figures = true)
    private val dateTitle = text(22f, 600)
    private val dateLine = text(16f, 500)
    private val score = text(150f, 700, -0.04f, figures = true)
    private val bigClock = text(88f, 600, -0.03f, figures = true)
    private val hint = text(15f, 600)
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glow: Bitmap by lazy(LazyThreadSafetyMode.NONE) { glowBitmap() }

    private val u get() = height / 540f

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    /** Begins, the dot leaving [start] (in this view; null: a place of its own), [paused] first. */
    fun start(paused: SaverPaused?, start: PointF?) {
        if (running) return
        running = true
        startedAt = SystemClock.uptimeMillis()
        go(Phase.ENTER)
        post {
            if (!running) return@post
            from = start ?: PointF(width * 0.1f, height * 0.8f)
            to = PointF(from.x, from.y)
            loader = SaverLoader(context.applicationContext, options, width, height).also { it.begin(paused) }
            if (!night()) load()
            Choreographer.getInstance().postFrameCallback(ticker)
        }
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(ticker)
        removeCallbacks(wake)
        generation++
        loader?.close()
        loader = null
        frame = null
        ahead = null
    }

    /** Fades away over what is under it. */
    fun leave() {
        if (phase == Phase.LEAVE || phase == Phase.OPENING) return
        host.setBright(true)
        go(Phase.LEAVE)
        wakeNow()
        animate().alpha(0f).setDuration(LEAVE_MS).withEndAction { finish() }.start()
    }

    private fun finish() {
        if (!running) return
        stop()
        host.ended()
    }

    // ---- Keys

    fun onKey(event: KeyEvent): Boolean {
        val key = SaverKey.of(event.keyCode)
        if (key == SaverKey.PASS) return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
        if (phase == Phase.LEAVE || phase == Phase.OPENING) return true
        when (key) {
            SaverKey.OPEN -> ok()
            SaverKey.PLAY -> if (frame?.scene?.ok == SaverOk.RESUME) ok() else leave()
            SaverKey.PREVIOUS, SaverKey.NEXT -> if (phase == Phase.SHOW || phase == Phase.BLACK) turn(key == SaverKey.NEXT) else leave()
            else -> leave()
        }
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) leave()
        return true
    }

    private fun ok() {
        val scene = frame?.scene?.takeIf { phase == Phase.SHOW && cutSince == 0L }
        when {
            scene == null -> leave()
            scene.ok == SaverOk.RESUME -> {
                host.resume()
                leave()
            }
            scene.link != null -> {
                go(Phase.OPENING)
                host.open(scene.link!!, scene.picture)
                postDelayed({ animate().alpha(0f).setDuration(OPENED_MS).withEndAction { finish() }.start() }, HOLD_MS)
            }
            else -> leave()
        }
    }

    private fun turn(forward: Boolean) {
        if (!hinted) {
            hinted = true
            hintSince = SystemClock.uptimeMillis()
        }
        val prepared = ahead
        ahead = null
        val wasLoading = loading
        generation++
        val turned: () -> Unit = {
            if (forward) {
                if (prepared != null) ready(prepared) else load()
            } else {
                prepared?.recycle()
                loadBefore(prepared != null || wasLoading)
            }
        }
        if (phase == Phase.SHOW) {
            step = turned
            if (cutSince == 0L) cutSince = SystemClock.uptimeMillis()
        } else {
            turned()
        }
    }

    // ---- Scenes

    private fun load() {
        val asked = ++generation
        loading = true
        loader?.next { made -> post { take(asked, made) } }
    }

    private fun loadBefore(given: Boolean) {
        val asked = ++generation
        loading = true
        loader?.previous(given) { made -> post { if (made != null) take(asked, made) else if (asked == generation) load() } }
    }

    private fun take(asked: Int, made: SaverFrame) {
        if (!running || asked != generation) return made.recycle()
        loading = false
        if (phase == Phase.SHOW) ahead = made else ready(made)
    }

    /** [made] shows as soon as the dot has gone to where its words will stand. */
    private fun ready(made: SaverFrame) {
        ahead = made
        if (phase == Phase.BLACK && moveSince == 0L) travel(made)
    }

    private fun travel(made: SaverFrame) {
        from = PointF(to.x, to.y)
        if (made.scene.isClock) nextClockPlace()
        to = anchor(made)
        moveSince = SystemClock.uptimeMillis()
    }

    private fun go(next: Phase) {
        phase = next
        since = SystemClock.uptimeMillis()
    }

    private fun night(): Boolean = options.shows != SaverShows.CLOCK && options.night && SaverPlan.isNight(SaverLoader.localHour(System.currentTimeMillis()))

    /** Moves the phases on by the clock [now]. */
    private fun advance(now: Long) {
        val age = now - since
        when (phase) {
            Phase.ENTER -> if (age >= ENTER_MS) toBlack()
            Phase.BLACK -> {
                val next = ahead
                if (night()) {
                    dropAhead()
                    toClock()
                } else if (moveSince != 0L && now - moveSince >= MOVE_MS && next != null) {
                    ahead = null
                    if (next.scene.isClock) toClock() else show(next)
                }
            }
            Phase.SHOW -> show(now, age)
            Phase.CLOCK -> if (age >= CLOCK_MS) moveClock(now)
            Phase.OFF, Phase.OPENING, Phase.LEAVE -> Unit
        }
    }

    private fun toBlack() {
        val gone = frame
        frame = null
        // Off the screen first: the frame on show may still draw it.
        if (gone != null) postDelayed({ gone.recycle() }, 200)
        cutSince = 0
        moveSince = 0
        go(Phase.BLACK)
        val turned = step
        step = null
        val made = ahead
        when {
            turned != null -> turned()
            made != null -> travel(made)
            !loading && !night() -> load()
        }
    }

    private fun show(next: SaverFrame) {
        frame = next
        scoreBefore = null
        goalText = null
        refreshedAt = SystemClock.uptimeMillis()
        if (next.scene.dates.isNotEmpty()) tonights++
        go(Phase.SHOW)
    }

    private fun show(now: Long, age: Long) {
        val shown = frame ?: return toBlack()
        if (cutSince != 0L) {
            if (now - cutSince >= CUT_MS) toBlack()
            return
        }
        if (age >= SHOW_MS) return toBlack()
        if (age >= SHOW_MS - AHEAD_MS && ahead == null && !loading && !night()) load()
        if (shown.scene.live && now - refreshedAt >= REFRESH_MS) {
            refreshedAt = now
            loader?.refresh(shown.scene.id) { scene -> post { if (running && frame === shown) refreshed(shown, scene) } }
        }
    }

    /** What is live, read again: a goal rolls the figure over; what is over makes way. */
    private fun refreshed(shown: SaverFrame, scene: SaverScene?) {
        if (scene == null) {
            if (cutSince == 0L) cutSince = SystemClock.uptimeMillis()
            return
        }
        val before = shown.scene.game
        val after = scene.game
        frame = SaverFrame(scene, shown.ground, shown.logo, shown.home, shown.away, shown.spot, shown.corner)
        if (before != null && after != null && before.score != after.score) {
            scoreBefore = before.score
            goalSince = SystemClock.uptimeMillis()
            goalText = scorer(before, after)?.let { T.plebzSaver.goal(team = it) }
        }
    }

    private fun dropAhead() {
        ahead?.recycle()
        ahead = null
        generation++
        loading = false
    }

    private fun toClock() {
        if (night()) {
            if (nightSince == 0L) nightSince = SystemClock.uptimeMillis()
            host.setBright(false)
        }
        if (moveSince == 0L) nextClockPlace()
        clockLoops = 0
        go(Phase.CLOCK)
    }

    /** The clock elsewhere, or back to the pictures, or after [NIGHT_MS] of night nothing at all. */
    private fun moveClock(now: Long) {
        val night = night()
        if (night && nightSince != 0L && now - nightSince >= NIGHT_MS) return go(Phase.OFF)
        if (!night) {
            host.setBright(true)
            nightSince = 0
            if (options.shows != SaverShows.CLOCK) {
                to = clockAt()
                return toBlack()
            }
        }
        nextClockPlace()
        go(Phase.CLOCK)
    }

    private fun nextClockPlace() {
        clockPlace = (clockPlace + 1) % CLOCK_PLACES.size
    }

    private fun clockAt(): PointF = CLOCK_PLACES[clockPlace.coerceAtLeast(0)].let { (x, y) -> PointF(x * width, y * height) }

    // ---- Frames

    private val ticker: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val now = SystemClock.uptimeMillis()
            // Every second refresh of a 60 Hz screen.
            if (now - lastDraw >= FRAME_MS) {
                lastDraw = now
                advance(now)
                invalidate()
            }
            val still = still(now)
            if (still > 0) postDelayed(wake, still) else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val wake: Runnable = Runnable { if (running) Choreographer.getInstance().postFrameCallback(ticker) }

    private fun wakeNow() {
        removeCallbacks(wake)
        Choreographer.getInstance().removeFrameCallback(ticker)
        if (running) Choreographer.getInstance().postFrameCallback(ticker)
    }

    /** How long nothing moves from [now] on; 0 while something does. */
    private fun still(now: Long): Long = when (phase) {
        Phase.OFF -> 60_000
        Phase.CLOCK -> {
            val age = now - since
            if (age < CLOCK_FADE_MS || age > CLOCK_MS - CLOCK_FADE_MS) 0
            else minOf(60_000 - System.currentTimeMillis() % 60_000 + 20, CLOCK_MS - CLOCK_FADE_MS - age + 1)
        }
        Phase.SHOW -> {
            // Tonight's list stands still.
            val age = now - since
            val stands = frame?.scene?.dates?.isNotEmpty() == true && cutSince == 0L && hintSince == 0L
            if (stands && age in 2_500..(SHOW_MS - AHEAD_MS - 1)) minOf(60_000 - System.currentTimeMillis() % 60_000 + 20, SHOW_MS - AHEAD_MS - age) else 0
        }
        else -> 0
    }

    override fun hasOverlappingRendering(): Boolean = false

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val age = now - since
        when (phase) {
            Phase.ENTER -> {
                canvas.drawColor(Color.argb((255 * ease(age / ENTER_MS.toFloat())).toInt(), 0, 0, 0))
                drawDot(canvas, from, DOT * grow((age - 700) / 600f), 1f, glows = true)
            }
            Phase.BLACK -> {
                canvas.drawColor(Color.BLACK)
                if (moveSince == 0L) {
                    drawDot(canvas, to, DOT * (1 + 0.08f * sin(now / 420f)), 1f, glows = true)
                } else {
                    val way = ease((now - moveSince) / MOVE_MS.toFloat())
                    val arc = -34 * u * sin(PI.toFloat() * way)
                    drawDot(canvas, PointF(from.x + (to.x - from.x) * way, from.y + (to.y - from.y) * way + arc), DOT, 1f, glows = true)
                }
            }
            Phase.SHOW, Phase.OPENING, Phase.LEAVE -> {
                canvas.drawColor(Color.BLACK)
                frame?.let { drawScene(canvas, it, now, if (phase == Phase.SHOW) age else SHOW_MS / 2) }
            }
            Phase.CLOCK -> {
                canvas.drawColor(Color.BLACK)
                drawClock(canvas, age)
            }
            Phase.OFF -> canvas.drawColor(Color.BLACK)
        }
        drawHint(canvas, now)
    }

    private var openedAt = 0L

    private fun drawScene(canvas: Canvas, shown: SaverFrame, now: Long, age: Long) {
        val out = if (cutSince != 0L) 1 - smooth((now - cutSince) / CUT_MS.toFloat()) else 1 - smooth((age - (SHOW_MS - OUT_MS)) / OUT_MS.toFloat())
        val seen = smooth((age - 150) / 1600f) * out
        shown.ground?.takeIf { !it.isRecycled }?.let { ground ->
            // Slowly across what the picture is larger than the screen.
            val way = (age / SHOW_MS.toFloat()).coerceIn(0f, 1f)
            val spareX = (ground.width - width).toFloat()
            val spareY = (ground.height - height).toFloat()
            val x = if (shown.scene.game != null) spareX / 2 else spareX * if (shown.spot.right) 1 - way else way
            picture.alpha = (255 * seen).toInt()
            canvas.drawBitmap(ground, -x, -spareY * (0.3f + 0.4f * way), picture)
        }
        if (phase == Phase.OPENING) {
            if (openedAt == 0L) openedAt = now
        }
        val gone = if (phase == Phase.OPENING) 1 - smooth((now - openedAt) / 250f) else 1f
        val words = smooth((age - 700) / 900f) * out * gone
        val rise = 10 * u * (1 - smooth((age - 700) / 1100f))
        when {
            shown.scene.game != null -> drawGame(canvas, shown, shown.scene.game!!, words, rise, now, age)
            shown.scene.dates.isNotEmpty() -> drawDates(canvas, shown.scene, words, rise)
            else -> drawTitle(canvas, shown, words, rise)
        }
        // The dot sinks into the words it led to, and comes out of them again; on what is live it stays.
        val anchor = anchor(shown)
        val live = shown.scene.live
        val arrived = 1 - grow(age / 600f)
        val leaving = if (cutSince != 0L) grow((now - cutSince) / CUT_MS.toFloat()) else grow((age - (SHOW_MS - 700)) / 600f)
        val radius = when {
            live -> LIVE_DOT + (DOT - LIVE_DOT) * maxOf(arrived, leaving) + 0.8f * sin(now / 330f) + if (goalText != null) 3.5f * bell((now - goalSince) / 1000f) else 0f
            else -> DOT * maxOf(arrived, leaving)
        }
        drawDot(canvas, anchor, radius, gone, glows = !live)
    }

    private fun drawTitle(canvas: Canvas, shown: SaverFrame, alpha: Float, rise: Float) {
        val box = titleBox(shown)
        val right = shown.spot.right
        val edge = if (right) width - MARGIN * u else MARGIN * u
        val widest = width * 0.62f
        val logo = shown.logo?.takeIf { !it.isRecycled }
        if (logo != null) {
            picture.alpha = (255 * 0.92f * alpha).toInt()
            canvas.drawBitmap(logo, if (right) edge - logo.width else edge, box + rise, picture)
        } else {
            titleLines(shown).forEachIndexed { row, words -> write(canvas, words, title, edge, box + (40 + row * TITLE_ROW) * u + rise, alpha, right, widest) }
        }
        val dotRoom = if (shown.scene.live && !right) 20 * u else 0f
        write(canvas, shown.scene.reason, line, edge + dotRoom, box + titleHeight(shown) + 30 * u + rise, alpha * 0.86f, right, widest)
        drawTime(canvas, shown.corner, alpha)
    }

    private fun titleHeight(shown: SaverFrame): Float = (shown.logo?.height?.toFloat() ?: ((52 + (titleLines(shown).size - 1) * TITLE_ROW) * u))

    private fun titleLines(shown: SaverFrame): List<String> {
        if (lines?.first != shown.scene.title) lines = shown.scene.title to twoLines(shown.scene.title, width * 0.62f, title::measureText)
        return lines!!.second
    }

    /** The top of the title and its sentence. */
    private fun titleBox(shown: SaverFrame): Float {
        val tall = titleHeight(shown) + 40 * u
        return when (shown.spot.row) {
            0 -> 40 * u
            1 -> (height - tall) / 2
            else -> height - 40 * u - tall
        }
    }

    private fun drawGame(canvas: Canvas, shown: SaverFrame, game: SaverGame, alpha: Float, rise: Float, now: Long, age: Long) {
        val middle = width / 2f
        val shift = 10 * u * smooth(age / SHOW_MS.toFloat())
        val top = 150 * u + rise + shift / 2
        val crest = SaverLoader.CREST * u
        for ((team, image, x) in listOf(Triple(game.home, shown.home, 236 * u), Triple(game.away, shown.away, width - 236 * u))) {
            val at = x + shift
            if (image != null && !image.isRecycled) {
                picture.alpha = (255 * 0.94f * alpha).toInt()
                canvas.drawBitmap(image, at - image.width / 2f, top + (crest - image.height) / 2, picture)
                centre(canvas, team.name, name, at, top + crest + 34 * u, alpha, 260 * u)
            } else {
                centre(canvas, team.name, heading, at, top + crest / 2 + 12 * u, alpha, 260 * u)
            }
        }
        val rolled = if (scoreBefore != null) ease((now - goalSince) / 700f) else 1f
        val figures = figures(game.score)
        val before = figures(scoreBefore) ?: figures
        val base = top + crest / 2 + 54 * u
        if (figures != null && before != null) {
            centre(canvas, ":", score, middle + shift, base - 10 * u, alpha, width.toFloat())
            roll(canvas, before.first, figures.first, middle + shift - 82 * u, base, rolled, alpha)
            roll(canvas, before.second, figures.second, middle + shift + 82 * u, base, rolled, alpha)
        }
        val said = shown.scene.reason
        centre(canvas, said, line, middle + 8 * u, 408 * u + rise, alpha * 0.86f, width * 0.6f)
        goalText?.let { goal ->
            val told = (now - goalSince) / 1000f
            centre(canvas, goal, heading, middle, 92 * u, alpha * smooth((told - 0.3f) / 0.5f) * (1 - smooth((told - 5f) / 0.6f)), width * 0.8f)
        }
        drawTime(canvas, SaverCorner.TOP_LEFT, alpha)
    }

    /** One figure of the score, [before] rolling up to [now]. */
    private fun roll(canvas: Canvas, before: String, now: String, x: Float, base: Float, way: Float, alpha: Float) {
        if (before == now || way >= 1f) return centre(canvas, now, score, x, base, alpha, width.toFloat())
        canvas.save()
        canvas.clipRect(x - 90 * u, base - 122 * u, x + 90 * u, base + 14 * u)
        centre(canvas, before, score, x, base - 136 * u * way, alpha, width.toFloat())
        centre(canvas, now, score, x, base + 136 * u * (1 - way), alpha, width.toFloat())
        canvas.restore()
    }

    private fun drawDates(canvas: Canvas, scene: SaverScene, alpha: Float, rise: Float) {
        val left = datesLeft()
        write(canvas, scene.title, heading, left, 160 * u + rise, alpha, false, width * 0.6f)
        scene.dates.forEachIndexed { i, date ->
            val y = (222 + 72 * i) * u + rise
            write(canvas, clockTime(date.atMillis / 1000, use24), time, left, y, alpha, false, 160 * u)
            write(canvas, date.title, dateTitle, left + 122 * u, y - 2 * u, alpha, false, width - left - 180 * u)
            date.place?.let { write(canvas, it, dateLine, left + 122 * u, y + 24 * u, alpha * 0.72f, false, width - left - 180 * u) }
        }
        drawTime(canvas, SaverCorner.BOTTOM_RIGHT, alpha)
    }

    private fun datesLeft(): Float = (if (tonights % 2 == 1) 120 else 232) * u

    private fun drawTime(canvas: Canvas, corner: SaverCorner, alpha: Float) {
        val x = if (corner.right) width - MARGIN * u else MARGIN * u
        write(canvas, clockTime(System.currentTimeMillis() / 1000, use24), clock, x, if (corner.top) 58 * u else height - 38 * u, alpha * 0.86f, corner.right, 300 * u)
    }

    /** Hours and minutes either side of the dot, which is their colon. */
    private fun drawClock(canvas: Canvas, age: Long) {
        val alpha = smooth(age / CLOCK_FADE_MS.toFloat()) * (1 - smooth((age - (CLOCK_MS - CLOCK_FADE_MS)) / CLOCK_FADE_MS.toFloat()))
        val at = clockAt()
        val dark = nightSince != 0L
        val ink = if (dark) 0.34f else 0.66f
        val now = Calendar.getInstance()
        val hour = if (use24) now.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0') else now.get(Calendar.HOUR).let { if (it == 0) 12 else it }.toString()
        val base = at.y + 31 * u
        write(canvas, hour, bigClock, at.x - 20 * u, base, alpha * ink, true, width.toFloat())
        write(canvas, now.get(Calendar.MINUTE).toString().padStart(2, '0'), bigClock, at.x + 20 * u, base, alpha * ink, false, width.toFloat())
        if (!dark) centre(canvas, day(now.time), line, at.x, base + 44 * u, alpha * 0.5f, width.toFloat())
        drawDot(canvas, at, if (dark) 7f else 8f, alpha * if (dark) 0.6f else 1f, glows = false)
    }

    private fun day(date: Date): String {
        val locale = Locale.forLanguageTag(T.locale)
        return java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(date)
    }

    private fun drawHint(canvas: Canvas, now: Long) {
        if (hintSince == 0L || phase == Phase.LEAVE || phase == Phase.OPENING) return
        val age = now - hintSince
        if (age > HINT_MS) {
            hintSince = 0
            return
        }
        val text = when ((frame ?: ahead)?.scene?.ok) {
            SaverOk.TUNE -> T.plebzSaver.hintTune
            SaverOk.RESUME -> T.plebzSaver.hintResume
            SaverOk.NOTHING -> T.plebzSaver.hintClose
            else -> T.plebzSaver.hintOpen
        }
        val alpha = smooth(age / 250f) * (1 - smooth((age - HINT_MS + 400) / 400f))
        val half = hint.measureText(text) / 2 + 18 * u
        // Where the title stands at the bottom, the hint goes to the top: they would lie on each other.
        val below = (frame ?: ahead)?.let { it.scene.picture != null && it.spot.row == 2 } == true
        val bottom = if (below) 60 * u else height - 26 * u
        plate.color = INK
        plate.alpha = (255 * alpha).toInt()
        canvas.drawRoundRect(width / 2f - half, bottom - 34 * u, width / 2f + half, bottom, 17 * u, 17 * u, plate)
        hint.color = ON_INK
        hint.alpha = (255 * alpha).toInt()
        hint.textAlign = Paint.Align.CENTER
        canvas.drawText(text, width / 2f, bottom - 11.5f * u, hint)
    }

    private fun drawDot(canvas: Canvas, at: PointF, radius: Float, alpha: Float, glows: Boolean) {
        if (radius <= 0.2f || alpha <= 0f) return
        if (glows) {
            val half = GLOW * u * (radius / DOT).coerceAtMost(1.1f)
            picture.alpha = (255 * alpha * (radius / DOT).coerceIn(0f, 1f)).toInt()
            canvas.save()
            canvas.translate(at.x - half, at.y - half)
            canvas.scale(2 * half / glow.width, 2 * half / glow.height)
            canvas.drawBitmap(glow, 0f, 0f, picture)
            canvas.restore()
        }
        dot.color = LIVE
        dot.alpha = (255 * alpha).toInt()
        canvas.drawCircle(at.x, at.y, radius * u, dot)
    }

    /** Where the dot goes for [shown]: just beside the first word, or the clock's colon. */
    private fun anchor(shown: SaverFrame): PointF = when {
        shown.scene.isClock -> clockAt()
        shown.scene.game != null -> PointF(width / 2f + 8 * u - minOf(line.measureText(shown.scene.reason), width * 0.6f) / 2 - 16 * u, 401.5f * u)
        shown.scene.dates.isNotEmpty() -> PointF((if ((tonights + if (shown === frame) 0 else 1) % 2 == 1) 120 else 232) * u - 22 * u, 148 * u)
        shown.scene.live && !shown.spot.right -> PointF(MARGIN * u + 7 * u, titleBox(shown) + titleHeight(shown) + 23.5f * u)
        shown.scene.live -> PointF(width - MARGIN * u - minOf(line.measureText(shown.scene.reason), width * 0.62f) - 14 * u, titleBox(shown) + titleHeight(shown) + 23.5f * u)
        else -> PointF(if (shown.spot.right) width - 22 * u else 22 * u, titleBox(shown) + titleHeight(shown) / 2)
    }

    // ---- Type

    /** [figures]: every digit as wide as the next, for what counts; in words it would push a hyphen's neighbours apart. */
    private fun text(size: Float, weight: Int, spacing: Float = 0f, figures: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = inter
        letterSpacing = spacing
        if (figures) fontFeatureSettings = "'tnum'"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) fontVariationSettings = "'wght' $weight" else isFakeBoldText = weight >= 600
        color = INK
        textSize = size
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        for ((paint, size) in listOf(title to 46f, heading to 34f, line to 19f, name to 19f, clock to 27f, time to 26f, dateTitle to 22f, dateLine to 16f, score to 150f, bigClock to 88f, hint to 15f)) {
            paint.textSize = size * h / 540f
        }
    }

    private fun write(canvas: Canvas, text: String, paint: TextPaint, x: Float, base: Float, alpha: Float, right: Boolean, widest: Float): Unit =
        put(canvas, text, paint, x, base, alpha, if (right) Paint.Align.RIGHT else Paint.Align.LEFT, widest)

    private fun centre(canvas: Canvas, text: String, paint: TextPaint, x: Float, base: Float, alpha: Float, widest: Float): Unit = put(canvas, text, paint, x, base, alpha, Paint.Align.CENTER, widest)

    private fun put(canvas: Canvas, text: String, paint: TextPaint, x: Float, base: Float, alpha: Float, align: Paint.Align, widest: Float) {
        if (alpha <= 0.004f || text.isEmpty()) return
        paint.alpha = (255 * alpha.coerceAtMost(1f)).toInt()
        paint.textAlign = align
        val fits = if (paint.measureText(text) <= widest) text else TextUtils.ellipsize(text, paint, widest, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fits, x, base, paint)
    }

    private fun glowBitmap(): Bitmap {
        val made = Bitmap.createBitmap(GLOW_PIXELS, GLOW_PIXELS, Bitmap.Config.ARGB_8888)
        val half = GLOW_PIXELS / 2f
        val paint = Paint(Paint.DITHER_FLAG)
        paint.shader = RadialGradient(half, half, half, intArrayOf(0x38FF5C5C, 0x10FF5C5C, 0x00FF5C5C), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        Canvas(made).drawCircle(half, half, half, paint)
        return made
    }

    companion object {
        private const val TITLE_ROW = 50

        /** [text] in one line of [widest], or broken between words into two; what is too long for those is cut later. */
        internal fun twoLines(text: String, widest: Float, measure: (String) -> Float): List<String> {
            if (measure(text) <= widest) return listOf(text)
            val words = text.split(' ')
            // As even as the words allow, the first line no longer than there is room.
            val breaks = (1 until words.size).filter { measure(words.take(it).joinToString(" ")) <= widest }
            val at = breaks.minByOrNull { maxOf(measure(words.take(it).joinToString(" ")), measure(words.drop(it).joinToString(" "))) } ?: return listOf(text)
            return listOf(words.take(at).joinToString(" "), words.drop(at).joinToString(" "))
        }

        private const val FRAME_MS = 28L
        private const val ENTER_MS = 1_500L
        private const val LEAVE_MS = 300L
        private const val MOVE_MS = 1_300L
        private const val SHOW_MS = 45_000L
        private const val OUT_MS = 900L
        private const val CUT_MS = 300L
        private const val AHEAD_MS = 6_000L
        private const val REFRESH_MS = 60_000L / 3
        private const val HOLD_MS = 700L
        private const val OPENED_MS = 350L
        private const val HINT_MS = 4_000L
        private const val CLOCK_MS = 5 * 60_000L
        private const val CLOCK_FADE_MS = 1_200L
        private const val NIGHT_MS = 3 * 3_600_000L

        private const val MARGIN = 44f
        private const val DOT = 8f
        private const val LIVE_DOT = 5.5f
        private const val GLOW = 200f
        private const val GLOW_PIXELS = 256

        /** The app's ink and its live red on dark (`PlezyColorSet`). */
        private const val INK = 0xFFE9ECF1.toInt()
        private const val ON_INK = 0xFF111317.toInt()
        private const val LIVE = 0xFFFF5C5C.toInt()

        /** The clock's places, far enough apart that no figure lights the same spot twice in a row. */
        private val CLOCK_PLACES = listOf(0.58f to 0.61f, 0.34f to 0.35f, 0.72f to 0.3f, 0.26f to 0.68f, 0.5f to 0.46f, 0.74f to 0.72f)

        private fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

        private fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { if (it < 0.5f) 4 * it * it * it else 1 - (2 - 2 * it).let { r -> r * r * r } / 2 }

        private fun grow(x: Float): Float = smooth(x)

        private fun bell(x: Float): Float = if (x in 0f..1f) sin(PI.toFloat() * x) else 0f

        /** "2:1" as its two figures. */
        internal fun figures(score: String?): Pair<String, String>? =
            score?.split(':', '-', '–')?.map { it.trim() }?.takeIf { it.size == 2 && it.all { part -> part.isNotEmpty() } }?.let { it[0] to it[1] }

        /** The club a goal was for; null when a score went back, or both changed. */
        internal fun scorer(before: SaverGame, after: SaverGame): String? {
            val (h0, a0) = figures(before.score)?.let { it.first.toIntOrNull() to it.second.toIntOrNull() } ?: return null
            val (h1, a1) = figures(after.score)?.let { it.first.toIntOrNull() to it.second.toIntOrNull() } ?: return null
            if (h0 == null || a0 == null || h1 == null || a1 == null) return null
            return when {
                h1 > h0 && a1 == a0 -> after.home.name
                a1 > a0 && h1 == h0 -> after.away.name
                else -> null
            }
        }
    }
}
