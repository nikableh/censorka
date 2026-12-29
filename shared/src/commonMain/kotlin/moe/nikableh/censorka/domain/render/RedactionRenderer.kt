package moe.nikableh.censorka.domain.render

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.platform.AppDispatchers
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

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
 * with it. Smart fill takes its colour from [LayerSources], which reads the source at full resolution, so it does
 * not depend on the scale, and added images take their pixels from there. The image transform (crop, straighten, turns, flips) is applied afterwards by the caller.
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

    /**
     * Draws every visible layer, bottom first, into [pixels] in place. Throws [okio.IOException] when [sources] cannot
     * read. A render that throws or is cancelled leaves [pixels] with some layers undrawn, so the caller drops them. With
     * [blurMemory] in bytes, a blur that would hold more is averaged, see [blur].
     */
    suspend fun render(
        document: Document,
        pixels: PixelTarget,
        mode: RenderMode,
        sources: LayerSources,
        blurMemory: Long = Long.MAX_VALUE,
    ) = withContext(dispatchers.compute) {
        if (document.imageSize.width <= 0) return@withContext
        val steps = drawSteps.of(document.layers.filterNot { it.hidden }, document.imageSize)
        renderAt(steps, pixels, 0f, 0f, document.imageSize.scaleTo(pixels.width, pixels.height), mode, sources, blurMemory = blurMemory)
    }

    /** The cells of a gain map of [columns] by [rows] that must not keep what they hold in an export, see [gainMapCells]. */
    suspend fun gainMapCells(
        document: Document,
        columns: Int,
        rows: Int,
        sources: LayerSources,
    ): BooleanArray = withContext(dispatchers.compute) { rasterizer.gainMapCells(document, columns, rows, sources.pictures) }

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
                read.size.scaleTo(pixels.width, pixels.height),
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
                .filter { it.isEffect }
                .map { group ->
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
        pixels: PixelTarget,
        originX: Float,
        originY: Float,
        scale: Float,
        mode: RenderMode,
        sources: LayerSources,
        coarse: Boolean = false,
        blurMemory: Long = Long.MAX_VALUE,
        maskOf: (LayerShape) -> Mask? = { rasterizer.maskAt(it, originX, originY, scale, pixels.width, pixels.height) },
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

                // The median comes from the source and the images added to it, before any redaction, at full resolution, so
                // a smart fill over a solid layer still matches what is around it
                is RedactionStyle.SmartFill -> {
                    val mask = maskOf(layer.shape) ?: continue
                    sources.colourOf(layer.sample)?.let { fillSolid(pixels, mask, it, layer.opacityIn(mode)) }
                }

                is RedactionStyle.Blur -> {
                    blur(pixels, coverage(step, maskOf, mode, scale) ?: continue, coarse, blurMemory)
                }

                null -> {
                    val mask = maskOf(layer.shape) ?: continue
                    val picture = layer.shape as LayerShape.Framed
                    pixels.drawPicture(sources.pictures, picture, mask, originX, originY, scale, layer.opacityIn(mode), live = coarse)
                }

                is RedactionStyle.Pixelate -> {
                    pixelate(pixels, coverage(step, maskOf, mode, scale) ?: continue, -originX * scale, -originY * scale)
                }
            }
        }
    }

    /** The masks of [group]'s members, each over its own box, with their effects at [scale] and their opacities in [mode]. */
    private fun coverage(
        group: List<Paint>,
        maskOf: (LayerShape) -> Mask?,
        mode: RenderMode,
        scale: Float,
    ): Coverage? {
        val members =
            group.mapNotNull { layer ->
                val painted = maskOf(layer.painted) ?: return@mapNotNull null
                val left = if (layer.painted === layer.shape) painted else maskOf(layer.shape) ?: return@mapNotNull null
                Coverage.Member(painted, layer.effect * scale, left, layer.opacityIn(mode))
            }
        return if (members.isEmpty()) null else Coverage(members)
    }

    /**
     * Where a preview of [to] differs from one of [from], a document with other shapes added, changed or taken away:
     * the pixels [render] would give there, close enough to show while a finger moves. A blur of many pixels works on a
     * coarser grid, see [blurCell], and a change that reads over [CHANGE_BUDGET] pixels is made at half of [source]'s
     * size, or a quarter, so none takes much longer than another. Only what lies in [within], in [source]'s pixels, comes
     * back, and a pixel that cannot differ is transparent. [sources] gives the colours [from] already shows. A shape
     * that is new in [to] takes its median from [source] instead, so no frame waits for a full resolution read. Null when
     * nothing in [within] differs.
     */
    suspend fun renderChange(
        from: Document,
        to: Document,
        source: ScaledSource,
        within: PixelRect,
        sources: LayerSources,
    ): RenderedChange? =
        withContext(dispatchers.compute) {
            if (to.imageSize.width <= 0) return@withContext null
            val before =
                shown?.takeIf { it.first === from }?.second
                    ?: changeSteps.of(from.layers.filterNot { it.hidden }, from.imageSize).also { shown = from to it }
            val after = changeSteps.of(to.layers.filterNot { it.hidden }, to.imageSize)
            change(before, after, source, to.imageSize, within, coloursFor(before, source, to.imageSize, sources), CHANGE_BUDGET)
        }

    /**
     * Where a preview of the steps [after] differs from one of [before], from a read of at most [budget] pixels. The lower
     * members of [split] show as they do in their whole groups.
     */
    private suspend fun change(
        before: List<List<Paint>>,
        after: List<List<Paint>>,
        source: ScaledSource,
        imageSize: ImageSize,
        within: PixelRect,
        colours: LayerSources,
        budget: Long,
        split: SplitGroups? = null,
    ): RenderedChange? {
        var halvings = 0
        var size = source.size(0)
        var change = changedArea(before, after, size, imageSize, within, split) ?: return null
        while (change.cut.read.area > budget) {
            halvings++
            size = source.size(halvings)
            change = changedArea(before, after, size, imageSize, within.shrunk(1 shl halvings), split) ?: return null
        }
        val (area, needed) = change.cut
        val window = Window(needed, imageSize.scaleTo(size.width, size.height))
        val pixels = source.read(needed, halvings)
        window.render(after, pixels, colours)
        if (split != null) window.joinLower(split, pixels, source.read(needed, halvings), colours)
        val shown = Pixels(area.width, area.height)
        // The whole strokes, since the image shows again where an erase took part of one
        for (paint in change.paints) {
            window.mask(paint.painted)?.let { pixels.copyUnder(it, shown, area.left - needed.left, area.top - needed.top) }
        }
        return RenderedChange(area, size, shown)
    }

    /** The colours [before] already shows from [sources], and any other shape's median from [source]. */
    private fun coloursFor(
        before: List<List<Paint>>,
        source: ScaledSource,
        imageSize: ImageSize,
        sources: LayerSources,
    ): LayerSources {
        val sampled = before.flatten().filter { it.style is RedactionStyle.SmartFill }.mapTo(HashSet()) { it.sample }
        return object : LayerSources {
            override val pictures = sources.pictures

            override suspend fun colourOf(sample: FillSample): Int? =
                if (sample in sampled) sources.colourOf(sample) else medianIn(source, sample, imageSize, pictures)
        }
    }

    /** Live renders of one [read] of a preview at [scale], which share their masks. */
    private inner class Window(
        val read: PixelRect,
        val scale: Float,
    ) {
        private val masks = HashMap<LayerShape, Mask?>()
        private val originX = read.left / scale
        private val originY = read.top / scale

        fun mask(shape: LayerShape): Mask? {
            if (shape !in masks) masks[shape] = rasterizer.maskAt(shape, originX, originY, scale, read.width, read.height)
            return masks[shape]
        }

        /** The colours of [picture] over [area] of the read, past its edge too. */
        suspend fun coloursOf(
            picture: LayerShape.Framed,
            area: PixelRect,
            pictures: LayerPictures,
        ): Pixels {
            val within = PixelRect(area.left - read.left, area.top - read.top, area.width, area.height)
            return pictures.sampled(picture, within, originX, originY, scale, live = true)
        }

        /** What [steps] let through of the pixels under them. A layer with its own pixels lets it through where it is clear. */
        suspend fun shownThrough(
            steps: List<List<Paint>>,
            pictures: LayerPictures,
        ): FloatArray =
            shownThrough(steps, read.width, read.height) { paint ->
                val mask = mask(paint.shape)
                val picture = paint.shape as? LayerShape.Framed
                if (mask == null || picture == null) return@shownThrough mask
                val colours = coloursOf(picture, PixelRect(read.left + mask.left, read.top + mask.top, mask.width, mask.height), pictures)
                val cover =
                    ByteArray(mask.coverage.size) { ((mask.coverage[it].toInt() and 0xFF) * (colours.argb[it] ushr 24) / 255).toByte() }
                Mask(mask.left, mask.top, mask.width, mask.height, cover)
            }

        suspend fun render(
            steps: List<List<Paint>>,
            pixels: Pixels,
            colours: LayerSources,
        ) = renderAt(steps, pixels, originX, originY, scale, RenderMode.Preview, colours, coarse = true, maskOf = ::mask)

        /**
         * Gives the lower members of [split] in [pixels] the colours they have in their whole groups, but not under the
         * upper ones, which are drawn over them. [source] are the pixels of [read] before any layer, and change.
         */
        suspend fun joinLower(
            split: SplitGroups,
            pixels: Pixels,
            source: Pixels,
            colours: LayerSources,
        ) {
            render(split.steps, source, colours)
            val hidden = BooleanArray(read.width * read.height)
            for (paint in split.upper) mask(paint.shape)?.forEach(read.width, read.height) { index, _ -> hidden[index] = true }
            for (paint in split.lower) {
                mask(paint.shape)?.forEach(read.width, read.height) { index, _ ->
                    if (!hidden[index]) pixels.argb[index] = source.argb[index]
                }
            }
        }
    }

    /**
     * The preview of [to] taken apart round its layer [held], for a canvas that shows [from] and draws that layer itself
     * while a finger moves it, see [HeldRender]. [source], [within] and [sources] are as for [renderChange]. What [kept]
     * has of the other layers is used again while it still fits. Null when [held] is hidden or missing.
     */
    suspend fun renderHeld(
        from: Document,
        to: Document,
        held: LayerId,
        source: ScaledSource,
        within: PixelRect,
        sources: LayerSources,
        kept: HeldRender? = null,
    ): HeldRender? =
        withContext(dispatchers.compute) {
            val visible = to.layers.filterNot { it.hidden }
            val layer = visible.find { it.id == held }
            if (layer == null || to.imageSize.width <= 0) return@withContext null
            val paints = visible.paints()
            val order = heldOrder(paints, held)
            // The smart fills over what has its own pixels change as it moves, so what stays shows them as they are without it
            val still =
                if (layer.shape is LayerShape.Framed) {
                    val others = (visible - layer).paints()
                    HeldOrder(others.take(order.below.size), others.drop(order.below.size))
                } else {
                    order
                }
            val before = changeSteps.of(from.layers.filterNot { it.hidden }, from.imageSize)
            val colours = coloursFor(before, source, to.imageSize, sources)
            val below = changeSteps.ofPaints(order.below, to.imageSize)
            val above = changeSteps.ofPaints(order.above, to.imageSize)
            val others = changeSteps.ofPaints((visible - layer).paints(), to.imageSize)
            val split = still.splitGroups(others)
            val rest =
                kept?.rest?.takeIf { it.from === from && it.frame == source.size(0) && it.within == within && it.order == still }
                    ?: HeldRest(
                        from,
                        source.size(0),
                        within,
                        still,
                        change(before, below, source, to.imageSize, within, colours, REST_BUDGET, split),
                        restOver(
                            below,
                            changeSteps.ofPaints(still.above, to.imageSize),
                            others.takeIf { split != null },
                            source,
                            to.imageSize,
                            within,
                            colours,
                        ),
                    )
            val steps = changeSteps.ofPaints(paints, to.imageSize)
            // Fully opaque, which leaves the layer's own colours where it covers
            val own = paints.filter { it.layer == held }.map { it.copy(previewOpacity = 1f) }
            heldParts(rest, layer, own, below, above, steps, order.splitGroups(steps), source, to.imageSize, within, colours)
        }

    /** What [above] draws over [below]. [joined] are the steps of both together when a group has layers in both. */
    private suspend fun restOver(
        below: List<List<Paint>>,
        above: List<List<Paint>>,
        joined: List<List<Paint>>?,
        source: ScaledSource,
        imageSize: ImageSize,
        within: PixelRect,
        colours: LayerSources,
    ): RenderedChange? {
        var halvings = 0
        while (true) {
            val size = source.size(halvings)
            val scale = imageSize.scaleTo(size.width, size.height)
            val image = PixelRect.of(size)
            val area = above.flatten().boxAt(scale, image).intersect(within.shrunk(1 shl halvings))
            if (area.isEmpty) return null
            val read = changeSource(below + above, area, scale, image).union(changeSource(joined.orEmpty(), area, scale, image))
            if (read.area > REST_BUDGET) {
                halvings++
                continue
            }
            val window = Window(read, scale)
            val under = source.read(read, halvings)
            window.render(below, under, colours)
            val all = if (joined == null) under.copy() else source.read(read, halvings)
            window.render(joined ?: above, all, colours)
            val over = all.drawnOver(under, window.shownThrough(above, colours.pictures))
            return RenderedChange(area, size, over.cut(area, read.left, read.top))
        }
    }

    /**
     * The parts of a [HeldRender] that follow [layer], which draws as [paints]. [steps] draw the whole document, and
     * [split] are their groups with layers in both [below] and [above].
     */
    private suspend fun heldParts(
        rest: HeldRest,
        layer: Layer,
        paints: List<Paint>,
        below: List<List<Paint>>,
        above: List<List<Paint>>,
        steps: List<List<Paint>>,
        split: SplitGroups?,
        source: ScaledSource,
        imageSize: ImageSize,
        within: PixelRect,
        colours: LayerSources,
    ): HeldRender {
        val picture = layer.shape as? LayerShape.Framed
        val block = paints.blockSize()
        val joined = steps.indexOfLast { step -> step.any { it.layer == layer.id } && step.any { it.layer != layer.id } }
        val mates = steps.getOrNull(joined)?.filter { it.layer != layer.id }.orEmpty()
        val (lower, upper) = mates.partition { mate -> below.any { mate in it } }
        // A stronger blur shows past its edge too, so what the layer uncovers as it moves looks like the group beside it.
        // Blocks end at the edge, and there each layer has its own
        val fades = mates.isNotEmpty() && mates.all { it.style is RedactionStyle.Blur }
        val through =
            above
                .filter { step ->
                    step.any(upper::contains) || step.any { picture in it.pictures } ||
                        (step.isEffect && step.any { over -> paints.any(over::meets) })
                }.flatten()
        var halvings = 0
        while (true) {
            val size = source.size(halvings)
            val scale = imageSize.scaleTo(size.width, size.height)
            val frame = PixelRect.of(size)
            val shown = within.shrunk(1 shl halvings)
            // What has its own pixels has them past the photo's edge too, which a drag can bring in
            val reach = if (picture == null) frame else frame.grown(max(shown.width, shown.height) / 2)
            val box = paints.boxAt(scale, reach)
            val margin = if (block == null) 1 else ceil(block * scale).toInt() * 2 + BLOCK_MARGIN
            // Half a screen past each edge, so a layer dragged in from there brings its colours along
            val fillArea =
                if (box.isEmpty) box else box.grown(margin).intersect(shown.grown(max(shown.width, shown.height) / 2)).intersect(reach)
            val nearArea = lower.boxAt(scale, frame).intersect(shown)
            val overArea = through.boxAt(scale, frame).intersect(shown)
            val area = fillArea.intersect(frame).union(nearArea).union(overArea)
            if (area.isEmpty && (picture == null || fillArea.isEmpty)) return HeldRender(rest, layer.shape, null, block != null, null, null)
            val read =
                changeSource(below + listOf(paints) + above, area, scale, frame).union(changeSource(steps, area, scale, frame))
            if (max(read.area, fillArea.area) > CHANGE_BUDGET) {
                halvings++
                continue
            }
            val window = Window(read, scale)
            if (picture != null && area.isEmpty) {
                // Wholly past the photo's edge, and a drag may bring it in
                val fill = RenderedChange(fillArea, size, window.coloursOf(picture, fillArea, colours.pictures))
                return HeldRender(rest, layer.shape, fill, fillStays = false, near = null, over = null)
            }
            val under = source.read(read, halvings)
            window.render(below, under, colours)
            val group =
                if (joined < 0) null else source.read(read, halvings).also { window.render(steps.take(joined + 1), it, colours) }
            // A layer that shows in a group of blurs takes all its colours from the group
            val own =
                group?.takeIf { fades && layer.previewOpacity > 0f }
                    ?: under.copy().also { window.render(changeSteps.ofPaints(paints, imageSize), it, colours) }
            val mask = window.mask(layer.shape)
            val fill =
                if (mask == null || fillArea.isEmpty) {
                    null
                } else if (picture != null) {
                    window.coloursOf(picture, fillArea, colours.pictures)
                } else {
                    val hidden = FloatArray(read.width * read.height)
                    for (mate in upper) {
                        window.mask(mate.shape)?.forEach(read.width, read.height) { index, _ ->
                            hidden[index] = if (fades) max(hidden[index], mate.previewOpacity.coerceIn(0f, 1f)) else HIDDEN
                        }
                    }
                    val colour = own.coloursUnder(mask, group, under, layer.previewOpacity, hidden).cut(fillArea, read.left, read.top)
                    if (block != null) {
                        val all = Mask(0, 0, read.width, read.height, ByteArray(read.width * read.height) { -1 })
                        val blocks = under.copy()
                        val originX = -read.left.toFloat()
                        val originY = -read.top.toFloat()
                        pixelate(blocks, Coverage(all, block * scale), originX, originY)
                        colour.fillBlocks(
                            blocks.cut(fillArea, read.left, read.top),
                            max(block * scale, 1f),
                            originX + read.left - fillArea.left,
                            originY + read.top - fillArea.top,
                        )
                    }
                    colour.takeIf { it.fillHoles() }
                }
            val near =
                if (group == null || nearArea.isEmpty) {
                    null
                } else {
                    val beside = Pixels(read.width, read.height)
                    for (mate in lower) {
                        window.mask(mate.shape)?.forEach(read.width, read.height) { index, _ -> beside.argb[index] = group.argb[index] }
                    }
                    if (!fades) mask?.forEach(read.width, read.height) { index, _ -> beside.argb[index] = 0 }
                    RenderedChange(nearArea, size, beside.cut(nearArea, read.left, read.top))
                }
            val over =
                if (overArea.isEmpty) {
                    null
                } else {
                    val opacity = layer.previewOpacity.coerceIn(0f, 1f)
                    if (fill != null && mask != null) {
                        under.drawFill(fill, fillArea.left - read.left, fillArea.top - read.top, mask, opacity)
                    }
                    val whole = group == null && split != null && through.any(split.upper::contains)
                    val all = group ?: if (whole) source.read(read, halvings) else under.copy()
                    window.render(if (group == null && !whole) above else steps.drop(joined + 1), all, colours)
                    val shows = window.shownThrough(above, colours.pictures)
                    // Where two of a group overlap, both show at the higher opacity of the two
                    val fainter = upper.filter { it.previewOpacity < opacity }.mapNotNull { window.mask(it.shape) }
                    if (mask != null && fainter.isNotEmpty()) {
                        val covered = BooleanArray(shows.size)
                        mask.forEach(read.width, read.height) { index, _ -> covered[index] = true }
                        for (other in fainter) {
                            other.forEach(read.width, read.height) { index, _ -> if (covered[index]) shows[index] = 0f }
                        }
                    }
                    RenderedChange(overArea, size, all.drawnOver(under, shows).cut(overArea, read.left, read.top))
                }
            return HeldRender(rest, layer.shape, fill?.let { RenderedChange(fillArea, size, it) }, block != null, near, over)
        }
    }

    /** Near the median [SourceSampler] reads for [sample], from as few pixels as still show it. */
    private suspend fun medianIn(
        source: ScaledSource,
        sample: FillSample,
        imageSize: ImageSize,
        pictures: LayerPictures,
    ): Int? {
        val bounds = sample.shape.bounds() ?: return null
        var halvings = 0
        while (true) {
            val size = source.size(halvings)
            val scale = imageSize.scaleTo(size.width, size.height)
            val box =
                Rect(bounds.left * scale, bounds.top * scale, bounds.right * scale, bounds.bottom * scale)
                    .inflate(1f)
                    .covering()
                    .intersect(PixelRect.of(size))
            if (box.isEmpty) return null
            if (box.area <= MEDIAN_BUDGET) {
                val originX = box.left / scale
                val originY = box.top / scale
                val mask = rasterizer.maskAt(sample.shape, originX, originY, scale, box.width, box.height) ?: return null
                val pixels = source.read(box, halvings)
                for (picture in sample.pictures) {
                    val covered = rasterizer.maskAt(picture, originX, originY, scale, box.width, box.height) ?: continue
                    pixels.drawPicture(pictures, picture, covered, originX, originY, scale, opacity = 1f, live = true)
                }
                return MedianAccumulator().apply { add(pixels, mask) }.median()
            }
            halvings++
        }
    }

    companion object {
        private const val MEDIAN_BUDGET = 100_000L

        /** About a phone screen's width by 370 pixels. A read half that takes half the time. */
        internal const val CHANGE_BUDGET: Long = 400_000

        /** A large phone screen at full detail, as this is rendered once before the finger moves. */
        private const val REST_BUDGET = 4_000_000L

        /** Pixels past a pixelated layer's edge that hold blocks ready, besides two blocks. */
        private const val BLOCK_MARGIN = 32

        /**
         * 16 MB of ARGB. A read holds the decoded bitmap, its pixels, the turned copy and the blur buffers at once, so
         * four or five times this.
         */
        const val REGION_BUDGET: Long = 4L * 1024 * 1024

        /** Wider than the eyedropper's 30 pixel patch. */
        private const val MARGIN = 32
    }
}

