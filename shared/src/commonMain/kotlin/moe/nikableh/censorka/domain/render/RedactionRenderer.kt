package moe.nikableh.censorka.domain.render

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.platform.AppDispatchers

/** Pixels held by the platform, such as a bitmap, read and written as 0xAARRGGBB rows. */
interface PixelTarget {
    val width: Int
    val height: Int

    fun read(into: IntArray)

    fun write(from: IntArray)
}

enum class RenderMode {
    /** The editor. Layers draw at their preview opacity. */
    Preview,

    /** The exported file. Every layer draws fully opaque. */
    Export,
}

/**
 * Draws a document's redactions onto its source pixels. The editor preview and export both come through here, so a
 * layer that looks covered in the editor is covered in the file.
 *
 * The pixels are in the source frame, orientation applied, at any scale: a preview downsampled to a quarter passes a
 * buffer a quarter of [Document.imageSize]. Blur and pixelate strengths are worked out in image pixels and scaled
 * with it. Smart fill takes its colour from [SmartFillColours], which reads the source at full resolution, so it does
 * not depend on the scale. The image transform (crop, straighten, turns, flips) is applied afterwards by the caller.
 */
@Inject
class RedactionRenderer(
    private val rasterizer: MaskRasterizer,
    private val dispatchers: AppDispatchers,
) {
    /** Reads [target], draws every visible layer into it and writes it back, all on the compute dispatcher. */
    suspend fun render(
        document: Document,
        target: PixelTarget,
        mode: RenderMode,
        smartFill: SmartFillColours,
    ) = withContext(dispatchers.compute) {
        val pixels = Pixels(target.width, target.height)
        target.read(pixels.argb)
        render(document, pixels, mode, smartFill)
        target.write(pixels.argb)
    }

    /** Draws every visible layer, bottom first, into [pixels] in place. Throws [okio.IOException] when [smartFill] cannot read. */
    suspend fun render(
        document: Document,
        pixels: Pixels,
        mode: RenderMode,
        smartFill: SmartFillColours,
    ) {
        if (document.imageSize.width <= 0) return
        renderAt(document.layers.filterNot { it.hidden }, pixels, 0, 0, pixels.width.toFloat() / document.imageSize.width, mode, smartFill)
    }

    /**
     * What the user sees inside [rect], a rectangle of source pixels, at full resolution: the source with every
     * visible layer drawn at its preview opacity. The eyedropper samples this. Blur and pixelate depend on pixels
     * outside [rect], so the read grows to every blur or pixelate layer that reaches it, and to those under them. Solid
     * and smart fill are the same colour wherever they are cut. A read past [REGION_BUDGET] pixels is taken at a
     * coarser step and scaled back up, so a point over a large blur costs a render of that layer on every call. Null
     * when [rect] misses the image. Throws [okio.IOException] when the source cannot be read.
     */
    suspend fun renderRegion(
        document: Document,
        sampler: SourceSampler,
        rect: PixelRect,
    ): Pixels? =
        withContext(dispatchers.compute) {
            val image = PixelRect.of(sampler.imageSize)
            val wanted = rect.intersect(image)
            if (wanted.isEmpty || document.imageSize != sampler.imageSize) return@withContext null
            val layers = document.layers.filterNot { it.hidden }
            val read = readArea(layers, wanted, image)
            var step = 1
            while (read.area / (step.toLong() * step) > REGION_BUDGET) step *= 2
            val pixels = sampler.reader.read(read, step)
            val scale = pixels.width.toFloat() / read.width
            renderAt(layers, pixels, read.left, read.top, scale, RenderMode.Preview, sampler)
            Pixels(
                wanted.width,
                wanted.height,
                IntArray(wanted.width * wanted.height) { i ->
                    val x = ((wanted.left - read.left + i % wanted.width + 0.5f) * scale).toInt().coerceIn(0, pixels.width - 1)
                    val y = ((wanted.top - read.top + i / wanted.width + 0.5f) * scale).toInt().coerceIn(0, pixels.height - 1)
                    pixels[x, y]
                },
            )
        }

    /** [rect] plus the bounds of every blur or pixelate layer that reaches it, until nothing new reaches the area. */
    private fun readArea(
        layers: List<Layer>,
        rect: PixelRect,
        image: PixelRect,
    ): PixelRect {
        val areas =
            layers.filter { it.style is RedactionStyle.Blur || it.style is RedactionStyle.Pixelate }.map {
                it
                    .bounds()
                    ?.inflate(1f)
                    ?.covering()
                    ?.intersect(image)
            }
        var read = rect
        var grew = true
        while (grew) {
            grew = false
            for (area in areas) {
                if (area == null || area.isEmpty || area.intersect(read).isEmpty) continue
                val union = read.union(area)
                if (union != read) {
                    read = union
                    grew = true
                }
            }
        }
        return read
    }

    /** [pixels] cover the source from ([originX], [originY]) on, one image pixel spanning [scale] pixels. */
    private suspend fun renderAt(
        layers: List<Layer>,
        pixels: Pixels,
        originX: Int,
        originY: Int,
        scale: Float,
        mode: RenderMode,
        smartFill: SmartFillColours,
    ) = withContext(dispatchers.compute) {
        if (pixels.width == 0 || pixels.height == 0) return@withContext
        val offset = Point(-originX.toFloat(), -originY.toFloat())
        for (layer in layers) {
            ensureActive()
            val shape = if (originX == 0 && originY == 0) layer.shape else layer.shape.translated(offset)
            val mask = rasterizer.rasterize(shape, scale, pixels.width, pixels.height) ?: continue
            val opacity = if (mode == RenderMode.Preview) layer.previewOpacity.coerceIn(0f, 1f) else 1f
            when (val style = layer.style) {
                is RedactionStyle.Solid -> {
                    fillSolid(pixels, mask, style.rgb, opacity)
                }

                // The median comes from the source before any layer, at full resolution, so a smart fill over a solid
                // layer still matches what is around it
                is RedactionStyle.SmartFill -> {
                    smartFill.colourOf(layer.shape)?.let { fillSolid(pixels, mask, it, opacity) }
                }

                is RedactionStyle.Blur -> {
                    blur(pixels, mask, StrengthFloor.blurSigma(layer.shape, style.strength) * scale, opacity)
                }

                is RedactionStyle.Pixelate -> {
                    val corner = shape.bounds() ?: continue
                    val block = StrengthFloor.pixelateBlock(layer.shape, style.strength) * scale
                    pixelate(pixels, mask, block, corner.left * scale, corner.top * scale, opacity)
                }
            }
        }
    }

    companion object {
        /** 64 MB of ARGB. */
        const val REGION_BUDGET: Long = 16L * 1024 * 1024
    }
}
