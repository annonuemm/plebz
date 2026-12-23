package com.edde746.plezy.ui.player

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import com.edde746.plezy.ui.components.appArea
import com.edde746.plezy.ui.components.beyond
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import com.edde746.plezy.ui.theme.drawPlebzGround
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.ui.app.LocalPlezyPlatform

/**
 * Plebz: where the TV guide's preview box sits (in the root's coordinates), and whether the guide previews at all
 * ([AppSession.guidePreview]). The guide's box reports itself here ([Modifier.plebzPreviewBox]); the video plane
 * ([PlebzVideoPlane]) draws the preview's picture there.
 */
@Stable
class VideoPlaneSlot(internal val enabled: Boolean, private val attachHost: () -> () -> Unit) {
    internal var bounds by mutableStateOf<Rect?>(null)

    // The box's and the plane's own coordinates, read live while placing the picture; and the picture's relayout, run
    // as the box is placed, so the picture moves in the same frame as the box (a guide that shifts its layout).
    internal var boxCoordinates: LayoutCoordinates? = null
    internal var planeCoordinates: LayoutCoordinates? = null
    internal var follow: (() -> Unit)? = null

    /**
     * Whether the TV column is open over the page. The preview's surface would punch through it (it is drawn over the
     * screens), so the plane steps under the page while it is: the picture hides behind the dimmed page, playing on.
     */
    var covered by mutableStateOf(false)

    /**
     * Plebz: Live TV's group column while it lies over the page (on the reduced tier): drawn again over the picture, so
     * it glides across the playing preview. Stepping under the page as for [covered], the picture went out at once.
     */
    internal var front by mutableStateOf<PlebzPlaneFront?>(null)

    /**
     * How many preview boxes are on screen. None while the preview still plays (the moment it waits before stopping,
     * after the guide was left): the picture then has no box to sit in, and stepping over the screens it would cover
     * the page that came instead.
     */
    internal var boxes by mutableIntStateOf(0)

    /**
     * Plebz: the picture glides between the box and full screen. The guide stays drawn under it meanwhile, and the
     * player's controls wait for it to end (PlayerRoute), so nothing heavy is built while it moves.
     */
    var gliding by mutableStateOf(false)
        internal set

    /**
     * Plebz: the picture rests in full screen and covers the guide under it, which then needs no drawing. False from the
     * first frame of a glide on, or the guide went out for a frame before the picture set out.
     */
    var restsFull by mutableStateOf(false)
        internal set

    internal fun attach(): () -> Unit {
        val detach = attachHost()
        boxes++
        return {
            boxes--
            detach()
        }
    }
}

/**
 * Plebz: something of the page that lies over the preview's picture: [content] as the page recorded it, drawn again
 * through [layer] moved sideways and faded as [state] says for its size.
 */
@Stable
internal class PlebzPlaneFront(
    private val content: GraphicsLayer,
    private val layer: GraphicsLayer,
    private val state: DrawScope.(Size) -> Pair<Float, Float>,
) {
    /** Where the page places it, before its move. */
    var coordinates by mutableStateOf<LayoutCoordinates?>(null)

    fun DrawScope.draw(picture: Rect, plane: LayoutCoordinates?) {
        val at = coordinates?.takeIf { it.isAttached } ?: return
        if (plane == null || !plane.isAttached) return
        val (across, alpha) = state(at.size.toSize())
        if (alpha <= 0f) return
        val origin = plane.localPositionOf(at, Offset.Zero)
        layer.record(size = at.size) { drawLayer(content) }
        layer.alpha = alpha
        clipRect(picture.left, picture.top, picture.right, picture.bottom) {
            translate(origin.x + across, origin.y) { drawLayer(layer) }
        }
    }
}

/**
 * Plebz: whether the plane goes over the screens: only while it previews in a box on screen that the TV column doesn't
 * cover. Else it lies under them (full screen: the player draws no ground; otherwise the page hides it).
 */
internal fun planeOverScreens(previewing: Boolean, covered: Boolean, boxes: Int, gliding: Boolean = false): Boolean =
    !covered && (previewing && boxes > 0 || gliding)

/**
 * Plebz: mpv's subtitle and OSD plane is switched off ([PlebzVideoPlane] provides true while the picture sits in the
 * guide's box or glides). That plane posts a picture with every video frame, empty or not, and on a 4K box each one made
 * the system compose the whole screen on the GPU, the app's own frames waiting behind it (audit 2026-12-18).
 */
