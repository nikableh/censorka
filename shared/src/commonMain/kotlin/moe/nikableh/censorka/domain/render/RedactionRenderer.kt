package moe.nikableh.censorka.domain.render

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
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
    private val drawSteps = DrawSteps(rasterizer)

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
    ) = withContext(dispatchers.compute) {
        if (document.imageSize.width <= 0) return@withContext
        val steps = drawSteps.of(document.layers.filterNot { it.hidden }, document.imageSize)
        renderAt(steps, pixels, 0, 0, pixels.width.toFloat() / document.imageSize.width, mode, smartFill)
    }

    /**
     * What the user sees inside [rect], a rectangle of source pixels, at full resolution: the source with every
     * visible layer drawn at its preview opacity. The eyedropper samples this. Null when [rect] misses the image.
     * Throws [okio.IOException] when the source cannot be read.
     */
    suspend fun renderRegion(
        document: Document,
        sampler: SourceSampler,
        rect: PixelRect,
    ): Pixels? = renderArea(document, sampler, rect)?.cut(rect)

    /**
     * Renders the area [renderRegion] reads for [rect]. Blur and pixelate depend on pixels outside [rect], so the read
     * grows to every blur or pixelate group that reaches it, and to those under them. Solid and smart fill are the same
     * colour wherever they are cut. A read past [REGION_BUDGET] pixels is taken at a coarser step and scaled back up.
     * When [kept] was rendered for the same document instance and sampler and already covers the read at a step as
     * fine, it comes back as it is, so an eyedropper moving over a large blur renders it once. Null when [rect] misses
     * the image. Throws [okio.IOException] when the source cannot be read.
     */
    suspend fun renderArea(
        document: Document,
        sampler: SourceSampler,
        rect: PixelRect,
        kept: RenderedArea? = null,
    ): RenderedArea? =
        withContext(dispatchers.compute) {
            val image = PixelRect.of(sampler.imageSize)
            val wanted = rect.intersect(image)
            if (wanted.isEmpty || document.imageSize != sampler.imageSize) return@withContext null
            val steps = drawSteps.of(document.layers.filterNot { it.hidden }, document.imageSize)
            val needed = readArea(steps, wanted, image)
            val grown = needed != wanted
            // A grown read takes a margin, so a patch that pokes past the blur's edge still cuts from the kept area
            val read =
                if (grown) {
                    readArea(
                        steps,
                        PixelRect(
                            needed.left - MARGIN,
                            needed.top - MARGIN,
                            needed.width + 2 * MARGIN,
                            needed.height + 2 * MARGIN,
                        ).intersect(image),
                        image,
                    )
                } else {
                    needed
                }
            var step = 1
            while (read.area / (step.toLong() * step) > REGION_BUDGET) step *= 2
            // Every blur that reaches a kept area lies inside it, so any read inside that area renders the same there
            if (kept != null && kept.document === document && kept.sampler === sampler && kept.read.contains(needed) && kept.step <= step) {
                return@withContext kept
            }
            val pixels = sampler.reader.read(read, step)
            renderAt(steps, pixels, read.left, read.top, pixels.width.toFloat() / read.width, RenderMode.Preview, sampler)
            RenderedArea(document, sampler, image, read, step, grown, pixels)
        }

    /** [rect] plus the bounds of every blur or pixelate group that reaches it, until nothing new reaches the area. */
    private fun readArea(
        steps: List<List<Layer>>,
        rect: PixelRect,
        image: PixelRect,
    ): PixelRect {
        val areas =
            steps
                .filter {
                    it.first().style.let { style ->
                        style is RedactionStyle.Blur || style is RedactionStyle.Pixelate
                    }
                }.map { group ->
                    group
                        .mapNotNull { it.bounds() }
                        .reduceOrNull(Rect::union)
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
        steps: List<List<Layer>>,
        pixels: Pixels,
        originX: Int,
        originY: Int,
        scale: Float,
        mode: RenderMode,
        smartFill: SmartFillColours,
    ) = withContext(dispatchers.compute) {
        if (pixels.width == 0 || pixels.height == 0) return@withContext
        val offset = Point(-originX.toFloat(), -originY.toFloat())
        val shapeOf = { layer: Layer -> if (originX == 0 && originY == 0) layer.shape else layer.shape.translated(offset) }
        for (step in steps) {
            ensureActive()
            val layer = step.first()
            when (val style = layer.style) {
                is RedactionStyle.Solid -> {
                    val mask = rasterizer.rasterize(shapeOf(layer), scale, pixels.width, pixels.height) ?: continue
                    fillSolid(pixels, mask, style.rgb, layer.opacityIn(mode))
                }

                // The median comes from the source before any layer, at full resolution, so a smart fill over a solid
                // layer still matches what is around it
                is RedactionStyle.SmartFill -> {
                    val mask = rasterizer.rasterize(shapeOf(layer), scale, pixels.width, pixels.height) ?: continue
                    smartFill.colourOf(layer.shape)?.let { fillSolid(pixels, mask, it, layer.opacityIn(mode)) }
                }

                is RedactionStyle.Blur -> {
                    val sigma = step.maxOf { RedactionStrength.blurSigma(it.shape, it.style.strengthOrZero()) } * scale
                    blur(pixels, coverage(step, shapeOf, scale, pixels, mode) ?: continue, sigma)
                }

                is RedactionStyle.Pixelate -> {
                    val block = step.maxOf { RedactionStrength.pixelateBlock(it.shape, it.style.strengthOrZero()) } * scale
                    pixelate(pixels, coverage(step, shapeOf, scale, pixels, mode) ?: continue, block, -originX * scale, -originY * scale)
                }
            }
        }
    }

    /** The masks of [group]'s members, each over its own box, with their opacities in [mode]. */
    private fun coverage(
        group: List<Layer>,
        shapeOf: (Layer) -> LayerShape,
        scale: Float,
        pixels: Pixels,
        mode: RenderMode,
    ): Coverage? {
        val members =
            group.mapNotNull { layer ->
                rasterizer.rasterize(shapeOf(layer), scale, pixels.width, pixels.height)?.let {
                    it to
                        layer.opacityIn(mode)
                }
            }
        return if (members.isEmpty()) null else Coverage(members.map { it.first }, members.map { it.second })
    }

    companion object {
        /**
         * 16 MB of ARGB. A read holds the decoded bitmap, its pixels, the turned copy and the blur buffers at once, so
         * four or five times this.
         */
        const val REGION_BUDGET: Long = 4L * 1024 * 1024

        /** Wider than the eyedropper's 24 pixel patch. */
        private const val MARGIN = 32
    }
}

