package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * [layers], visible and bottom first, in the steps the renderer draws them, from docs/architecture.md "Blur and
 * pixelate strength". A solid or smart fill layer is a step of its own. Blur layers that overlap or touch form one
 * step, a group, and so do pixelate layers, which draws at its top member's place. A layer of another style ends every
 * group it overlaps. Touching is decided on a grid over [imageSize] alone, so the preview, the export and a region read
 * group alike.
 */
internal fun drawSteps(
    layers: List<Layer>,
    imageSize: ImageSize,
    rasterizer: MaskRasterizer,
): List<List<Layer>> {
    if (layers.count { it.style.isEffect } < 2) return layers.map { listOf(it) }
    val grid = TouchGrid(layers, imageSize, rasterizer)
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

private val RedactionStyle.isEffect: Boolean get() = this is RedactionStyle.Blur || this is RedactionStyle.Pixelate

/**
 * Layer masks on a grid of at most [GROUP_GRID] cells a side, made when first asked for. Two layers touch when a cell
 * one covers is at most one cell from a cell the other covers, so the slack errs toward grouping, and toward ending a
 * group for a layer of another style.
 */
private class TouchGrid(
    private val layers: List<Layer>,
    imageSize: ImageSize,
    private val rasterizer: MaskRasterizer,
) {
    private val scale = min(1f, GROUP_GRID / max(imageSize.width, imageSize.height).toFloat())
    private val width = ceil(imageSize.width * scale).toInt()
    private val height = ceil(imageSize.height * scale).toInt()
    private val masks = arrayOfNulls<Mask>(layers.size)
    private val made = BooleanArray(layers.size)

    fun touch(
        a: Int,
        b: Int,
    ): Boolean {
        val slack = 2f / scale
        val first = layers[a].bounds()?.inflate(slack) ?: return false
        val second = layers[b].bounds() ?: return false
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
        if (!made[index]) {
            masks[index] = rasterizer.rasterize(layers[index].shape, scale, width, height)
            made[index] = true
        }
        return masks[index]
    }

    private fun Mask.covers(
        x: Int,
        y: Int,
    ): Boolean = x in left until left + width && y in top until top + height && at(x, y) > 0
}

/** Cells along the longer side of the grid layers are grouped on. A cell of a 50 MP photo is about 17 pixels. */
private const val GROUP_GRID = 512f
