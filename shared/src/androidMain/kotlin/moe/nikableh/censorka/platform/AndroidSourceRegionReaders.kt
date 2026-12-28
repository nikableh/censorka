package moe.nikableh.censorka.platform

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.ExifOrientation
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.SourceRegionReader
import moe.nikableh.censorka.domain.render.SourceRegionReaders
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Reads the source at full resolution. [BitmapRegionDecoder] decodes the stored pixel grid without the EXIF
 * orientation, so rectangles map through [ExifOrientation] on the way in and pixels on the way out. Its reference
 * page lists JPEG, PNG, WebP, HEIF and AVIF without saying from which API level. AVIF and any other type, PNG or WebP
 * with any orientation but normal, a file it refuses, and one whose oriented size disagrees with the document fall
 * back to one [ImageDecoder] decode kept for the reader's life.
 * That decode is at full size up to [FALLBACK_BUDGET] pixels and sampled down past it.
 */
class AndroidSourceRegionReaders(
    private val dispatchers: AppDispatchers,
) : SourceRegionReaders {
    override suspend fun open(
        path: String,
        imageSize: ImageSize,
    ): SourceRegionReader? =
        withContext(dispatchers.io) {
            regionReader(path)?.takeIf { it.imageSize == imageSize || it.closeAndFail() } ?: decodedReader(path, imageSize)
        }

    // Only formats whose orientation ExifInterface reads on API 33. For others a missing tag cannot be told from an
    // unread one, and a wrong guess would mirror or turn every read
    @SuppressLint("ExifInterface") // The platform class's known bugs are on Android versions below minSdk 33
    private fun regionReader(path: String): RegionReader? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outMimeType !in ORIENTED_TYPES) return null
        val orientation =
            try {
                ExifOrientation.fromExif(android.media.ExifInterface(path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1))
            } catch (e: IOException) {
                return null
            }
        // The size check after opening cannot catch a decoder that skips a flip or a half turn. ImageDecoder applies
        // EXIF orientation to JPEG and HEIF, but PNG eXIf and WebP EXIF support on API 33 is unconfirmed
        if (orientation != ExifOrientation.Normal && bounds.outMimeType !in ORIENTATION_APPLIED_TYPES) return null
        val decoder =
            try {
                BitmapRegionDecoder.newInstance(path)
            } catch (e: IOException) {
                return null
            }
        return RegionReader(decoder, orientation, dispatchers)
    }

    private fun decodedReader(
        path: String,
        imageSize: ImageSize,
    ): SourceRegionReader? {
        val bitmap =
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                    val pixels = info.size.width.toLong() * info.size.height
                    decoder.setTargetSampleSize(max(1, ceil(sqrt(pixels.toDouble() / FALLBACK_BUDGET)).toInt()))
                }
            } catch (e: IOException) {
                return null
            } catch (e: OutOfMemoryError) {
                return null
            }
        val argb = bitmap.toArgb8888() ?: return null
        // Same shape as the document, or the decoders disagree about the orientation and nothing here can be trusted
        val sameShape = argb.width == argb.height || (argb.width > argb.height) == (imageSize.width > imageSize.height)
        if (!sameShape) {
            argb.recycle()
            return null
        }
        return DecodedReader(argb, imageSize, dispatchers)
    }

    private fun RegionReader.closeAndFail(): Boolean {
        close()
        return false
    }

    private class RegionReader(
        private val decoder: BitmapRegionDecoder,
        private val orientation: ExifOrientation,
        private val dispatchers: AppDispatchers,
    ) : SourceRegionReader {
        private val stored = ImageSize(decoder.width, decoder.height)
        private val guard = ReadGuard { decoder.recycle() }

        override val imageSize: ImageSize = orientation.orientedSize(stored)

        override suspend fun read(
            rect: PixelRect,
            sampleSize: Int,
        ): Pixels = withContext(dispatchers.io) { coarserOnOutOfMemory(rect, sampleSize) { step -> decode(rect, step) } }

        private fun decode(
            rect: PixelRect,
            sampleSize: Int,
        ): Pixels {
            val area = orientation.storedRect(rect, stored)
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
                }
            val bitmap =
                guard.reading {
                    synchronized(decoder) {
                        decoder.decodeRegion(android.graphics.Rect(area.left, area.top, area.right, area.bottom), options)
                    }
                } ?: throw IOException("Region $area did not decode")
            val pixels =
                try {
                    bitmap.toPixels()
                } finally {
                    bitmap.recycle()
                }
            return orientation.toOriented(pixels)
        }

        override fun close() = guard.close()
    }

    /**
     * The whole source, decoded once with the orientation applied. [bitmap] may be sampled down from [imageSize], and
     * reads then come back at its resolution.
     */
    private class DecodedReader(
        private val bitmap: Bitmap,
        override val imageSize: ImageSize,
        private val dispatchers: AppDispatchers,
    ) : SourceRegionReader {
        private val factor = imageSize.scaleTo(bitmap.width, bitmap.height)
        private val guard = ReadGuard { bitmap.recycle() }

        override suspend fun read(
            rect: PixelRect,
            sampleSize: Int,
        ): Pixels = withContext(dispatchers.io) { coarserOnOutOfMemory(rect, sampleSize) { step -> sample(rect, step) } }

        private fun sample(
            rect: PixelRect,
            sampleSize: Int,
        ): Pixels {
            // Source pixels per pixel handed back
            val span = sampleSize / factor
            val width = max(1, ceil(rect.width / span).toInt())
            val height = max(1, ceil(rect.height / span).toInt())
            val left = (rect.left * factor).toInt().coerceIn(0, bitmap.width - 1)
            val top = (rect.top * factor).toInt().coerceIn(0, bitmap.height - 1)
            val right = ceil(rect.right * factor).toInt().coerceIn(left + 1, bitmap.width)
            val bottom = ceil(rect.bottom * factor).toInt().coerceIn(top + 1, bitmap.height)
            // One bitmap row at a time, so a coarse read of a large area needs no buffer the size of that area
            val row = IntArray(right - left)
            val out = IntArray(width * height)
            guard.reading {
                for (y in 0 until height) {
                    val by = ((rect.top + (y + 0.5f) * span) * factor).toInt().coerceIn(top, bottom - 1)
                    bitmap.getPixels(row, 0, right - left, left, by, right - left, 1)
                    for (x in 0 until width) {
                        val bx = (((rect.left + (x + 0.5f) * span) * factor).toInt() - left).coerceIn(0, right - left - 1)
                        out[y * width + x] = row[bx]
                    }
                }
            }
            return Pixels(width, height, out)
        }

        override fun close() = guard.close()
    }

    private companion object {
        val ORIENTED_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/heif", "image/heic")

        /** Types whose EXIF orientation ImageDecoder, which measured the document, is known to apply. */
        val ORIENTATION_APPLIED_TYPES = setOf("image/jpeg", "image/heif", "image/heic")

        /** 64 MB of ARGB, a 16 MP photo at full size. */
        const val FALLBACK_BUDGET = 16L * 1024 * 1024
    }
}