val LocalPlebzSubtitlePlaneOff = compositionLocalOf { false }

/**
 * Plebz: the picture sits in the guide's preview box ([PlebzVideoPlane] provides true while it previews): the video
 * surface then leaves the window as it is. As the full player's, a phone's surface turned the window to landscape and hid
 * the system bars, which took the guide's preview band away and put the preview on the whole screen at the first tap
 * (the user's report 2026-12-20).
 */
val LocalPlebzPreviewSurface = compositionLocalOf { false }

val LocalVideoPlaneSlot = staticCompositionLocalOf<VideoPlaneSlot?> { null }

/**
 * Plebz: the guide's preview box: reports where it is to the video plane and keeps the preview alive while it shows
 * ([AppSession.attachPreviewHost]).
 */
@Composable
fun Modifier.plebzPreviewBox(): Modifier {
    val slot = LocalVideoPlaneSlot.current?.takeIf { it.enabled } ?: return this
    DisposableEffect(slot) {
        val detach = slot.attach()
        onDispose(detach)
    }
    return onPlaced {
        slot.boxCoordinates = it
        slot.follow?.invoke()
    }.onGloballyPositioned { slot.bounds = it.boundsInRoot() }
}

/**
 * Plebz: the app's one video plane, as TiviMate's and Plebz 2.x's: the playback the guide started ([ActivePlayback.onPlane])
 * draws here, in the guide's preview box while it previews and over the whole screen under the player's controls once
 * the player shows. The picture grows out of the box and back into it; the surface and the playback stay the same, so
 * nothing reopens. Over the screens while it previews (a surface punches through what is drawn before it), under them
 * (the player's route draws no ground) in full screen.
 */
