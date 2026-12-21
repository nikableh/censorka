package moe.nikableh.censorka.domain.render

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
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

    // Apart from [drawSteps], so a change that renders while a preview does keeps its own grid masks
    private val changeSteps = DrawSteps(rasterizer)

    @Volatile private var shown: Pair<Document, List<List<Paint>>>? = null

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
        renderAt(steps, pixels, 0f, 0f, pixels.width.toFloat() / document.imageSize.width, mode, smartFill)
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
            renderAt(
                steps,
                pixels,
                read.left.toFloat(),
                read.top.toFloat(),
                pixels.width.toFloat() / read.width,
                RenderMode.Preview,
                sampler,
            )
            RenderedArea(document, sampler, image, read, step, grown, pixels)
        }

    /** [rect] plus the bounds of every blur or pixelate group that reaches it, until nothing new reaches the area. */
    private fun readArea(
        steps: List<List<Paint>>,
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
                        .mapNotNull { it.shape.bounds() }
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
        steps: List<List<Paint>>,
        pixels: Pixels,
        originX: Float,
        originY: Float,
        scale: Float,
        mode: RenderMode,
        smartFill: SmartFillColours,
        coarse: Boolean = false,
        maskOf: (LayerShape) -> Mask? = { mask(it, originX, originY, scale, pixels.width, pixels.height) },
    ) = withContext(dispatchers.compute) {
        if (pixels.width == 0 || pixels.height == 0) return@withContext
        for (step in steps) {
            ensureActive()
            val layer = step.first()
            when (val style = layer.style) {
                is RedactionStyle.Solid -> {
                    val mask = maskOf(layer.shape) ?: continue
                    fillSolid(pixels, mask, style.rgb, layer.opacityIn(mode))
                }

                // The median comes from the source before any layer, at full resolution, so a smart fill over a solid
                // layer still matches what is around it
                is RedactionStyle.SmartFill -> {
                    val mask = maskOf(layer.shape) ?: continue
                    smartFill.colourOf(layer.painted)?.let { fillSolid(pixels, mask, it, layer.opacityIn(mode)) }
                }

                is RedactionStyle.Blur -> {
                    val sigma = step.blurSigma() * scale
                    blur(pixels, coverage(step, maskOf, mode) ?: continue, sigma, if (coarse) blurCell(sigma) else 1)
                }

                is RedactionStyle.Pixelate -> {
                    val block = step.maxOf { RedactionStrength.pixelateBlock(it.shape, it.style.strengthOrZero()) } * scale
                    pixelate(pixels, coverage(step, maskOf, mode) ?: continue, block, -originX * scale, -originY * scale)
                }
            }
        }
    }

    /** The masks of [group]'s members, each over its own box, with their opacities in [mode]. */
    private fun coverage(
        group: List<Paint>,
        maskOf: (LayerShape) -> Mask?,
        mode: RenderMode,
    ): Coverage? {
        val members =
            group.mapNotNull { layer ->
                val painted = maskOf(layer.painted) ?: return@mapNotNull null
                val left = if (layer.painted === layer.shape) painted else maskOf(layer.shape) ?: return@mapNotNull null
                Coverage.Member(painted, left, layer.opacityIn(mode))
            }
        return if (members.isEmpty()) null else Coverage(members)
    }

    /** [shape]'s mask over [width] by [height] pixels that start at ([originX], [originY]) of the image. */
    private fun mask(
        shape: LayerShape,
        originX: Float,
        originY: Float,
        scale: Float,
        width: Int,
        height: Int,
    ): Mask? {
        val placed = if (originX == 0f && originY == 0f) shape else shape.translated(Point(-originX, -originY))
        return rasterizer.rasterize(placed, scale, width, height)
    }

    /**
     * Where a preview of [to] differs from one of [from], a document with other shapes added, changed or taken away:
     * the pixels [render] would give there, close enough to show while a finger moves. A blur of many pixels works on a
     * coarser grid, see [blurCell], and a change that reads over [CHANGE_BUDGET] pixels is made at half of [source]'s
     * size, or a quarter, so none takes much longer than another. Only what lies in [within], in [source]'s pixels, comes
     * back, and a pixel that cannot differ is transparent. [smartFill] gives the colours [from] already shows. A shape
     * that is new in [to] takes its median from [source] instead, so no frame waits for a full resolution read. Null when
     * nothing in [within] differs.
     */
    suspend fun renderChange(
        from: Document,
        to: Document,
        source: ScaledSource,
        within: PixelRect,
        smartFill: SmartFillColours,
    ): RenderedChange? =
        withContext(dispatchers.compute) {
            if (to.imageSize.width <= 0) return@withContext null
            val before =
                shown?.takeIf { it.first === from }?.second
                    ?: changeSteps.of(from.layers.filterNot { it.hidden }, from.imageSize).also { shown = from to it }
            val after = changeSteps.of(to.layers.filterNot { it.hidden }, to.imageSize)
            val changed = changedPaints(before, after)
            var halvings = 0
            var size = source.size(0)
            var cut = changeCut(changed, after, size, to.imageSize, within) ?: return@withContext null
            while (cut.read.area > CHANGE_BUDGET) {
                halvings++
                size = source.size(halvings)
                cut = changeCut(changed, after, size, to.imageSize, within.shrunk(1 shl halvings)) ?: return@withContext null
            }
            val (area, needed) = cut
            val scale = size.width.toFloat() / to.imageSize.width
            val pixels = source.read(needed, halvings)
            val masks = HashMap<LayerShape, Mask?>()
            val maskOf = { shape: LayerShape ->
                if (shape !in masks) {
                    masks[shape] = mask(shape, needed.left / scale, needed.top / scale, scale, needed.width, needed.height)
                }
                masks[shape]
            }
            val sampled = before.flatten().filter { it.style is RedactionStyle.SmartFill }.mapTo(HashSet()) { it.painted }
            val colours = SmartFillColours { if (it in sampled) smartFill.colourOf(it) else medianIn(source, it, to.imageSize) }
            renderAt(after, pixels, needed.left / scale, needed.top / scale, scale, RenderMode.Preview, colours, coarse = true, maskOf)
            val shown = Pixels(area.width, area.height)
            // The whole strokes, since the image shows again where an erase took part of one
            for (paint in changed) {
                maskOf(
                    paint.painted,
                )?.let { pixels.copyUnder(it, shown, area.left - needed.left, area.top - needed.top) }
            }
            RenderedChange(area, size, shown)
        }

    /** Near the median [SourceSampler] reads for [shape], from as few pixels as still show it. */
    private fun medianIn(
        source: ScaledSource,
        shape: LayerShape,
        imageSize: ImageSize,
    ): Int? {
        val bounds = shape.bounds() ?: return null
        var halvings = 0
        while (true) {
            val size = source.size(halvings)
            val scale = size.width.toFloat() / imageSize.width
            val box =
                Rect(bounds.left * scale, bounds.top * scale, bounds.right * scale, bounds.bottom * scale)
                    .inflate(1f)
                    .covering()
                    .intersect(PixelRect.of(size))
            if (box.isEmpty) return null
            if (box.area <= MEDIAN_BUDGET) {
                val mask =
                    rasterizer.rasterize(shape.translated(Point(-box.left / scale, -box.top / scale)), scale, box.width, box.height)
                        ?: return null
                return MedianAccumulator().apply { add(source.read(box, halvings), mask) }.median()
            }
            halvings++
        }
    }

    companion object {
        private const val MEDIAN_BUDGET = 100_000L

        /** About a phone screen's width by 370 pixels. A read half that takes half the time. */
        internal const val CHANGE_BUDGET: Long = 400_000

        /**
         * 16 MB of ARGB. A read holds the decoded bitmap, its pixels, the turned copy and the blur buffers at once, so
         * four or five times this.
         */
        const val REGION_BUDGET: Long = 4L * 1024 * 1024

        /** Wider than the eyedropper's 24 pixel patch. */
        private const val MARGIN = 32
    }
}

