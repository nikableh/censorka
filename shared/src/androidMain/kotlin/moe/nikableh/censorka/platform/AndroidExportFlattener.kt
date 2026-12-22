package moe.nikableh.censorka.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.os.Build
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.ExportFlattener
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.data.export.FlattenedImage
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.render.flattened
import moe.nikableh.censorka.render.render
import moe.nikableh.censorka.render.toOutputFrame
import java.io.File
import java.io.IOException

/** A flattened export held as a bitmap. Closing it frees the pixels. */
class BitmapImage(
    val bitmap: Bitmap,
) : FlattenedImage {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun close() = bitmap.recycle()
}

/**
 * Decodes the draft's copy of the source at full size with [ImageDecoder], which applies the EXIF orientation and
 * converts to sRGB as the preview does, so the layers land where the editor drew them. The visible layers are drawn
 * fully opaque in place, on the flat page when the document has corners, and the image transform comes last.
 *
 * The renderer reads the pixels into an array on the Java heap, 4 bytes a pixel, so a source that needs more than
 * the heap has free is refused as [ExportFailure.NotEnoughMemory] before anything is decoded. [openSource] exists for
 * the host tests, where [ImageDecoder] cannot read a file.
 */
class AndroidExportFlattener(
    private val renderer: RedactionRenderer,
    private val samplers: SourceSamplers,
    private val dispatchers: AppDispatchers,
    private val openSource: (path: String) -> ImageDecoder.Source = { ImageDecoder.createSource(File(it)) },
    private val freeHeap: () -> Long = ::freeHeapBytes,
) : ExportFlattener {
    override suspend fun flatten(
        document: Document,
        sourcePath: String,
    ): FlattenResult {
        val visible = document.layers.any { !it.hidden }
        val stored = withContext(dispatchers.io) { storedSize(sourcePath) } ?: return FlattenResult.Failed(ExportFailure.SourceUnreadable)
        // A page may come out larger than its photo, and the layers are drawn on the page
        val drawn = if (document.corners == null) stored else document.imageSize
        if (visible && drawn.width.toLong() * drawn.height * BYTES_PER_PIXEL > freeHeap()) {
            return FlattenResult.Failed(ExportFailure.NotEnoughMemory)
        }
        val photo =
            when (val result = withContext(dispatchers.io) { decode(sourcePath) }) {
                is Decoded.Image -> result.bitmap
                is Decoded.Failed -> return FlattenResult.Failed(result.reason)
            }
        if (photo.width != document.photoSize.width || photo.height != document.photoSize.height) {
            photo.recycle()
            return FlattenResult.Failed(ExportFailure.SourceUnreadable)
        }
        var page = photo
        var output: Bitmap? = null
        try {
            document.corners?.let { corners ->
                page = withContext(dispatchers.compute) { photo.flattened(document.photoSize, corners) }
                photo.recycle()
            }
            if (visible) {
                samplers.openLazily(sourcePath, document.photoSize, document.corners).use { sampler ->
                    renderer.render(document, page, RenderMode.Export, sampler)
                }
            }
            output = withContext(dispatchers.compute) { page.toOutputFrame(document.imageSize, document.transform) }
        } catch (e: IOException) {
            return FlattenResult.Failed(ExportFailure.SourceUnreadable)
        } catch (e: OutOfMemoryError) {
            return FlattenResult.Failed(ExportFailure.NotEnoughMemory)
        } finally {
            if (output !== page) page.recycle()
        }
        val flattened = output ?: return FlattenResult.Failed(ExportFailure.WriteFailed)
        clearGainmap(flattened)
        return FlattenResult.Flattened(BitmapImage(flattened))
    }

    private fun storedSize(path: String): ImageSize? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) ImageSize(bounds.outWidth, bounds.outHeight) else null
    }

    private fun decode(path: String): Decoded {
        val bitmap =
            try {
                ImageDecoder.decodeBitmap(openSource(path)) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                }
            } catch (e: IOException) {
                return Decoded.Failed(ExportFailure.SourceUnreadable)
            } catch (e: OutOfMemoryError) {
                return Decoded.Failed(ExportFailure.NotEnoughMemory)
            }
        return try {
            Decoded.Image(toExportPixels(bitmap))
        } catch (e: OutOfMemoryError) {
            bitmap.recycle()
            Decoded.Failed(ExportFailure.NotEnoughMemory)
        }
    }

    private sealed interface Decoded {
        class Image(
            val bitmap: Bitmap,
        ) : Decoded

        class Failed(
            val reason: ExportFailure,
        ) : Decoded
    }

    private companion object {
        const val BYTES_PER_PIXEL = 4L
    }
}

/**
 * The decoded source as the renderer and the encoder need it: 8 bit ARGB in sRGB with no gain map. An Ultra HDR gain
 * map holds the picture under the redactions, and `Bitmap.compress` writes an ICC profile for any colour space but
 * sRGB. Returns [bitmap] itself when it already fits, and otherwise a new bitmap, after recycling [bitmap].
 */
fun toExportPixels(bitmap: Bitmap): Bitmap {
    clearGainmap(bitmap)
    val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
    if (bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.colorSpace == srgb) return bitmap
    // 10 bit HEIC and AVIF decode wider than 8 bits, and an HDR one can keep a wide or linear colour space. Drawing
    // converts both, where Bitmap.copy keeps the colour space
    val pixels = createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888, bitmap.hasAlpha(), srgb)
    Canvas(pixels).drawBitmap(bitmap, 0f, 0f, null)
    bitmap.recycle()
    return pixels
}

/** Removes an HDR gain map, which `Bitmap.compress` would otherwise write back out as Ultra HDR. */
fun clearGainmap(bitmap: Bitmap) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && bitmap.hasGainmap()) bitmap.gainmap = null
}

/** What the Java heap can still grow by: its ceiling minus what is in use now, garbage included. */
private fun freeHeapBytes(): Long {
    val runtime = Runtime.getRuntime()
    return runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
}