@Composable
internal fun PlebzVideoPlane(app: AppSession, slot: VideoPlaneSlot, modifier: Modifier = Modifier) {
    val active by app.player.collectAsState()
    val previewing by app.previewing.collectAsState()
    val playback = active?.takeIf { it.onPlane } ?: return
    val platform = LocalPlezyPlatform.current
    // A new playback's surface view is created inside the plane's last layout; Android makes its surface only as the
    // view is laid out again, which nothing else asks for while the guide rests (the next channel's preview stayed
    // black, its copies tried one by one, until the guide's layout moved). Lay the picture out again over the next frames.
    LaunchedEffect(playback) {
        repeat(SURFACE_RELAYOUTS) {
            withFrameNanos { }
            slot.follow?.invoke()
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val full = Rect(origin, size.toSize())
    val currentPreviewing by rememberUpdatedState(previewing)
    val target = if (previewing) slot.bounds ?: full else full
    // Only the move between the box and full screen glides; while it stays in the box the picture follows the box at
    // once, else a guide whose layout shifts (its group column opening) leaves the picture trailing and the hole it
    // punches showing what lies beneath.
    val glide = remember {
        slot.restsFull = !previewing
        PlebzPlaneGlide(target, toBox = previewing)
    }
    // The glide counts from the frame previewing changes, before its first step.
    val glidingNow = glide.movingTo(previewing)
    val gliding by rememberUpdatedState(glidingNow)
    SideEffect { slot.gliding = glidingNow }
    val currentTarget by rememberUpdatedState(target)
    LaunchedEffect(target, glidingNow) { if (!glidingNow) glide.rest(target) }
    LaunchedEffect(previewing) {
        glide.begin(previewing)
        if (!glide.moving) return@LaunchedEffect
        slot.restsFull = false
        // Android's animation speed (0 with animations off: there at once).
        val pace = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        var last = 0L
        var arrived = false
        while (!arrived) {
            withFrameNanos { now ->
                val millis = if (last == 0L) FIRST_STEP else (now - last) / 1_000_000f
                last = now
                arrived = if (pace > 0f) glide.step(currentTarget, millis / pace) else glide.finish(currentTarget)
                if (arrived) slot.restsFull = !previewing
            }
        }
    }
    // Where the picture goes, in the plane's coordinates: the glide's rectangle while it glides; else the preview box
    // as it is placed now, or the whole plane.
    fun place(planeSize: IntSize): Rect {
        val planeCoordinates = slot.planeCoordinates
        if (gliding) return glide.at.translate(-(planeCoordinates?.positionInRoot() ?: origin))
        val box = slot.boxCoordinates?.takeIf { it.isAttached }
        if (currentPreviewing && box != null && planeCoordinates != null && planeCoordinates.isAttached) {
            return planeCoordinates.localBoundingBoxOf(box, clipBounds = false)
        }
        return Rect(Offset.Zero, planeSize.toSize())
    }
    // The picture's own size: the whole plane, but in the box's shape while it previews or glides where the box's
    // shape is not the plane's (a phone held upright: a 16:9 box in a tall window). Shrunk from the tall plane, mpv's
    // letterboxed picture came out a squashed strip (the user's report 2026-12-20). On a TV both are 16:9: unchanged.
    fun pictureSize(planeSize: IntSize): IntSize {
        val box = slot.boxCoordinates?.takeIf { it.isAttached }?.size
        if (!(currentPreviewing || gliding) || box == null || box.width <= 0 || box.height <= 0) return planeSize
        if (planeSize.width <= 0 || planeSize.height <= 0) return planeSize
        val boxShape = box.width.toFloat() / box.height
        val planeShape = planeSize.width.toFloat() / planeSize.height
        if (kotlin.math.abs(boxShape - planeShape) < 0.02f) return planeSize
        return if (boxShape > planeShape) {
            IntSize(planeSize.width, kotlin.math.round(planeSize.width / boxShape).toInt())
        } else {
            IntSize(kotlin.math.round(planeSize.height * boxShape).toInt(), planeSize.height)
        }
    }
    Box(
        modifier
            .fillMaxSize()
            // Plebz: in full screen out to the display's edges, as the player's own video: the app's place keeps clear
            // of a phone's cutout and bars, and the picture sat off centre in what was left (the user's report
            // 2026-12-20). In the box the plane keeps the page's place, so its ground lines up with the page's.
            .then(if (previewing) Modifier else Modifier.beyond(androidx.compose.foundation.layout.WindowInsets.appArea))
            .zIndex(if (planeOverScreens(previewing, slot.covered, slot.boxes, glidingNow)) 1f else -1f)
            .onPlaced {
                // The picture is measured before the plane is first placed (no plane coordinates yet: the whole
                // plane), so a new plane lays the picture out again once it knows where it is.
                if (slot.planeCoordinates !== it) {
                    slot.planeCoordinates = it
                    slot.follow?.invoke()
                }
            }
            .onGloballyPositioned {
                origin = it.positionInRoot()
                size = it.size
            },
    ) {
        // The preview's picture with slightly rounded corners (the user's call 2026-12-17): the page's ground drawn over
        // its corners (a surface view can't be clipped), squaring off as the picture grows to full screen. The ground is
        // the screen's own, light and grain included, drawn at the plane's size so it lines up with the page's
        // (a flat colour showed as square patches over the grained ground, the user's report 2026-12-19).
        val ground = com.edde746.plezy.ui.theme.LocalPlezyColors.current.background
        val groundPicture = com.edde746.plezy.ui.theme.LocalPlebzGround.current
        val scale = remember { PlaneScale() }
        Box(Modifier.then(PlaneFollowElement(slot, ::place, ::pictureSize, scale))) {
            CompositionLocalProvider(LocalPlebzSubtitlePlaneOff provides (previewing || glidingNow), LocalPlebzPreviewSurface provides previewing) {
                // Plebz: where the box's shape is not the window's (a phone upright), the picture's surface changes size
                // between the box and full screen, and mpv kept drawing at the old size after the turn back (a black
                // strip, the picture off to one side): a surface of its own for each. On a TV both are 16:9 and it stays.
                val window by com.edde746.plezy.ui.adaptive.LocalWindowSize.current
                val shapesDiffer = window.height.value > 0f && kotlin.math.abs(window.width / window.height - 16f / 9f) > 0.05f
                key(playback, if (shapesDiffer) previewing else null) { platform.VideoSurface(playback.engine, Modifier.fillMaxSize()) }
            }
        }
        // Over the picture, in the plane's own coordinates (not shrunk with it), where the picture lies now.
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val radius = PREVIEW_CORNER.toPx() * glide.corner
            if (radius <= 0f) return@Canvas
            val picture = place(IntSize(kotlin.math.round(this.size.width).toInt(), kotlin.math.round(this.size.height).toInt()))
            // Corner by corner: one shape round the whole picture had to be filled and handed to the GPU as large as the
            // picture on every frame of the glide.
            for (cut in cornerCuts(picture, radius)) clipPath(cut) { drawPlebzGround(ground, groundPicture) }
        }
        // The group column over the picture alone: around it the column shows as the page draws it.
        val front = slot.front
        if (front != null && previewing) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val picture = place(IntSize(kotlin.math.round(this.size.width).toInt(), kotlin.math.round(this.size.height).toInt()))
                with(front) { draw(picture, slot.planeCoordinates) }
            }
        }
    }
}

