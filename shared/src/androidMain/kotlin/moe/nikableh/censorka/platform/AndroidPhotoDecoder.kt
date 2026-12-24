package moe.nikableh.censorka.platform

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import androidx.core.net.toUri
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.image.PhotoDecoder
import moe.nikableh.censorka.domain.geometry.ImageSize
import java.io.File
import java.io.IOException
import kotlin.math.max

/**
 * Decodes with [ImageDecoder], which applies the EXIF orientation itself. Bitmaps come out mutable, software backed,
 * ARGB_8888 and in sRGB, so the renderer can read and write their pixels. [openSource] exists for the host tests, where
 * [ImageDecoder] cannot read a file.
 */
class AndroidPhotoDecoder(
    private val dispatchers: AppDispatchers,
    private val openSource: (path: String) -> ImageDecoder.Source = { ImageDecoder.createSource(File(it)) },
) : PhotoDecoder {
    override suspend fun readSize(path: String): ImageSize? =
        withContext(dispatchers.io) {
            var header: ImageSize? = null
            val bitmap =
                decode(path) { width, height ->
                    header = ImageSize(width, height)
                    max(1, max(width, height) / PROBE_SIDE)
                } ?: return@withContext null
            val probe = ImageSize(bitmap.width, bitmap.height)
            bitmap.recycle()
            val size = header ?: return@withContext null
            // The header size is not documented as oriented, so the probe's own shape settles it
            val swapped = (probe.width > probe.height) != (size.width > size.height) && probe.width != probe.height
            if (swapped) ImageSize(size.height, size.width) else size
        }

    /**
     * Decodes the image at [path] with its longer side at most [maxSide] pixels, or at full size when [maxSide] is null.
     * Null when it does not decode. The editor preview passes the draft's source path.
     */
    suspend fun decode(
        path: String,
        maxSide: Int?,
    ): Bitmap? = decode(openSource(path), maxSide)

    /**
     * The image a share points at, as [decode] does for a file. Null for anything but a content URI, as the importer
     * reads, and when the grant is gone, which it can be after the task comes back from Recents.
     */
    suspend fun decode(
        resolver: ContentResolver,
        uri: String,
        maxSide: Int,
    ): Bitmap? {
        val parsed = uri.toUri()
        if (parsed.scheme != ContentResolver.SCHEME_CONTENT) return null
        return try {
            decode(ImageDecoder.createSource(resolver, parsed), maxSide)
        } catch (e: SecurityException) {
            null
        }
    }

    private suspend fun decode(
        source: ImageDecoder.Source,
        maxSide: Int?,
    ): Bitmap? =
        withContext(dispatchers.io) {
            val bitmap =
                decode(source) { width, height ->
                    if (maxSide == null) 1 else max(1, (max(width, height) + maxSide - 1) / maxSide)
                } ?: return@withContext null
            if (bitmap.config == Bitmap.Config.ARGB_8888) return@withContext bitmap
            // 10 bit HEIC and AVIF decode wider than 8 bits, and the renderer works on 8 bit ARGB
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            bitmap.recycle()
            copy
        }

    private fun decode(
        path: String,
        sampleSize: (width: Int, height: Int) -> Int,
    ): Bitmap? = decode(openSource(path), sampleSize)

    private fun decode(
        source: ImageDecoder.Source,
        sampleSize: (width: Int, height: Int) -> Int,
    ): Bitmap? =
        try {
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height))
            }
        } catch (e: IOException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }

    private companion object {
        const val PROBE_SIDE = 256
    }
}
