package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.scale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.Coverage
import moe.nikableh.censorka.domain.render.LazySourceSampler
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RedactionStrength
import moe.nikableh.censorka.domain.render.RenderedArea
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.blur
import moe.nikableh.censorka.domain.render.blurSource
import moe.nikableh.censorka.domain.render.pixelate
import moe.nikableh.censorka.domain.render.pixelateSource
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * Decodes the draft's source and renders it for the editor preview and the restore card, and opens encoded exports
 * for Export's preview. The activity builds it once and hands it to the routes, so composables never reach into the
 * graph.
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

    /** An encoded export for the full screen preview, sampled to [screen] with sharper parts on demand. */
    suspend fun openPicture(
        path: String,
        screen: IntSize,
    ): ViewerPicture? = openViewerPicture(path, screen, compute)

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
     * [redacted] blurred or pixelated all over, as a layer in [style] with a reference size of [reference] source pixels
     * would be.
     * [previewScale] is preview pixels per source pixel. The pixelate grid starts at the preview's corner, which is the
     * image's origin the renderer's grid starts at unless the image is cropped, turned or flipped.
     */
    suspend fun effect(
        redacted: Bitmap,
        style: RedactionStyle,
        reference: Float,
        previewScale: Float,
    ): Bitmap? =
        withContext(compute) {
            val shape = LayerShape.Stroke(listOf(Point(0f, 0f)), reference, EndCaps.Round)
            val pixels = Pixels(redacted.width, redacted.height)
            redacted.getPixels(pixels.argb, 0, redacted.width, 0, 0, redacted.width, redacted.height)
            val mask = Coverage(Mask(0, 0, pixels.width, pixels.height, ByteArray(pixels.width * pixels.height) { FULL }))
            when (style) {
                is RedactionStyle.Blur -> {
                    blur(pixels, mask, RedactionStrength.blurSigma(shape, style.strength) * previewScale)
                }

                is RedactionStyle.Pixelate -> {
                    pixelate(
                        pixels,
                        mask,
                        RedactionStrength.pixelateBlock(shape, style.strength) * previewScale,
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

    /**
     * [area] of what [effect] makes, in the preview's pixels, made from [area] and what the effect reads around it
     * alone, so it takes milliseconds where the whole preview takes hundreds. It works at
     * [screenStep] preview pixels to one pixel, about what the screen shows, and a wide blur coarser still, as a blur
     * of [BLUR_STEP_SIGMAS] pixels or more shows no finer detail. The patch may reach past the preview's right and
     * bottom edges by less than one of its pixels. Null for solid and smart fill, or an [area] off the preview.
     */
    suspend fun brushPatch(
        redacted: Bitmap,
        style: RedactionStyle,
        reference: Float,
        previewScale: Float,
        area: PixelRect,
        screenStep: Float,
    ): RenderedPatch? =
        withContext(compute) {
            val shape = LayerShape.Stroke(listOf(Point(0f, 0f)), reference, EndCaps.Round)
            val size = EffectSize.of(shape, style, previewScale) ?: return@withContext null
            patch(redacted, size, area, screenStep) { read, _ ->
                Coverage(Mask(0, 0, read.width, read.height, ByteArray(read.width * read.height) { FULL }))
            }
        }

    /**
     * [area] of [redacted] under the effect of [size] inside the coverage [mask] gives for the pixels read, a grid of
     * step preview pixels from the read's corner. See [brushPatch] for the step.
     */
    private fun patch(
        redacted: Bitmap,
        size: EffectSize,
        area: PixelRect,
        screenStep: Float,
        mask: (read: PixelRect, step: Int) -> Coverage?,
    ): RenderedPatch? {
        val (sigma, block) = size
        var step =
            if (sigma != null) {
                powerOfTwoAtMost(max(screenStep, sigma / BLUR_STEP_SIGMAS))
            } else {
                powerOfTwoAtMost(min(screenStep, block!! / 2))
            }
        // A mark wider than the screen, or a coarse effect round a fine grid, would read too much to land in time
        var cut = patchArea(redacted, area, step, sigma, block) ?: return null
        while (max(cut.read.width, cut.read.height) > MAX_PATCH_READ) {
            step *= 2
            cut = patchArea(redacted, area, step, sigma, block) ?: return null
        }
        val (wanted, read) = cut
        val pixels = sample(redacted, read, step)
        val coverage = mask(read, step) ?: return null
        if (sigma != null) {
            blur(pixels, coverage, sigma / step)
        } else {
            pixelate(pixels, coverage, block!! / step, -read.left.toFloat(), -read.top.toFloat())
        }
        val offset = (wanted.top - read.top) * read.width + wanted.left - read.left
        return RenderedPatch(
            Bitmap.createBitmap(pixels.argb, offset, read.width, wanted.width, wanted.height, Bitmap.Config.ARGB_8888),
            PixelRect(wanted.left * step, wanted.top * step, wanted.width * step, wanted.height * step),
        )
    }

    /** [area] in a grid of [step] preview pixels, and what blur or pixelate reads to set it. */
    private fun patchArea(
        redacted: Bitmap,
        area: PixelRect,
        step: Int,
        sigma: Float?,
        block: Float?,
    ): PatchCut? {
        val columns = (redacted.width + step - 1) / step
        val rows = (redacted.height + step - 1) / step
        val left = area.left.coerceAtLeast(0) / step
        val top = area.top.coerceAtLeast(0) / step
        val wanted =
            PixelRect(left, top, (area.right + step - 1) / step - left, (area.bottom + step - 1) / step - top)
                .intersect(PixelRect(0, 0, columns, rows))
        if (wanted.isEmpty) return null
        val read =
            if (sigma != null) {
                blurSource(wanted, sigma / step, columns, rows)
            } else {
                pixelateSource(wanted, block!! / step, 0f, 0f, columns, rows)
            }
        return PatchCut(wanted, read)
    }

    /** [read] of [redacted] shrunk [step] times, each pixel near the average of the [step] by [step] it covers. */
    private fun sample(
        redacted: Bitmap,
        read: PixelRect,
        step: Int,
    ): Pixels {
        val x = read.left * step
        val y = read.top * step
        val width = min(read.right * step, redacted.width) - x
        val height = min(read.bottom * step, redacted.height) - y
        var bitmap =
            if (step == 1) {
                Bitmap.createBitmap(redacted, x, y, width, height)
            } else {
                // Halving at a time keeps each filtered pixel an average of the four under it
                Bitmap.createBitmap(redacted, x, y, width, height, Matrix().apply { setScale(HALF, HALF) }, true)
            }
        var size = step / 2
        while (size > 1) {
            bitmap = bitmap.scale((bitmap.width + 1) / 2, (bitmap.height + 1) / 2)
            size /= 2
        }
        if (bitmap.width != read.width || bitmap.height != read.height) {
            bitmap = bitmap.scale(read.width, read.height)
        }
        val pixels = Pixels(read.width, read.height)
        bitmap.getPixels(pixels.argb, 0, read.width, 0, 0, read.width, read.height)
        return pixels
    }
}

private data class PatchCut(
    val wanted: PixelRect,
    val read: PixelRect,
)

/** A patch of an effect, [bitmap] stretched over [area] of the preview, in its pixels. */
class RenderedPatch(
    val bitmap: Bitmap,
    val area: PixelRect,
)

/** A blur's sigma or a pixelate block, in preview pixels. One of them is set. */
private data class EffectSize(
    val sigma: Float?,
    val block: Float?,
) {
    companion object {
        /** The effect of [style] for [shape] in a preview of [previewScale] pixels per image pixel, or null when it has none. */
        fun of(
            shape: LayerShape,
            style: RedactionStyle,
            previewScale: Float,
        ): EffectSize? =
            when (style) {
                is RedactionStyle.Blur -> EffectSize(RedactionStrength.blurSigma(shape, style.strength) * previewScale, null)
                is RedactionStyle.Pixelate -> EffectSize(null, RedactionStrength.pixelateBlock(shape, style.strength) * previewScale)
                else -> null
            }
    }
}

private fun powerOfTwoAtMost(value: Float): Int {
    var step = 1
    while (step * 2 <= value) step *= 2
    return step
}

private const val FULL: Byte = -1
private const val HALF = 0.5f

/** Grid pixels per blur sigma a patch keeps, about where a Gaussian stops showing its sampling. */
private const val BLUR_STEP_SIGMAS = 4f

/** The longest side a patch reads, so it renders in a few milliseconds. */
private const val MAX_PATCH_READ = 384