/** The glide's first frame: one refresh at 60 Hz. */
private const val FIRST_STEP = 16.7f

/** What rounding [picture]'s corners by [radius] takes off: one small shape for each corner. */
internal fun cornerCuts(picture: Rect, radius: Float): List<Path> {
    fun cut(x: Float, y: Float, inX: Float, inY: Float, start: Float) = Path().apply {
        val centre = Offset(x + inX * radius, y + inY * radius)
        moveTo(x, y)
        arcTo(Rect(centre, radius), start, 90f, forceMoveTo = false)
        close()
    }
    return listOf(
        cut(picture.left, picture.top, 1f, 1f, 180f),
        cut(picture.right, picture.top, -1f, 1f, 270f),
        cut(picture.right, picture.bottom, -1f, -1f, 0f),
        cut(picture.left, picture.bottom, 1f, -1f, 90f),
    )
}

/** Plebz: the preview picture's corner radius in the guide. */
private val PREVIEW_CORNER = 12.dp

/** Frames after a new playback over which the picture is laid out again, so its surface view gets its surface. */
private const val SURFACE_RELAYOUTS = 3

/** Plebz: how far the picture is shrunk on each axis, for the corner mask drawn inside it. */
@Stable
private class PlaneScale {
    var x by androidx.compose.runtime.mutableFloatStateOf(1f)
    var y by androidx.compose.runtime.mutableFloatStateOf(1f)
}

/**
 * Plebz: places the picture at [PlebzVideoPlane]'s rectangle, laid out again whenever the preview box is placed. The
 * picture keeps the plane's full size and is shrunk and moved by its layer, as Plebz 2.x's plane: its surface never
 * changes size, so mpv never renders anew for the box or the glide (resized, the surface showed its old picture
 * unscaled, cut to the new rectangle, until mpv caught up), and the display shrinks it.
 */
private data class PlaneFollowElement(
    val slot: VideoPlaneSlot,
    val rect: (IntSize) -> Rect,
    val pictureSize: (IntSize) -> IntSize,
    val scale: PlaneScale,
) : ModifierNodeElement<PlaneFollowNode>() {
    override fun create() = PlaneFollowNode(slot, rect, pictureSize, scale)

    override fun update(node: PlaneFollowNode) {
        if (node.slot !== slot) {
            node.onDetach()
            node.slot = slot
            node.onAttach()
        }
        node.rect = rect
        node.pictureSize = pictureSize
        node.scale = scale
        node.invalidateMeasurement()
    }
}

private class PlaneFollowNode(
    var slot: VideoPlaneSlot,
    var rect: (IntSize) -> Rect,
    var pictureSize: (IntSize) -> IntSize,
    var scale: PlaneScale,
) : Modifier.Node(), LayoutModifierNode {
    private val follow: () -> Unit = { if (isAttached) invalidateMeasurement() }

    override fun onAttach() {
        slot.follow = follow
    }

    // A plane leaving after the next one came (one playback to the next) leaves the new one's relayout in place.
    override fun onDetach() {
        if (slot.follow === follow) slot.follow = null
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val planeSize = IntSize(constraints.maxWidth, constraints.maxHeight)
        val at = rect(planeSize)
        val shape = pictureSize(planeSize)
        val width = shape.width.coerceAtLeast(1)
        val height = shape.height.coerceAtLeast(1)
        val picture = measurable.measure(Constraints.fixed(width, height))
        val scaleX = at.width / width
        val scaleY = at.height / height
        scale.x = scaleX
        scale.y = scaleY
        return layout(planeSize.width, planeSize.height) {
            picture.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                this.scaleX = scaleX
                this.scaleY = scaleY
                translationX = at.left
                translationY = at.top
            }
        }
    }
}
