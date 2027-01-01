package com.edde746.plezy.ui.image

import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import coil3.Bitmap
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.setSingletonImageLoaderFactory
import coil3.map.Mapper
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.crossfade
import coil3.request.transformations
import com.edde746.plezy.image.logoInk
import com.edde746.plezy.ui.theme.LocalPlezyColors
import coil3.size.Dimension
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.image.ChannelLogoChain
import com.edde746.plezy.image.ArtworkDisplay
import com.edde746.plezy.image.ImageMemoryBudget
import com.edde746.plezy.ui.probe.LocalPerfProbe
import com.edde746.plezy.ui.probe.perfImage
import io.ktor.client.HttpClient
import coil3.request.Disposable
import java.io.File

/**
 * Makes Coil load images as [artworkImageLoader] does: through the app's [http] client, cached without their tokens on
 * disk in [directory] (the platform's, for this user and this app alone), at most six downloads at once (three when
 * [lean]: the reduced effects tier without memory to spare), decoded images within [memory]; all as they are when the first image loads. Artwork is
 * asked for at the size Coil measures for its bounds ([SizedArtworkMapper]). Call once, at the root of the app, before
 * any [RemoteImage].
 */
// setSingletonImageLoaderFactory is Coil's documented Compose Multiplatform setup; it is marked experimental.
@OptIn(ExperimentalCoilApi::class)
@Composable
fun ProvideImageLoader(http: HttpClient, reduced: Boolean, memory: ImageMemoryBudget, directory: File, lean: Boolean = reduced) {
    setSingletonImageLoaderFactory { context -> artworkImageLoader(context, http, reduced, memory, directory, lean) }
}

/**
 * Loads [artwork] into Coil's caches as a [RemoteImage] of [width] × [height] pixels asks for it on [display] at
 * [density], without drawing it, so the card scrolled to shows it at once. Disposing the result cancels it.
 */
fun prefetchImage(context: PlatformContext, artwork: Artwork, display: ArtworkDisplay, density: Float, width: Int, height: Int): Disposable =
    SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(SizedArtwork(artwork, display, density)).size(width, height).build())

/** This platform's decoders, ahead of Coil's own: each image decoded at the size it is drawn, shrunk without aliasing. */
internal expect fun ComponentRegistry.Builder.addDecoders()

/** The bitmaps this platform decodes into on the [reduced] tier. */
internal expect fun ImageLoader.Builder.tierBitmaps(reduced: Boolean): ImageLoader.Builder

/**
 * Plebz: false where an image is a mark that keeps its colour whatever [Appearance.greyArtwork] says (a club's crest,
 * a channel's logo).
 */
val LocalPlebzArtworkGreys = androidx.compose.runtime.staticCompositionLocalOf { true }

/**
 * Plebz: how much colour artwork keeps under [Appearance.greyArtwork], 0 (greys) to 1 (its own): the focused poster
 * 1, its neighbours [PLEBZ_NEIGHBOUR_COLOUR] (the user's call 2026-12-18), set per card by [rememberPlebzArtworkColour].
 */
val LocalPlebzArtworkColour = androidx.compose.runtime.compositionLocalOf { 0f }

/** Plebz: the filter that draws artwork in greys ([Appearance.greyArtwork]); null while it keeps its colour. */
@Composable
fun plebzGreyFilter(): androidx.compose.ui.graphics.ColorFilter? {
    if (!com.edde746.plezy.ui.theme.LocalAppearance.current.greyArtwork || !LocalPlebzArtworkGreys.current) return null
    val colour = LocalPlebzArtworkColour.current
    return when {
        colour >= 0.995f -> null
        colour <= 0.005f -> PlebzGreyFilter
        else -> remember(colour) {
            androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(colour) })
        }
    }
}

// Made at its first use: before the platform's graphics are up (a test without a screen) it would take this whole file down.
private val PlebzGreyFilter by lazy { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) }

/** Plebz: how much colour a poster beside the focused one keeps under "Bilder in Graustufen". */
const val PLEBZ_NEIGHBOUR_COLOUR = 0.3f

/**
 * Plebz: where the focused poster is, in the window, while "Bilder in Graustufen" is on: the cards beside it read it to
 * keep a touch of colour. One per window ([LocalPlebzArtworkFocus]).
 */