/**
 * Frees a reader's native memory on close, or after the read in progress when close comes during one, since the
 * editor closes its sampler while a preview render may still be reading.
 */
private class ReadGuard(
    private val release: () -> Unit,
) {
    private var closed = false
    private var reads = 0

    fun <T> reading(block: () -> T): T {
        synchronized(this) {
            if (closed) throw CancellationException("Reader closed")
            reads++
        }
        try {
            return block()
        } finally {
            synchronized(this) {
                reads--
                if (closed && reads == 0) release()
            }
        }
    }

    fun close() =
        synchronized(this) {
            if (!closed) {
                closed = true
                if (reads == 0) release()
            }
        }
}

/**
 * Runs [read] at [sampleSize], doubling it after each out of memory error. The reader contract lets a read come back
 * coarser, which beats failing the editor on a large blur.
 */
private inline fun coarserOnOutOfMemory(
    rect: PixelRect,
    sampleSize: Int,
    read: (step: Int) -> Pixels,
): Pixels {
    var step = sampleSize.coerceAtLeast(1)
    while (true) {
        try {
            return read(step)
        } catch (e: OutOfMemoryError) {
            if (step >= MAX_OOM_STEP) throw IOException("Region $rect did not fit in memory", e)
            step *= 2
        }
    }
}

/** A read that runs out of memory retries coarser up to this sample size. */
private const val MAX_OOM_STEP = 64

private fun Bitmap.toPixels(): Pixels {
    val source = toArgb8888() ?: throw IOException("Region did not convert to ARGB_8888")
    val pixels = Pixels(source.width, source.height)
    source.getPixels(pixels.argb, 0, source.width, 0, 0, source.width, source.height)
    if (source !== this) source.recycle()
    return pixels
}

// 10 bit HEIC and AVIF decode wider than 8 bits, and the renderer works on 8 bit ARGB
private fun Bitmap.toArgb8888(): Bitmap? = if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)
