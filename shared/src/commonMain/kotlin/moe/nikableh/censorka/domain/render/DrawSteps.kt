package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.bounds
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
     * layer is a step of its own. Blur layers that overlap or touch form one step, a group, and so do pixelate layers,
     * which draws at its top member's place. A layer of another style ends every group it overlaps. Touching is decided on a grid over [imageSize] alone, so the
     * preview, the export and a region read group alike.
     */
    fun of(
        visible: List<Layer>,
        imageSize: ImageSize,
    ): List<List<Paint>> {
        val layers = visible.flatMap { it.paints() }
        if (layers.count { it.style.isEffect } < 2) return layers.map { listOf(it) }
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
        val kind = layer.style.kind
        // What lies above a group must not be blurred or pixelated by the group drawn above it
        open.removeAll { group -> group.kind != kind && group.members.any { grid.touch(it, index) } }
        if (!layer.style.isEffect) return@forEachIndexed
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

/** One shape in one style, what the renderer draws as one. A layer draws as one or more. [layer] owns it. */
internal data class Paint(
    val layer: LayerId,
    val shape: LayerShape,
    val style: RedactionStyle,
    val previewOpacity: Float,
)

/**
 * A region is one paint. A stroke layer is one paint per run of strokes in one style, in drawing order, so a solid stroke
 * drawn after a blur one stays on top of it.
 */
private fun Layer.paints(): List<Paint> =
    when (val shape = shape) {
        is LayerShape.Region -> {
            listOf(Paint(id, shape, shape.style, previewOpacity))
        }

        is LayerShape.Stroke -> {
            shape.styleRuns().flatMap { run -> Paint(id, shape.copy(paths = run), run.first().style, previewOpacity).byWidth() }
        }
    }

private fun LayerShape.Stroke.styleRuns(): List<List<StrokePath>> {
    val runs = mutableListOf<MutableList<StrokePath>>()
    for (path in paths) {
        val last = runs.lastOrNull()
        if (last != null && last.last().style == path.style) last += path else runs += mutableListOf(path)
    }
    return runs
}

private fun Paint.byWidth(): List<Paint> {
    val stroke = shape as? LayerShape.Stroke
    if (stroke == null || !style.isEffect) return listOf(this)
    val widths = stroke.paths.groupBy { it.width }
    return if (widths.size < 2) listOf(this) else widths.values.map { copy(shape = stroke.copy(paths = it)) }
}

private val RedactionStyle.isEffect: Boolean get() = this is RedactionStyle.Blur || this is RedactionStyle.Pixelate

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
        val shape = layers[index].shape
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