private fun Paint.opacityIn(mode: RenderMode): Float = if (mode == RenderMode.Preview) previewOpacity.coerceIn(0f, 1f) else 1f

/**
 * Copies the pixels [mask] covers, and those next to them, into [target], whose corner is at ([left], [top]) here. The
 * extra pixel keeps the shown preview from showing through where a stretched [target] fades into its transparent part.
 */
private fun Pixels.copyUnder(
    mask: Mask,
    target: Pixels,
    left: Int,
    top: Int,
) {
    fun covers(
        x: Int,
        y: Int,
    ) = x in mask.left until mask.left + mask.width && y in mask.top until mask.top + mask.height && mask.at(x, y) > 0

    fun copy(
        x: Int,
        y: Int,
    ) {
        if (x - left in 0 until target.width && y - top in 0 until target.height) {
            target.argb[(y - top) * target.width + x - left] = this[x, y]
        }
    }
    for (y in mask.top until mask.top + mask.height) {
        for (x in mask.left until mask.left + mask.width) {
            if (mask.at(x, y) == 0) continue
            if (covers(x - 1, y) && covers(x + 1, y) && covers(x, y - 1) && covers(x, y + 1)) {
                copy(x, y)
            } else {
                for (dy in -1..1) for (dx in -1..1) copy(x + dx, y + dy)
            }
        }
    }
}

/** The sigma a blur step takes, in image pixels: its strongest member's. */
internal fun List<Paint>.blurSigma(): Float = maxOf { RedactionStrength.blurSigma(it.shape, it.style.strengthOrZero()) }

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
