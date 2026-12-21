package moe.nikableh.censorka.domain.render

import kotlin.math.max
import kotlin.math.min

/**
 * What one blur or pixelate step covers: its layers, one or a group from docs/architecture.md "Blur and pixelate
 * strength". Coverage adds up where members meet, so two antialiased edges that meet leave no seam. Each pixel takes the
 * strongest effect and the highest opacity among the members covering it. The union is only ever made for one [tile] at
 * a time, so long layers that cross never make a buffer of their joint box.
 */
class Coverage(
    private val members: List<Member>,
) {
    /**
     * One layer: the mask of its [painted] strokes, which the effect samples, and of what erases [left] of them, which it
     * shows in. The two are the same mask for a layer with no erases. [effect] is its blur sigma or pixelate block.
     */
    class Member(
        val painted: Mask,
        val effect: Float,
        val left: Mask = painted,
        val opacity: Float = 1f,
    )

    constructor(mask: Mask, effect: Float, opacity: Float = 1f) : this(listOf(Member(mask, effect, opacity = opacity)))

    /** The members of each strength, strongest first. Those so close that nobody can tell take the stronger one. */
    private val strengths: List<Strength> =
        buildList {
            for (member in members.sortedByDescending { it.effect }) {
                val last = lastOrNull()
                if (last != null && member.effect >= last.effect * SAME_EFFECT) {
                    last.members += member
                } else {
                    add(Strength(member.effect, mutableListOf(member)))
                }
            }
        }

    private class Strength(
        val effect: Float,
        val members: MutableList<Member>,
    )

    private val opacity: Float? = members.map { it.opacity }.distinct().singleOrNull()
    private val erased = members.any { it.left !== it.painted }

    /** The different strengths, strongest first. */
    val effects: List<Float> get() = strengths.map { it.effect }

    /** The members that take [effect], one of [effects], alone. */
    fun of(effect: Float): Coverage = if (strengths.size == 1) this else Coverage(strengths.first { it.effect == effect }.members)

    /** The members' boxes inside [image], none empty. */
    fun boxes(image: PixelRect): List<PixelRect> = members.map { it.painted.box.intersect(image) }.filterNot { it.isEmpty }

    /** The box of the pixels inside [image] that any member covers, or null when none does. */
    fun coveredBox(image: PixelRect): PixelRect? =
        members
            .map { member ->
                member.painted.box
                    .intersect(image)
                    .coveredBox { x, y -> member.painted.at(x, y) > 0 }
            }.fold(PixelRect(0, 0, 0, 0), PixelRect::union)
            .takeUnless { it.isEmpty }

    /** The union over [rect]. A single member's own masks are read in place. */
    fun tile(rect: PixelRect): CoverageTile {
        val painted = members.unionOver(rect) { it.painted }
        return CoverageTile(painted, shares(rect, painted))
    }

    /** What each strength shows of [rect], strongest first, without those that show nothing. */
    private fun shares(
        rect: PixelRect,
        painted: Mask,
    ): List<CoverageShare> {
        val levels = if (opacity == null) levels(rect) else null
        strengths.singleOrNull()?.let { only ->
            val left = if (erased) only.members.unionOver(rect) { it.left } else painted
            return listOf(CoverageShare(only.effect, left, levels, opacity ?: 1f))
        }
        val taken = ByteArray(rect.width * rect.height)
        return strengths.mapNotNull { strength ->
            val box =
                strength.members
                    .map { it.left.box.intersect(rect) }
                    .fold(PixelRect(0, 0, 0, 0), PixelRect::union)
            if (box.isEmpty) return@mapNotNull null
            val share = strength.members.map { it.left }.sumOver(box)
            for (y in box.top until box.bottom) {
                for (x in box.left until box.right) {
                    val index = (y - box.top) * box.width + x - box.left
                    val at = (y - rect.top) * rect.width + x - rect.left
                    val stronger = taken[at].toInt() and 0xFF
                    val shown = min(share.coverage[index].toInt() and 0xFF, 255 - stronger)
                    share.coverage[index] = shown.toByte()
                    taken[at] = (stronger + shown).toByte()
                }
            }
            CoverageShare(strength.effect, share, levels, opacity ?: 1f)
        }
    }

    private fun List<Member>.unionOver(
        rect: PixelRect,
        maskOf: (Member) -> Mask,
    ): Mask = singleOrNull()?.let(maskOf)?.takeIf { it.box.contains(rect) } ?: map(maskOf).sumOver(rect)

    /** The highest opacity among the members left at each pixel of [rect]. */
    private fun levels(rect: PixelRect): Mask {
        val levels = Mask(rect.left, rect.top, rect.width, rect.height, ByteArray(rect.width * rect.height))
        for (member in members) {
            val level = (member.opacity * 255f + 0.5f).toInt()
            member.left.forEachCovered(rect) { index, _ ->
                levels.coverage[index] = max(levels.coverage[index].toInt() and 0xFF, level).toByte()
            }
        }
        return levels
    }
}

