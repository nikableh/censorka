package moe.nikableh.censorka.render

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.LazySourceSampler
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderedArea
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.StrengthFloor
import moe.nikableh.censorka.domain.render.blur
import moe.nikableh.censorka.domain.render.pixelate
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import java.io.IOException

/**
 * Decodes the draft's source and renders it for the editor preview and the restore card. The activity builds it once
 * and hands it to the routes, so composables never reach into the graph.
 */
class PreviewRendering(
    private val renderer: RedactionRenderer,
    private val samplers: SourceSamplers,
    private val decoder: AndroidPhotoDecoder,
    private val compute: CoroutineDispatcher,
) {
    /** Null when the file does not decode. */
    suspend fun decode(
        path: String,
        maxSide: Int,
    ): Bitmap? = decoder.decode(path, maxSide)

    /**
     * Full resolution reads of the source for smart fill and the eyedropper, measured at [imageSize]. It opens on first
     * use, so a draft with no smart fill layer never decodes the whole source. The caller keeps one per open image, so
     * medians are read once, and closes it when done.
     */
    fun sampler(
        path: String,
        imageSize: ImageSize,
    ): LazySourceSampler = samplers.openLazily(path, imageSize)

    /** Null when the source can no longer be read for smart fill. */
    suspend fun render(
        document: Document,
        base: Bitmap,
        sampler: LazySourceSampler,
    ): PreviewImages? =
        try {
            renderer.renderPreview(document, base, sampler, compute)
        } catch (e: IOException) {
            null
        }

    /**
     * The rendered area around [rect] at full resolution, or [kept] when it already covers it. Null when the source can
     * no longer be read.
     */
    suspend fun region(
        document: Document,
        sampler: LazySourceSampler,
        rect: PixelRect,
        kept: RenderedArea?,
    ): RenderedArea? =
        try {
            renderer.renderArea(document, sampler.get(), rect, kept)
        } catch (e: IOException) {
            null
        }

    /**
     * [redacted] blurred or pixelated all over, as a stroke [strokeWidth] source pixels wide in [style] would be.
     * [previewScale] is preview pixels per source pixel. The pixelate grid starts at the preview's corner rather than
     * the stroke's, which only a stroke in progress shows.
     */
    suspend fun brushEffect(
        redacted: Bitmap,
        style: RedactionStyle,
        strokeWidth: Float,
        previewScale: Float,
    ): Bitmap? =
        withContext(compute) {
            val shape = LayerShape.Stroke(listOf(Point(0f, 0f)), strokeWidth, TipShape.Round, EndCaps.Round)
            val pixels = Pixels(redacted.width, redacted.height)
            redacted.getPixels(pixels.argb, 0, redacted.width, 0, 0, redacted.width, redacted.height)
            val mask = Mask(0, 0, pixels.width, pixels.height, ByteArray(pixels.width * pixels.height) { FULL })
            when (style) {
                is RedactionStyle.Blur -> {
                    blur(pixels, mask, StrengthFloor.blurSigma(shape, style.strength) * previewScale)
                }

                is RedactionStyle.Pixelate -> {
                    pixelate(
                        pixels,
                        mask,
                        StrengthFloor.pixelateBlock(shape, style.strength) * previewScale,
                        0f,
                        0f,
                    )
                }

                else -> {
                    return@withContext null
                }
            }
            Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
        }
}

private const val FULL: Byte = -1