class PlebzArtworkFocus {
    var focused: androidx.compose.ui.geometry.Rect? by androidx.compose.runtime.mutableStateOf(null)
}

val LocalPlebzArtworkFocus = androidx.compose.runtime.staticCompositionLocalOf { PlebzArtworkFocus() }

/**
 * Plebz: whether [self] stands right beside [focused]: in the same row with at most [GAP] of a card between them, or in
 * the same column one row up or down (a grid).
 */
internal fun plebzArtworkNeighbours(self: androidx.compose.ui.geometry.Rect, focused: androidx.compose.ui.geometry.Rect): Boolean {
    val width = minOf(self.width, focused.width)
    val height = minOf(self.height, focused.height)
    if (width <= 0f || height <= 0f || self == focused) return false
    val sameRow = kotlin.math.abs(self.center.y - focused.center.y) < height / 2
    val sameColumn = kotlin.math.abs(self.center.x - focused.center.x) < width / 2
    val gapX = maxOf(self.left - focused.right, focused.left - self.right)
    val gapY = maxOf(self.top - focused.bottom, focused.top - self.bottom)
    return (sameRow && gapX < width * GAP) || (sameColumn && gapY < height * GAP)
}

private const val GAP = 0.6f

/** Plebz: the colour a card keeps: 1 while [focused], [PLEBZ_NEIGHBOUR_COLOUR] beside the focused card, else 0. */
internal fun plebzArtworkColourFor(focused: Boolean, self: androidx.compose.ui.geometry.Rect?, focusedCard: androidx.compose.ui.geometry.Rect?): Float = when {
    focused -> 1f
    self == null || focusedCard == null -> 0f
    plebzArtworkNeighbours(self, focusedCard) -> PLEBZ_NEIGHBOUR_COLOUR
    else -> 0f
}

/**
 * Plebz: a card's colour under "Bilder in Graustufen", eased, and the modifier that tells it where the card is. While
 * [focused] the card publishes its place in [LocalPlebzArtworkFocus], so its neighbours keep a touch of colour. Off
 * (the switch off), it costs nothing: full colour, no layout reads.
 */
@Composable
fun rememberPlebzArtworkColour(focused: () -> Boolean): Pair<Float, Modifier> {
    if (!com.edde746.plezy.ui.theme.LocalAppearance.current.greyArtwork) return 1f to Modifier
    val shared = LocalPlebzArtworkFocus.current
    val bounds = remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val target by remember(shared) { androidx.compose.runtime.derivedStateOf { plebzArtworkColourFor(focused(), bounds.value, shared.focused) } }
    val isFocused by remember { androidx.compose.runtime.derivedStateOf { focused() } }
    androidx.compose.runtime.LaunchedEffect(isFocused) {
        if (isFocused) shared.focused = bounds.value else if (shared.focused != null && shared.focused == bounds.value) shared.focused = null
    }
    androidx.compose.runtime.DisposableEffect(shared) {
        onDispose { if (shared.focused != null && shared.focused == bounds.value) shared.focused = null }
    }
    val colour by androidx.compose.animation.core.animateFloatAsState(target, androidx.compose.animation.core.tween(220), label = "plebzArtworkColour")
    val modifier = Modifier.onGloballyPositioned { coordinates ->
        val rect = coordinates.boundsInRoot()
        if (rect == bounds.value) return@onGloballyPositioned
        val wasShared = shared.focused != null && shared.focused == bounds.value
        bounds.value = rect
        if (wasShared || isFocused) shared.focused = rect
    }
    return colour to modifier
}

/**
 * Plebz: [content] (a picture that isn't a [PosterCard]'s: an episode's still, a portrait, a library copy's poster) drawn
 * with the colour "Bilder in Graustufen" leaves it while [focused] ([rememberPlebzArtworkColour]); the modifier it is
 * handed tells the picture's place to its neighbours.
 */
@Composable
fun PlebzArtworkColour(focused: () -> Boolean, content: @Composable (Modifier) -> Unit) {
    val (colour, place) = rememberPlebzArtworkColour(focused)
    androidx.compose.runtime.CompositionLocalProvider(LocalPlebzArtworkColour provides colour) { content(place) }
}

