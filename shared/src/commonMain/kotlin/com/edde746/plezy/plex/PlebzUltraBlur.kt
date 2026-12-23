package com.edde746.plezy.plex

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.log.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

/**
 * Plebz: the four corner colours Plex's UltraBlur takes from an image, as ARGB (opaque), for the TV ground of Home and
 * Explore under the focused title ([com.edde746.plezy.settings.AppSettings.ultraBlur]).
 */
data class UltraBlurColors(val topLeft: Int, val topRight: Int, val bottomRight: Int, val bottomLeft: Int) {
    companion object {
        /** `RRGGBB` (a leading `#` allowed) as an opaque ARGB colour; null for anything else. */
        internal fun hex(value: String?): Int? {
            val digits = value?.trim()?.removePrefix("#")?.takeIf { it.length == 6 } ?: return null
            return digits.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }
        }
    }
}

/**
 * Plebz: the four colours the server derives from the image at [imagePath] — a library path, or an absolute URL (the
 * catalogue's artwork). Null when it has none to give. The response's shape is Plex's documented one
 * (`MediaContainer.UltraBlurColors[{topLeft, topRight, bottomRight, bottomLeft}]`), as in Plebz 2.x.
 */
internal suspend fun PlexClient.fetchUltraBlurColors(imagePath: String): UltraBlurColors? = onRequests {
    val response = getWithFailover("/services/ultrablur/colors", mapOf("url" to imagePath), timeout = 5.seconds)
    val colors = response.data.mediaContainer()?.get("UltraBlurColors").firstObject() ?: return@onRequests null
    UltraBlurColors(
        UltraBlurColors.hex(colors["topLeft"].scalarString()) ?: return@onRequests null,
        UltraBlurColors.hex(colors["topRight"].scalarString()) ?: return@onRequests null,
        UltraBlurColors.hex(colors["bottomRight"].scalarString()) ?: return@onRequests null,
        UltraBlurColors.hex(colors["bottomLeft"].scalarString()) ?: return@onRequests null,
    )
}

/** Plebz: where the TV ground gets a picture's UltraBlur colours from ([UltraBlurSource]; tests give their own). */
fun interface UltraBlurColorsOf {
    suspend fun colors(artwork: Artwork): UltraBlurColors?
}

/**
 * Plebz: the UltraBlur colours of a picture, asked of its Plex server (a catalogue picture, of any online Plex server
 * [anyPlex] gives), remembered for the session, misses too: one request per picture. Pictures of other servers have none.
 */
class UltraBlurSource(private val anyPlex: () -> PlexClient?) : UltraBlurColorsOf {
    private val cache = LinkedHashMap<String, UltraBlurColors?>()

    override suspend fun colors(artwork: Artwork): UltraBlurColors? {
        val key = artwork.key
        if (key in cache) {
            val colors = cache.remove(key)
            cache[key] = colors
            return colors
        }
        val client = (artwork.server as? PlexClient) ?: if (artwork.server == null && artwork.path.startsWith("http")) anyPlex() else null
        val colors = client?.let {
            try {
                it.fetchUltraBlurColors(artwork.path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG) { "No colours for ${artwork.path}: ${e.message}" }
                null
            }
        }
        cache[key] = colors
        while (cache.size > CACHE_SIZE) cache.remove(cache.keys.first())
        return colors
    }

    private companion object {
        const val TAG = "UltraBlur"
        const val CACHE_SIZE = 300
    }
}

/** Plebz: the first online Plex server of [clients], for catalogue pictures' colours. */
fun firstPlex(clients: Collection<MediaBackend>): PlexClient? = clients.firstNotNullOfOrNull { it as? PlexClient }
