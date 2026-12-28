package moe.nikableh.censorka.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.ImageDecoder
import android.os.Build
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.ExportFlattener
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.data.export.FlattenedImage
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TIGHT_BLUR_MEMORY
import moe.nikableh.censorka.domain.render.paints
import moe.nikableh.censorka.render.clearGainmap
import moe.nikableh.censorka.render.edit
import moe.nikableh.censorka.render.flattened
import moe.nikableh.censorka.render.render
import moe.nikableh.censorka.render.takeGainmap
import moe.nikableh.censorka.render.toOutputFrame
import java.io.File
import java.io.IOException

/**
 * A flattened export held as a bitmap. Closing it frees the pixels. [gainMap] is one with the redactions made in it, to
 * be written with the picture. One [bitmap] still has on it is never written.
 */
class BitmapImage(
    val bitmap: Bitmap,
    val gainMap: Gainmap? = null,
) : FlattenedImage {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun close() = bitmap.recycle()
}

/**
 * Decodes the draft's copy of the source at full size with [ImageDecoder], which applies the EXIF orientation and
 * converts to sRGB as the preview does, so the layers land where the editor drew them. The visible layers are drawn
 * fully opaque in place, on the flat page when the document has corners, and the image transform comes last. A gain map
 * that is kept goes the same way at its own size, with the cells under the layers cleared.
 *
 * The bitmap lies outside the Java heap and the renderer reads it a piece at a time, so a photo larger than the heap
 * exports too. When that still runs out of memory and a blur is among the layers, everything is done again from the
 * file with the large blurs averaged, so an export that fits keeps the exact blur. [openSource] exists for the host
 * tests, where [ImageDecoder] cannot read a file.
 */
class AndroidExportFlattener(
    private val renderer: RedactionRenderer,
    private val samplers: SourceSamplers,
    private val dispatchers: AppDispatchers,
    private val openSource: (path: String) -> ImageDecoder.Source = { ImageDecoder.createSource(File(it)) },
) : ExportFlattener {
    override suspend fun flatten(
        document: Document,
        files: DraftFiles,
        keepHdr: Boolean,
    ): FlattenResult {
        val exact = flatten(document, files, keepHdr, Long.MAX_VALUE)
        if (exact != FlattenResult.Failed(ExportFailure.NotEnoughMemory)) return exact
        val blurs =
            document.layers
                .filterNot { it.hidden }
                .paints()
                .any { it.style is RedactionStyle.Blur }
        return if (blurs) flatten(document, files, keepHdr, TIGHT_BLUR_MEMORY) else exact
    }

    private suspend fun flatten(
        document: Document,
        files: DraftFiles,
        keepHdr: Boolean,
        blurMemory: Long,
    ): FlattenResult {
        val visible = document.layers.any { !it.hidden }
        val decoded =
            when (val result = withContext(dispatchers.io) { decode(files.sourcePath, keepHdr) }) {
                is Decoded.Image -> result
                is Decoded.Failed -> return FlattenResult.Failed(result.reason)
            }
        val photo = decoded.bitmap
        val gainMap = decoded.gainMap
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
            samplers.openLazily(files, document.photoSize, document.corners).use { sampler ->
                if (visible) renderer.render(document, page, RenderMode.Export, sampler, blurMemory)
                if (gainMap != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    withContext(dispatchers.compute) { gainMap.edit(document, renderer, sampler) }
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
        return FlattenResult.Flattened(BitmapImage(flattened, gainMap))
    }

    private fun decode(
        path: String,
        keepHdr: Boolean,
    ): Decoded {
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
            val gainMap = if (keepHdr) bitmap.takeGainmap() else null
            Decoded.Image(toExportPixels(bitmap), gainMap)
        } catch (e: OutOfMemoryError) {
            bitmap.recycle()
            Decoded.Failed(ExportFailure.NotEnoughMemory)
        }
    }

    private sealed interface Decoded {
        class Image(
            val bitmap: Bitmap,
            val gainMap: Gainmap?,
        ) : Decoded

        class Failed(
            val reason: ExportFailure,
        ) : Decoded
    }
}

/**
 * The decoded source as the renderer and the encoder need it: 8 bit ARGB in sRGB with no gain map. An Ultra HDR gain
 * map holds the picture under the redactions, and `Bitmap.compress` writes an ICC profile for any colour space but
 * sRGB. Returns [bitmap] itself when it already fits, and otherwise a new bitmap, after recycling [bitmap].
 */
fun toExportPixels(bitmap: Bitmap): Bitmap {
    bitmap.clearGainmap()
    val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
    if (bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.colorSpace == srgb) return bitmap
    // 10 bit HEIC and AVIF decode wider than 8 bits, and an HDR one can keep a wide or linear colour space. Drawing
    // converts both, where Bitmap.copy keeps the colour space
    val pixels = createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888, bitmap.hasAlpha(), srgb)
    Canvas(pixels).drawBitmap(bitmap, 0f, 0f, null)
    bitmap.recycle()
    return pixels
}