private fun Layer.opacityIn(mode: RenderMode): Float = if (mode == RenderMode.Preview) previewOpacity.coerceIn(0f, 1f) else 1f

private fun RedactionStyle.strengthOrZero(): Float =
    when (this) {
        is RedactionStyle.Blur -> strength
        is RedactionStyle.Pixelate -> strength
        else -> 0f
    }

/**
 * A rendered read area from [RedactionRenderer.renderArea]. [grown] says the read reached past the rectangle asked
 * for, so it holds a blur or pixelate layer worth keeping for the next read.
 */
class RenderedArea internal constructor(
    internal val document: Document,
    internal val sampler: SourceSampler,
    private val image: PixelRect,
    val read: PixelRect,
    internal val step: Int,
    val grown: Boolean,
    private val pixels: Pixels,
) {
    /** The pixels of [rect] inside the image, which must lie inside [read]. */
    fun cut(rect: PixelRect): Pixels {
        val wanted = rect.intersect(image)
        require(read.contains(wanted)) { "$wanted is outside $read" }
        val scale = pixels.width.toFloat() / read.width
        return Pixels(
            wanted.width,
            wanted.height,
            IntArray(wanted.width * wanted.height) { i ->
                val x = ((wanted.left - read.left + i % wanted.width + 0.5f) * scale).toInt().coerceIn(0, pixels.width - 1)
                val y = ((wanted.top - read.top + i / wanted.width + 0.5f) * scale).toInt().coerceIn(0, pixels.height - 1)
                pixels[x, y]
            },
        )
    }
}
