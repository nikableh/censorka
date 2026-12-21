package moe.nikableh.censorka.domain.render

import kotlin.math.max
import kotlin.math.min

/**
 * What one blur or pixelate step covers: its layers, one or a group from docs/architecture.md "Blur and pixelate
 * strength". Coverage adds up where members meet, so two antialiased edges that meet leave no seam, and each pixel takes
 * the highest opacity among the members covering it. The union is only ever made for one [tile] at a time, so long
 * layers that cross never make a buffer of their joint box.
 */
class Coverage(
    private val members: List<Member>,
) {
    /**
     * One layer: the mask of its [painted] strokes, which the effect samples, and of what erases [left] of them, which it
     * shows in. The two are the same mask for a layer with no erases.
     */
    class Member(
        val painted: Mask,
        val left: Mask = painted,
        val opacity: Float = 1f,
    )

    constructor(mask: Mask, opacity: Float = 1f) : this(listOf(Member(mask, opacity = opacity)))

    private val shared: Float? = members.map { it.opacity }.distinct().singleOrNull()
    private val erased = members.any { it.left !== it.painted }

    /** The members' boxes inside [image], none empty. */
    fun boxes(image: PixelRect): List<PixelRect> = members.map { it.painted.box.intersect(image) }.filterNot { it.isEmpty }

    /** The box of the pixels inside [image] that any member covers, or null when none does. */
    fun coveredBox(image: PixelRect): PixelRect? {
        var covered = PixelRect(0, 0, 0, 0)
        for (mask in members.map { it.painted }) {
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

    /** The union over [rect]. A single member's own masks are read in place. */
    fun tile(rect: PixelRect): CoverageTile {
        val single = members.singleOrNull()
        if (single != null && single.painted.box.contains(rect) && single.left.box.contains(rect)) {
            return CoverageTile(single.painted, single.left, null, single.opacity)
        }
        val painted = union(rect) { it.painted }
        val left = if (erased) union(rect) { it.left } else painted
        return CoverageTile(painted, left, if (shared == null) levels(rect) else null, shared ?: 1f)
    }

    private fun union(
        rect: PixelRect,
        maskOf: (Member) -> Mask,
    ): Mask {
        val union = Mask(rect.left, rect.top, rect.width, rect.height, ByteArray(rect.width * rect.height))
        for (member in members) {
            maskOf(member).forEachCovered(rect) { index, coverage ->
                union.coverage[index] = min(255, (union.coverage[index].toInt() and 0xFF) + coverage).toByte()
            }
        }
        return union
    }

    /** The highest opacity among the members left at each pixel of [rect]. */
    private fun levels(rect: PixelRect): ByteArray {
        val levels = ByteArray(rect.width * rect.height)
        for (member in members) {
            val level = (member.opacity * 255f + 0.5f).toInt()
            member.left.forEachCovered(rect) { index, _ -> levels[index] = max(levels[index].toInt() and 0xFF, level).toByte() }
        }
        return levels
    }
}

/** Runs [action] for each covered pixel of [rect], with its place in the rows of [rect]. */
private inline fun Mask.forEachCovered(
    rect: PixelRect,
    action: (index: Int, coverage: Int) -> Unit,
) {
    val area = box.intersect(rect)
    for (y in area.top until area.bottom) {
        for (x in area.left until area.right) {
            val coverage = at(x, y)
            if (coverage > 0) action((y - rect.top) * rect.width + x - rect.left, coverage)
        }
    }
}

/**
 * A [Coverage] over part of the image: what the members painted in [mask], and what erases [left] of it. [levels] is laid
 * out like them when the members' opacities differ.
 */
class CoverageTile internal constructor(
    private val mask: Mask,
    private val left: Mask,
    private val levels: ByteArray?,
    private val opacity: Float,
) {
    /** Coverage at a pixel the tile was made for, from 0 to 255, before any erase. The effect samples these pixels. */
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

    /** How much of the effect a pixel the tile was made for takes, from 0 to 1. None where it was erased. */
    fun amount(
        x: Int,
        y: Int,
    ): Float {
        val shown = if (levels == null) opacity else (levels[(y - left.top) * left.width + x - left.left].toInt() and 0xFF) / 255f
        return left.at(x, y) / 255f * shown
    }
}

private val Mask.box: PixelRect get() = PixelRect(left, top, width, height)