/** Marks a pixel where a layer shows its own colours although a stronger one lies over it. */
private const val HIDDEN = -1f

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

private fun List<Paint>.boxAt(
    scale: Float,
    image: PixelRect,
): PixelRect = fold(PixelRect(0, 0, 0, 0)) { box, paint -> box.union(paint.boxAt(scale, image)) }

private fun PixelRect.grown(by: Int): PixelRect = PixelRect(left - by, top - by, width + by * 2, height + by * 2)

/**
 * The pixels [mask] covers best, and the others transparent. Where the layer drew in a [group], what the group shows
 * there with [under] at the layer's [opacity] taken out, or at the opacity in [hidden] of a stronger member over it when
 * that is higher. Where [hidden] is [HIDDEN], these pixels.
 */
private fun Pixels.coloursUnder(
    mask: Mask,
    group: Pixels?,
    under: Pixels,
    opacity: Float,
    hidden: FloatArray,
): Pixels {
    val colours = Pixels(width, height)
    var best = 0
    mask.forEach(width, height) { _, coverage -> best = max(best, coverage) }
    mask.forEach(width, height) { index, coverage ->
        if (coverage < best) return@forEach
        val shown = max(opacity, hidden[index])
        colours.argb[index] =
            if (group == null || hidden[index] == HIDDEN ||
                shown <= 0f
            ) {
                argb[index]
            } else {
                group.argb[index].without(under.argb[index], shown)
            }
    }
    return colours
}

/** The colour that drawn at [opacity] over [under] gave this one. */
private fun Int.without(
    under: Int,
    opacity: Float,
): Int {
    if (opacity >= 1f) return this
    var colour = 0xFF shl 24
    for (shift in 0..16 step 8) {
        val below = under shr shift and 0xFF
        val level = (below + ((this shr shift and 0xFF) - below) / opacity).roundToInt().coerceIn(0, 0xFF)
        colour = colour or (level shl shift)
    }
    return colour
}

/** The blur sigma or pixelate block of the paint's style, in image pixels, and 0 for one that has neither. */
internal val Paint.effect: Float
    get() =
        sharedEffect ?: when (style) {
            is RedactionStyle.Blur -> RedactionStrength.blurSigma(painted, style.strength)
            is RedactionStyle.Pixelate -> RedactionStrength.pixelateBlock(painted, style.strength)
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
        val scale = read.size.scaleTo(pixels.width, pixels.height)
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
