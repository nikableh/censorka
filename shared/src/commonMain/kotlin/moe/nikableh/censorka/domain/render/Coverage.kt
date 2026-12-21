package moe.nikableh.censorka.domain.render

import kotlin.math.max
import kotlin.math.min

/**
 * What one blur or pixelate step covers: the masks of its layers, one or a group from docs/architecture.md "Blur and
 * pixelate strength", each with its opacity. Coverage adds up where members meet, so two antialiased edges that meet
 * leave no seam, and each pixel takes the highest opacity among the members covering it. The union is only ever made
 * for one [tile] at a time, so long layers that cross never make a buffer of their joint box.
 */
class Coverage(
    private val masks: List<Mask>,
    private val opacities: List<Float>,
) {
    constructor(mask: Mask, opacity: Float = 1f) : this(listOf(mask), listOf(opacity))

    init {
        require(masks.size == opacities.size) { "Expected an opacity for each of ${masks.size} masks, got ${opacities.size}" }
    }

    private val shared: Float? = opacities.distinct().singleOrNull()

    /** The members' boxes inside [image], none empty. */
    fun boxes(image: PixelRect): List<PixelRect> = masks.map { it.box.intersect(image) }.filterNot { it.isEmpty }

    /** The box of the pixels inside [image] that any member covers, or null when none does. */
    fun coveredBox(image: PixelRect): PixelRect? {
        var covered = PixelRect(0, 0, 0, 0)
        for (mask in masks) {
            val area = mask.box.intersect(image)
            var left = Int.MAX_VALUE
            var top = Int.MAX_VALUE
            var right = Int.MIN_VALUE
            var bottom = Int.MIN_VALUE
            for (y in area.top until area.bottom) {
                for (x in area.left until area.right) {
                    if (mask.at(x, y) == 0) continue
                    left = min(left, x)
                    right = max(right, x + 1)
                    top = min(top, y)
                    bottom = max(bottom, y + 1)
                }
            }
            if (left < right) covered = covered.union(PixelRect(left, top, right - left, bottom - top))
        }
        return covered.takeUnless { it.isEmpty }
    }

    /** The union over [rect]. A single member's own mask is read in place. */
    fun tile(rect: PixelRect): CoverageTile {
        val single = masks.singleOrNull()
        if (single != null && single.box.contains(rect)) return CoverageTile(single, null, opacities.single())
        val union = Mask(rect.left, rect.top, rect.width, rect.height, ByteArray(rect.width * rect.height))
        val levels = if (shared == null) ByteArray(union.coverage.size) else null
        masks.forEachIndexed { member, mask ->
            val level = (opacities[member] * 255f + 0.5f).toInt()
            val area = mask.box.intersect(rect)
            for (y in area.top until area.bottom) {
                for (x in area.left until area.right) {
                    val coverage = mask.at(x, y)
                    if (coverage == 0) continue
                    val index = (y - rect.top) * rect.width + x - rect.left
                    union.coverage[index] = min(255, (union.coverage[index].toInt() and 0xFF) + coverage).toByte()
                    if (levels != null) levels[index] = max(levels[index].toInt() and 0xFF, level).toByte()
                }
            }
        }
        return CoverageTile(union, levels, shared ?: 1f)
    }
}

/** A [Coverage] over part of the image: [mask], with [levels] laid out like it when the members' opacities differ. */
class CoverageTile internal constructor(
    private val mask: Mask,
    private val levels: ByteArray?,
    private val opacity: Float,
) {
    /** Coverage at a pixel the tile was made for, from 0 to 255. */
    fun at(
        x: Int,
        y: Int,
    ): Int = mask.at(x, y)

    /** The box of the covered pixels in [rect], which the tile was made for. Empty when it covers none. */
    fun coveredBox(rect: PixelRect): PixelRect {
        var left = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var top = Int.MAX_VALUE
        var bottom = Int.MIN_VALUE
        for (y in rect.top until rect.bottom) {
            for (x in rect.left until rect.right) {
                if (mask.at(x, y) == 0) continue
                left = min(left, x)
                right = max(right, x + 1)
                top = min(top, y)
                bottom = y + 1
            }
        }
        return if (left < right) PixelRect(left, top, right - left, bottom - top) else PixelRect(0, 0, 0, 0)
    }

    /** How much of the effect a pixel the tile was made for takes, from 0 to 1, given its [coverage]. */
    fun amount(
        x: Int,
        y: Int,
        coverage: Int,
    ): Float {
        val shown = if (levels == null) opacity else (levels[(y - mask.top) * mask.width + x - mask.left].toInt() and 0xFF) / 255f
        return coverage / 255f * shown
    }
}

private val Mask.box: PixelRect get() = PixelRect(left, top, width, height)
