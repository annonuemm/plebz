package com.edde746.plezy.ui.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import coil3.Bitmap
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.edde746.plezy.image.logoColours
import com.edde746.plezy.image.logoGround
import com.edde746.plezy.plex.UltraBlurColors
import kotlinx.coroutines.CancellationException

/**
 * Plebz: the ground in the colours of the logo at [url] (a streaming service's or studio's, [logoGround]), for
 * "Hintergrund in Posterfarben"; null while it loads, for a logo without colour, or without [url]. Read once per logo
 * and session from a small copy of it.
 */
@Composable
internal fun rememberLogoGround(url: String?): State<UltraBlurColors?> {
    val context = LocalPlatformContext.current
    val ground = remember(url) { mutableStateOf(url?.let { LOGO_GROUNDS[it] }) }
    LaunchedEffect(url) {
        if (url == null || url in LOGO_GROUNDS) return@LaunchedEffect
        val probe = LogoColourProbe()
        try {
            SingletonImageLoader.get(context).execute(
                ImageRequest.Builder(context)
                    .data(url)
                    .size(LOGO_PROBE_SIZE, LOGO_PROBE_SIZE)
                    // Each read runs the probe: a copy kept in memory would skip it.
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .transformations(probe)
                    .build(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@LaunchedEffect
        }
        val colours = probe.colours ?: return@LaunchedEffect
        val made = logoGround(colours)
        LOGO_GROUNDS[url] = made
        while (LOGO_GROUNDS.size > LOGO_CACHE_SIZE) LOGO_GROUNDS.remove(LOGO_GROUNDS.keys.first())
        ground.value = made
    }
    return ground
}

/**
 * The address of [url]'s logo in its own colours: TMDB's duotone copies (white on grey, Seerr's brand tiles) are read
 * from the plain file instead.
 */
internal fun trueColourLogo(url: String): String = url.replace(DUOTONE, "w185")

private val DUOTONE = Regex("""w\d+_filter\([^)]*\)""")

/** Reads the colours of the image it is given and hands the image on unchanged. */
private class LogoColourProbe : Transformation() {
    override val cacheKey = "plebzLogoColours"

    var colours: List<Int>? = null

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val image = input.toComposeBitmap()
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        colours = logoColours(pixels, image.width, image.height, stride = 1)
        return input
    }
}

/** Logos read this session (misses too), touched only on the main thread. */
private val LOGO_GROUNDS = LinkedHashMap<String, UltraBlurColors?>()

private const val LOGO_PROBE_SIZE = 96
private const val LOGO_CACHE_SIZE = 200
