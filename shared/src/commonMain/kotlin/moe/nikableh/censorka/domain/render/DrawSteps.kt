package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.asShape
import moe.nikableh.censorka.domain.document.partsBy
import moe.nikableh.censorka.domain.document.styleRuns
import moe.nikableh.censorka.domain.document.withoutErases
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.thickness
import kotlin.concurrent.Volatile
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Works out draw steps, keeping the grid masks of the shapes the last call used, so a render after a change to one
 * layer rasterizes that layer's mask alone. Calls may run at once, and then one's masks may be made again.
 */
internal class DrawSteps(
    private val rasterizer: MaskRasterizer,
) {
    @Volatile private var kept: GridMasks? = null

    /**
     * [visible] layers, bottom first, in the steps the renderer draws them, from docs/architecture.md "Blur and
     * pixelate strength". A stroke layer counts as one layer per run of strokes in one style, and a blur or pixelate run
     * whose paths differ in width as one per width, so each takes the strength of its own width. A solid or smart fill
     * layer and an added image are a step of their own. Blur layers that overlap or touch form one step, a group, and so do pixelate layers,
     * which draws at its top member's place. A layer of another style ends every group it overlaps. Touching is decided on a grid over [imageSize] alone, so the
     * preview, the export and a region read group alike.
     */
    fun of(
        visible: List<Layer>,
        imageSize: ImageSize,
    ): List<List<Paint>> = ofPaints(visible.paints(), imageSize)

    /** [of] the paints of some layers, bottom first. */
    fun ofPaints(
        layers: List<Paint>,
        imageSize: ImageSize,
    ): List<List<Paint>> {
        if (layers.count { it.isEffect } < 2) return layers.map { listOf(it) }
        val known = kept?.takeIf { it.imageSize == imageSize }?.masks.orEmpty()
        val grid = TouchGrid(layers, imageSize, rasterizer, known)
        val steps = drawSteps(layers, grid)
        kept = GridMasks(imageSize, grid.used)
        return steps
    }
}

private class GridMasks(
    val imageSize: ImageSize,
    val masks: Map<LayerShape, Mask?>,
)

private fun drawSteps(
    layers: List<Paint>,
    grid: TouchGrid,
): List<List<Paint>> {
    val open = mutableListOf<Group>()
    val groupOf = arrayOfNulls<Group>(layers.size)
    layers.forEachIndexed { index, layer ->
        val kind = layer.style?.kind
        // What lies above a group must not be blurred or pixelated by the group drawn above it
        open.removeAll { group -> group.kind != kind && group.members.any { grid.touch(it, index) } }
        if (kind == null || !layer.isEffect) return@forEachIndexed
        val joined = open.filter { group -> group.kind == kind && group.members.any { grid.touch(it, index) } }
        val group = Group(kind, joined.flatMap { it.members } + index)
        open.removeAll(joined)
        open += group
        group.members.forEach { groupOf[it] = group }
    }
    return layers.indices.mapNotNull { index ->
        val group = groupOf[index]
        when {
            group == null -> listOf(layers[index])
            group.members.max() == index -> group.members.sorted().map(layers::get)
            else -> null
        }
    }
}

private class Group(
    val kind: StyleKind,
    val members: List<Int>,
)

/**
 * One shape in one style, what the renderer draws as one. A layer draws as one or more. [layer] owns it. A null [style] is
 * a layer that draws its own pixels.
 */
internal data class Paint(
    val layer: LayerId,
    val shape: LayerShape,
    val style: RedactionStyle?,
    val previewOpacity: Float,
    /** The blur sigma or pixelate block, in image pixels, that merged parts share. Null takes the one of its own size. */
    val sharedEffect: Float? = null,
    /** What merged smart fills take their one colour from. Null takes it from [painted]. */
    val sharedSample: LayerShape? = null,
    /** The layers with their own pixels below a smart fill that it takes its colour from too, bottom first. */
    val pictures: List<LayerShape.Framed> = emptyList(),
) {
    /**
     * [shape] with what its erases took off it. An erase only uncovers, so strength, groups, samples and medians come
     * from this one, and what is left of a layer looks as it did before.
     */
    val painted: LayerShape = shape.withoutErases()

    /** What a smart fill takes its colour from. */
    val sample: FillSample get() = FillSample(sharedSample ?: painted, pictures)
}

