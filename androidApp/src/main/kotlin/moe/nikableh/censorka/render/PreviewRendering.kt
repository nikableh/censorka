package moe.nikableh.censorka.render

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.scale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.Coverage
import moe.nikableh.censorka.domain.render.HeldRender
import moe.nikableh.censorka.domain.render.LazySourceSampler
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RedactionStrength
import moe.nikableh.censorka.domain.render.RenderedArea
import moe.nikableh.censorka.domain.render.RenderedChange
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.domain.render.blur
import moe.nikableh.censorka.domain.render.blurSource
import moe.nikableh.censorka.domain.render.pixelate
import moe.nikableh.censorka.domain.render.pixelateSource
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.ui.start.DraftPreview
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Decodes the draft's source and renders it for the editor preview and the restore card, decodes a waiting image for
 * the waiting image sheet, and opens encoded exports for Export's preview. The activity builds it once and hands it to the routes, so composables never reach into the
 * graph.
 */
class PreviewRendering(
    private val renderer: RedactionRenderer,
    private val samplers: SourceSamplers,
    private val texts: TextPainter,
    private val decoder: AndroidPhotoDecoder,
    private val compute: CoroutineDispatcher,
) {
    private var kept: KeptThumbnail? = null

    /** The last [thumbnail] drawn, when it is still what [preview] shows. */
    fun keptThumbnail(preview: DraftPreview): ImageBitmap? =
        kept?.takeIf { it.preview == preview && it.sourceWritten == File(preview.sourcePath).lastModified() }?.image

    /** Draws [preview] at [THUMBNAIL_SIDE] and keeps it. Null when the source does not decode. */
    suspend fun thumbnail(preview: DraftPreview): ImageBitmap? {
        // Read before the decode, so an image that replaces this one meanwhile never matches what is kept
        val sourceWritten = File(preview.sourcePath).lastModified()
        val document = preview.document
        val photo = decode(preview.sourcePath, THUMBNAIL_SIDE) ?: return null
        val page = page(preview.sourcePath, photo, document.photoSize, document.corners)
        val image = page.use { render(document, it) }?.redacted?.asImageBitmap() ?: return null
        kept = KeptThumbnail(preview, sourceWritten, image)
        return image
    }

    /** Null when the file does not decode. */
    suspend fun decode(
        path: String,
        maxSide: Int,
    ): Bitmap? = decoder.decode(path, maxSide)

    /** [text] upright with all it draws, at most [side] pixels long. */
    suspend fun thumbnail(
        text: LayerShape.Text,
        side: Int,
    ): ImageBitmap {
        val reach = text.reach
        val scale = side / max(reach.width, reach.height)
        val area = PixelRect(0, 0, ceil(reach.width * scale).toInt().coerceAtLeast(1), ceil(reach.height * scale).toInt().coerceAtLeast(1))
        val upright =
            text.copy(
                frame = text.frame.copy(center = Point(reach.width / 2, reach.height / 2), rotationDegrees = 0f),
                flipped = false,
            )
        val pixels = texts.draw(upright, area, 0f, 0f, scale)
        return Bitmap.createBitmap(pixels.argb, area.width, area.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** The image at the content [uri], for the start screen's waiting image sheet. Null when it does not decode. */
    suspend fun decodeWaiting(
        resolver: ContentResolver,
        uri: String,
        maxSide: Int,
    ): Bitmap? = decoder.decode(resolver, uri, maxSide)

    /** An encoded export for the full screen preview, sampled to [screen] with sharper parts on demand. */
    suspend fun openPicture(
        path: String,
        screen: IntSize,
    ): ViewerPicture? = openViewerPicture(path, screen, compute)

    /**
     * What documents with [corners] draw on, from [photo], the decoded source at [path] of [photoSize]. Its full resolution
     * reads, for smart fill and the eyedropper, open on first use, so a draft with no smart fill layer never decodes the
     * whole source.
     */
    suspend fun page(
        path: String,
        photo: Bitmap,
        photoSize: ImageSize,
        corners: PageCorners?,
    ): PreviewPage {
        val bitmap = if (corners == null) photo else withContext(compute) { photo.flattened(photoSize, corners) }
        return PreviewPage(corners, bitmap, samplers.openLazily(path, photoSize, corners))
    }

    /** [document] on [page], which holds it. Null when the source can no longer be read for smart fill. */
    suspend fun render(
        document: Document,
        page: PreviewPage,
    ): PreviewImages? =
        try {
            renderer.renderPreview(document, page.bitmap, page.sampler, compute)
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
     * Where a preview of [to] differs from the one of [from] inside [visible], a rectangle of source pixels. Null when it
     * does not, or when the source can no longer be read for smart fill.
     */
    suspend fun change(
        from: Document,
        to: Document,
        source: LiveSource,
        visible: PixelRect,
        sampler: LazySourceSampler,
    ): RenderedChange? =
        withContext(compute) {
            try {
                renderer.renderChange(from, to, source, visible.inPixelsOf(source, to), sampler)
            } catch (e: IOException) {
                null
            }
        }

    /**
     * The preview of [to] taken apart round its layer [held], over the preview of [from], see
     * [RedactionRenderer.renderHeld], as [use] makes it ready to draw. Null when the layer does not show or the source can
     * no longer be read for smart fill.
     */
    suspend fun <T> held(
        from: Document,
        to: Document,
        held: LayerId,
        source: LiveSource,
        visible: PixelRect,
        sampler: LazySourceSampler,
        kept: HeldRender?,
        use: (HeldRender) -> T,
    ): T? =
        withContext(compute) {
            try {
                renderer.renderHeld(from, to, held, source, visible.inPixelsOf(source, to), sampler, kept)?.let(use)
            } catch (e: IOException) {
                null
            }
        }

    /**
     * [area] of [redacted], in its pixels, blurred or pixelated as a stroke in [style] [reference] source pixels wide
     * would be, for the brush size preview. [previewScale] is preview pixels per source pixel. It reads only [area] and
     * what the effect reaches round it, so it takes milliseconds. It works at [screenStep] preview pixels to one pixel,
     * about what the screen shows, and a wide blur coarser still, as a blur of [BLUR_STEP_SIGMAS] pixels or more shows no
     * finer detail. The patch may reach past the preview's right and bottom edges by less than one of its pixels. The
     * pixelate grid starts at the preview's corner, which is the image's origin the renderer's grid starts at unless the
     * image is cropped, turned or flipped. Null for solid and smart fill, or an [area] off the preview.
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
            val shape = LayerShape.Stroke.single(listOf(Point(0f, 0f)), reference, EndCaps.Round)
            val (sigma, block) = EffectSize.of(shape, style, previewScale) ?: return@withContext null
            var step =
                if (sigma != null) {
                    powerOfTwoAtMost(max(screenStep, sigma / BLUR_STEP_SIGMAS))
                } else {
                    powerOfTwoAtMost(min(screenStep, block!! / 2))
                }
            // A mark wider than the screen, or a coarse effect round a fine grid, would read too much to land in time
            var cut = patchArea(redacted, area, step, sigma, block) ?: return@withContext null
            while (max(cut.read.width, cut.read.height) > MAX_PATCH_READ) {
                step *= 2
                cut = patchArea(redacted, area, step, sigma, block) ?: return@withContext null
            }
            val (wanted, read) = cut
            val pixels = sample(redacted, read, step)
            val all = Mask(0, 0, read.width, read.height, ByteArray(read.width * read.height) { FULL })
            if (sigma != null) {
                blur(pixels, Coverage(all, sigma / step))
            } else {
                pixelate(pixels, Coverage(all, block!! / step), -read.left.toFloat(), -read.top.toFloat())
            }
            val offset = (wanted.top - read.top) * read.width + wanted.left - read.left
            RenderedPatch(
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

/**
 * Every draft copies its source to the same path, and two unedited images of one size have equal documents, so
 * [sourceWritten], when that file was written, tells their thumbnails apart.
 */
private class KeptThumbnail(
    val preview: DraftPreview,
    val sourceWritten: Long,
    val image: ImageBitmap,
)

/** This rectangle of source pixels in those of [source], rounded outwards. */
private fun PixelRect.inPixelsOf(
    source: LiveSource,
    document: Document,
): PixelRect {
    val scale = source.size(0).width.toFloat() / document.imageSize.width
    val x = floor(left * scale).toInt()
    val y = floor(top * scale).toInt()
    return PixelRect(x, y, ceil(right * scale).toInt() - x, ceil(bottom * scale).toInt() - y)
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
