package com.edde746.plezy.ui.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.os.Build
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.bitmapConfig
import coil3.request.maxBitmapSize
import coil3.size.Precision
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.ByteString.Companion.decodeHex
import java.io.ByteArrayInputStream

/**
 * Plebz: decodes a JPEG or PNG at least twice as large as its place without aliasing ([plebzShrink]); every other image
 * goes to the next decoder, Coil's. Coil's hands the shrink to Android's codecs, which keep one pixel in three (a PNG's:
 * in two) and drop the rest: a 2000 px poster drawn 260 px wide had torn lettering, a 1000 px crest in a 32 px place
 * jagged edges (the user's report 2026-12-23).
 */
internal class PlebzShrinkingDecoder(
    private val result: SourceFetchResult,
    private val options: Options,
    private val loader: ImageLoader,
    private val jpeg: Boolean,
) : Decoder {
    override suspend fun decode(): DecodeResult? = permits.withPermit { shrunk() } ?: next()?.decode()

    @OptIn(ExperimentalCoilApi::class)
    private fun shrunk(): DecodeResult? {
        // The file in the disk cache, or the bytes of an image without one (peeked: the next decoder may read them yet).
        val path = result.source.fileOrNull()?.toString()
        val bytes = if (path == null) result.source.source().peek().readByteArray() else null
        fun decode(with: BitmapFactory.Options): Bitmap? =
            if (path != null) BitmapFactory.decodeFile(path, with) else BitmapFactory.decodeByteArray(bytes, 0, bytes!!.size, with)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        val target = DecodeUtils.computeDstSize(width, height, options.size, options.scale, options.maxBitmapSize)
        val multiplier = DecodeUtils.computeSizeMultiplier(width, height, target.first, target.second, options.scale, options.maxBitmapSize)
        if (multiplier > 0.5) return null
        // A picture turned by its header is the next decoder's: this one would show it lying.
        if (jpeg && turned(path, bytes)) return null
        val wantedWidth = (multiplier * width).toInt().coerceAtLeast(1)
        val wantedHeight = (multiplier * height).toInt().coerceAtLeast(1)

        val hardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && options.bitmapConfig == Bitmap.Config.HARDWARE
        val way = plebzShrink(width, height, wantedWidth, wantedHeight, codecAverages = jpeg)
        var bitmap = decode(
            BitmapFactory.Options().apply {
                inSampleSize = way.sample
                inScaled = false
                inPreferredConfig = if (hardware) Bitmap.Config.ARGB_8888 else options.bitmapConfig
            },
        ) ?: return null
        repeat(way.halvings) { bitmap = bitmap.at((bitmap.width / 2).coerceAtLeast(1), (bitmap.height / 2).coerceAtLeast(1)) }
        bitmap = bitmap.at(wantedWidth, wantedHeight)
        if (hardware) bitmap.copy(Bitmap.Config.HARDWARE, false)?.let { onGpu -> bitmap.recycle(); bitmap = onGpu }
        return DecodeResult(bitmap.asImage(), isSampled = true)
    }

    /** This bitmap drawn smoothly at [width] × [height], itself gone; itself where it has the size. */
    private fun Bitmap.at(width: Int, height: Int): Bitmap {
        val scaled = Bitmap.createScaledBitmap(this, width, height, true)
        if (scaled !== this) recycle()
        return scaled
    }

    private fun turned(path: String?, bytes: ByteArray?): Boolean = runCatching {
        val exif = if (path != null) ExifInterface(path) else ExifInterface(ByteArrayInputStream(bytes))
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) > ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(false)

    /** The decoder that would have this image without this one. */
    private fun next(): Decoder? {
        var index = 0
        while (true) {
            val (decoder, at) = loader.components.newDecoder(result, options, loader, index) ?: return null
            if (decoder !is PlebzShrinkingDecoder) return decoder
            index = at + 1
        }
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            val source = result.source.source()
            val jpeg = source.rangeEquals(0, JPEG)
            if (!jpeg && !source.rangeEquals(0, PNG)) return null
            return PlebzShrinkingDecoder(result, options, imageLoader, jpeg)
        }
    }

    private companion object {
        val JPEG = "ffd8ff".decodeHex()
        val PNG = "89504e470d0a1a0a".decodeHex()

        /** As many at once as Coil's own decoders. */
        val permits = Semaphore(4)
    }
}