/** The paints of these visible layers, bottom first. Each smart fill knows the layers with their own pixels below it, and changes with them. */
internal fun List<Layer>.paints(): List<Paint> {
    val pictures = mutableListOf<LayerShape.Framed>()
    return flatMap { layer ->
        (layer.shape as? LayerShape.Framed)?.let { pictures += it }
        val paints = layer.paints()
        if (pictures.isEmpty()) paints else paints.map { it.over(pictures) }
    }
}

private fun Paint.over(below: List<LayerShape.Framed>): Paint {
    if (style !is RedactionStyle.SmartFill) return this
    val bounds = sample.shape.bounds()?.inflate(1f) ?: return this
    return copy(pictures = below.filter { it.bounds()?.meets(bounds) == true })
}

/**
 * One paint per part of [styleRuns], and an effect run one per thickness. The merged parts of a layer give the paints they
 * gave before the merge, so the picture stays, with one strength and one smart fill colour for them all.
 */
private fun Layer.paints(): List<Paint> {
    val sections =
        shape.sections.map { part ->
            part.styleRuns().flatMap { (style, run) -> Paint(id, run, style, previewOpacity).byThickness() }
        }
    val merged = (shape as? LayerShape.Stroke)?.merged?.size ?: 0
    return sections.take(merged).flatten().alike() + sections.drop(merged).flatten()
}

/** These with the largest effect of each kind among them, and one sample for every smart fill. */
private fun List<Paint>.alike(): List<Paint> {
    val effects = filter { it.isEffect }.groupBy { it.style?.kind }.mapValues { (_, paints) -> paints.maxOf { it.effect } }
    val filled = filter { it.style is RedactionStyle.SmartFill }.map { MergedPart(it.painted) }
    return map { paint ->
        when {
            paint.isEffect -> paint.copy(sharedEffect = effects[paint.style?.kind])
            paint.style is RedactionStyle.SmartFill -> paint.copy(sharedSample = filled.asShape())
            else -> paint
        }
    }
}

private fun Paint.byThickness(): List<Paint> {
    val stroke = shape as? LayerShape.Stroke
    if (stroke == null || stroke.merged.isNotEmpty() || !isEffect) return listOf(this)
    val parts = stroke.partsBy { it.thickness }
    return if (parts.size < 2) listOf(this) else parts.map { copy(shape = it) }
}

internal val Paint.isEffect: Boolean get() = style is RedactionStyle.Blur || style is RedactionStyle.Pixelate

/**
 * Layer masks on a grid of at most [GROUP_GRID] cells a side, made when first asked for. Two layers touch when a cell
 * one covers is at most one cell from a cell the other covers, so the slack errs toward grouping, and toward ending a
 * group for a layer of another style.
 */
private class TouchGrid(
    private val layers: List<Paint>,
    imageSize: ImageSize,
    private val rasterizer: MaskRasterizer,
    private val known: Map<LayerShape, Mask?>,
) {
    private val scale = min(1f, GROUP_GRID / max(imageSize.width, imageSize.height).toFloat())
    private val width = ceil(imageSize.width * scale).toInt()
    private val height = ceil(imageSize.height * scale).toInt()

    /** The masks this grid read or made, by shape. */
    val used = HashMap<LayerShape, Mask?>()

    fun touch(
        a: Int,
        b: Int,
    ): Boolean {
        val slack = 2f / scale
        val first = layers[a].shape.bounds()?.inflate(slack) ?: return false
        val second = layers[b].shape.bounds() ?: return false
        if (first.right < second.left || second.right < first.left || first.bottom < second.top || second.bottom < first.top) return false
        val one = mask(a) ?: return false
        val other = mask(b) ?: return false
        for (y in one.top until one.top + one.height) {
            for (x in one.left until one.left + one.width) {
                if (one.at(x, y) == 0) continue
                for (dy in -1..1) for (dx in -1..1) if (other.covers(x + dx, y + dy)) return true
            }
        }
        return false
    }

    private fun mask(index: Int): Mask? {
        val shape = layers[index].painted
        if (shape !in used) used[shape] = if (shape in known) known[shape] else rasterizer.rasterize(shape, scale, width, height)
        return used[shape]
    }

    private fun Mask.covers(
        x: Int,
        y: Int,
    ): Boolean = x in left until left + width && y in top until top + height && at(x, y) > 0
}

/** Cells along the longer side of the grid layers are grouped on. A cell of a 50 MP photo is about 17 pixels. */
private const val GROUP_GRID = 512f