private fun List<Mask>.sumOver(rect: PixelRect): Mask {
    val sum = Mask(rect.left, rect.top, rect.width, rect.height, ByteArray(rect.width * rect.height))
    for (mask in this) {
        mask.forEachCovered(rect) { index, coverage ->
            sum.coverage[index] = min(255, (sum.coverage[index].toInt() and 0xFF) + coverage).toByte()
        }
    }
    return sum
}

/** The box of the pixels in this one that [covers]. Empty when none does. */
private inline fun PixelRect.coveredBox(covers: (x: Int, y: Int) -> Boolean): PixelRect {
    var first = Int.MAX_VALUE
    var last = Int.MIN_VALUE
    var upper = Int.MAX_VALUE
    var lower = Int.MIN_VALUE
    for (y in top until bottom) {
        for (x in left until right) {
            if (!covers(x, y)) continue
            first = min(first, x)
            last = max(last, x + 1)
            upper = min(upper, y)
            lower = y + 1
        }
    }
    return if (first < last) PixelRect(first, upper, last - first, lower - upper) else PixelRect(0, 0, 0, 0)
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

/** A [Coverage] over part of the image: what the members [painted], and what of it each strength shows, strongest first. */
class CoverageTile internal constructor(
    private val painted: Mask,
    internal val shares: List<CoverageShare>,
) {
    /** Coverage at a pixel the tile was made for, from 0 to 255, before any erase. The effect samples these pixels. */
    fun at(
        x: Int,
        y: Int,
    ): Int = painted.at(x, y)

    /** The box of the covered pixels in [rect], which the tile was made for. Empty when it covers none. */
    fun coveredBox(rect: PixelRect): PixelRect = rect.coveredBox { x, y -> at(x, y) > 0 }
}

/**
 * The part of a tile that takes one [effect]: what is left of its members where no stronger member covers. The parts
 * of a pixel two strengths share an edge in add up to what is covered of it. [levels] holds the opacity of each pixel
 * when the members' opacities differ.
 */
class CoverageShare internal constructor(
    val effect: Float,
    private val mask: Mask,
    private val levels: Mask?,
    private val opacity: Float,
) {
    /** How much of the effect a pixel takes, from 0 to 1. None where it was erased or a stronger member covers. */
    fun amount(
        x: Int,
        y: Int,
    ): Float {
        if (!mask.box.contains(x, y)) return 0f
        return mask.at(x, y) / 255f * if (levels == null) opacity else levels.at(x, y) / 255f
    }

    /** The box of the pixels in [rect] that take any of it. Empty when none does. */
    fun coveredBox(rect: PixelRect): PixelRect = rect.intersect(mask.box).coveredBox { x, y -> mask.at(x, y) > 0 }
}

private val Mask.box: PixelRect get() = PixelRect(left, top, width, height)

/** Shapes alike to the eye can differ in the last digits of their size, and a pass for each would show no difference. */
private const val SAME_EFFECT = 0.99f