/** An image from [url] as it is: [RemoteImage] of [Artwork.fixed]. */
@Composable
fun RemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    blank: Color = Color.Unspecified,
    fallbackUrl: String? = null,
    blurred: Boolean = false,
    onAspect: ((Float) -> Unit)? = null,
    error: (@Composable () -> Unit)? = null,
    fallback: (@Composable () -> Unit)? = null,
) = RemoteImage(
    Artwork.fixed(url), contentDescription, modifier, contentScale, alignment, blank, Artwork.fixed(fallbackUrl), blurred,
    onAspect = onAspect, error = error, fallback = fallback,
)

/**
 * [artwork] (posters, backgrounds, logos), asked for at the size of the bounds on this display ([LocalArtworkDisplay]),
 * cropped to the bounds by default, placed by [alignment] where it doesn't fill them; without [artwork], or once it
 * fails to load, [fallbackArtwork] instead (unless it is the same). [fallback] shows while there is no artwork, while
 * it loads and when it fails, so a card is never an empty box; [blank] (a card's own fill) fills the bounds under it.
 * With [error], [fallback] shows only while an image loads, and [error] once there is none to show (no artwork, or
 * every one failed: a card's fallback icon). An image loaded before shows from the start of its request, while the
 * loader looks it up off the main thread ([LoadedImageKeys]): a card composed again shows its picture at once. A loaded
 * image shows at once, without a fade, wherever it came from (the network, the disk or the memory cache), and [blank]
 * goes with it: nothing is drawn under an image once it is in. With [blankUnderAlpha] [blank] stays under a loaded image
 * that has transparency (a card's fill under a logo) and goes only under an opaque one, which must fill the bounds (the
 * default crop). A load redraws the image without composing it again, unless a [fallback] has to go. [blurred] shows
 * [artwork] blurred past recognition ([StillBlur]); [fallbackArtwork] stays sharp. A [logo] on a light theme is
 * recoloured to read on it ([ToneLogo]). Its first successful load marks `image` to the perf probe ([perfImage]); each
 * gives [onAspect] the image's width over height, and [onResult] whether the artwork it tried loaded.
 */
@Composable
fun RemoteImage(
    artwork: Artwork?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    blank: Color = Color.Unspecified,
    fallbackArtwork: Artwork? = null,
    blurred: Boolean = false,
    logo: LogoRecolour? = null,
    blankUnderAlpha: Boolean = false,
    onAspect: ((Float) -> Unit)? = null,
    onResult: ((Artwork, Boolean) -> Unit)? = null,
    error: (@Composable () -> Unit)? = null,
    fallback: (@Composable () -> Unit)? = null,
) {
    // Plebz: a channel's logo that fails gives way to the next one known for it (its guide's, the public collection's),
    // those that failed within the hour skipped (ChannelLogoChain, Plebz 2.x's LiveTvChannelLogo). Other images, and
    // logos of a server, are left as they are.
    var tried by remember(artwork) { mutableStateOf(firstAliveLogo(artwork)) }
    val first = tried
    var failed by remember(first, fallbackArtwork) { mutableStateOf(false) }
    val shown = if (failed || first == null) fallbackArtwork else first
    var gone by remember(shown) { mutableStateOf(shown == null) }
    val blur = blurred && shown == artwork
    // An image to draw: the result's, or one loaded before that the request starts on.
    var loaded by remember(shown) { mutableStateOf(false) }
    // The loaded image is opaque: nothing under it shows.
    var opaque by remember(shown) { mutableStateOf(false) }
    val under = if (blank.isSpecified) Modifier.drawBehind { if (!loaded || blankUnderAlpha && !opaque) drawRect(blank) } else Modifier
    val probe = if (LocalPerfProbe.current != null) Modifier.perfImage { loaded } else Modifier
    Box(modifier.then(probe).then(under)) {
        when {
            error != null && gone -> error()
            fallback != null && !loaded -> fallback()
        }
        if (shown != null) {
            // The loader crossfades by default (for its other images); this one shows at once.
            val context = LocalPlatformContext.current
            val display = LocalArtworkDisplay.current
            val density = LocalDensity.current.density
            val sized = remember(shown, display, density) { SizedArtwork(shown, display, density) }
            val palette = LocalPlezyColors.current.palette
            val ink = logo?.let { logoInk(palette) }
            // Plebz: a black logo reads on a dark theme too.
            val lightInk = if (palette.isDark && logo?.lightensDark == true) palette.text else null
            // Plebz: a logo (a title's, a channel's) keeps its colour.
            val greys = if (logo != null) null else plebzGreyFilter()
            val request = remember(sized, context, blur, ink, lightInk, logo) {
                val transformations = when {
                    blur -> listOf(StillBlur)
                    ink != null && logo != null -> listOf(ToneLogo(ink, logo.remapMixed))
                    lightInk != null -> listOf(LightenedLogo(lightInk))
                    else -> emptyList()
                }
                ImageRequest.Builder(context)
                    .data(sized)
                    .crossfade(false)
                    .apply { if (transformations.isNotEmpty()) transformations(transformations) }
                    .placeholderMemoryCacheKey(LoadedImageKeys[sized, transformations])
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                alignment = alignment,
                contentScale = contentScale,
                colorFilter = greys,
                onState = {
                    loaded = it is AsyncImagePainter.State.Success || it is AsyncImagePainter.State.Loading && it.painter != null
                    opaque = it is AsyncImagePainter.State.Success && it.result.image.opaque
                    if (it is AsyncImagePainter.State.Success) {
                        if (shown.server == null) ChannelLogoChain.shared.markLoaded(shown.path)
                        onResult?.invoke(shown, true)
                        if (onAspect != null) {
                            val image = it.result.image
                            if (image.width > 0 && image.height > 0) onAspect(image.width.toFloat() / image.height)
                        }
                    }
                    if (it is AsyncImagePainter.State.Error) {
                        if (first != null && shown == first && first.server == null && ChannelLogoChain.shared.isChained(first.path)) {
                            ChannelLogoChain.shared.markDead(first.path)
                            val next = ChannelLogoChain.shared.nextAlive(first.path)
                            if (next != null) {
                                tried = Artwork.fixed(next)
                                return@AsyncImage
                            }
                        }
                        onResult?.invoke(shown, false)
                        // The artwork failed and a fallback is left to try; otherwise (the fallback itself, with or
                        // without artwork before it) nothing is left.
                        if (shown == artwork && fallbackArtwork != null && fallbackArtwork != artwork) failed = true else gone = true
                    }
                },
            )
        }
    }
}

/**
 * Plebz: [artwork], or for a channel's logo whose address rests after failing ([ChannelLogoChain]) the next of its
 * logos that does not; null when all of them rest.
 */
private fun firstAliveLogo(artwork: Artwork?): Artwork? {
    if (artwork == null || artwork.server != null) return artwork
    val alive = ChannelLogoChain.shared.firstAlive(artwork.path) ?: return null
    return if (alive == artwork.path) artwork else Artwork.fixed(alive)
}

/** [artwork] for bounds Coil measures in pixels at [density] pixels per dp, on [display] ([SizedArtworkMapper]). */
@Immutable
internal data class SizedArtwork(val artwork: Artwork, val display: ArtworkDisplay, val density: Float)

/**
 * A [SizedArtwork]'s URL for the size Coil resolved for the image's bounds, turned back into dp ([Artwork.url]); an
 * unbounded side counts as unknown. Coil maps the data before it looks in its caches, so the same bucket hits them.
 */
internal object SizedArtworkMapper : Mapper<SizedArtwork, String> {
    override fun map(data: SizedArtwork, options: Options): String {
        fun dp(dimension: Dimension) = if (dimension is Dimension.Pixels) dimension.px / data.density.toDouble() else Double.POSITIVE_INFINITY
        return data.artwork.url(dp(options.size.width), dp(options.size.height), data.display)
    }
}

/** Coil's software bitmap (a [coil3.transform.Transformation]'s input) as Compose's, to draw it into another. */
internal expect fun Bitmap.toComposeBitmap(): ImageBitmap

/** Compose's bitmap as Coil's (a [coil3.transform.Transformation]'s output); on Android a hardware bitmap. */
internal expect fun ImageBitmap.toCoilBitmap(): Bitmap

/** A Coil bitmap holding straight-alpha `0xAARRGGBB` [pixels], [width] wide. */
internal expect fun argbBitmap(pixels: IntArray, width: Int, height: Int): Bitmap

/** A Compose [ImageBitmap] holding straight-alpha `0xAARRGGBB` [pixels], [width] wide. */
internal expect fun argbImageBitmap(pixels: IntArray, width: Int, height: Int): ImageBitmap

/** The image has no transparency: every pixel is opaque. */
internal expect val coil3.Image.opaque: Boolean
