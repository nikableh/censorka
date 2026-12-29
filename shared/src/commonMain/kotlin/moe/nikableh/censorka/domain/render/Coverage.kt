package moe.nikableh.censorka.domain.render

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What one blur or pixelate step covers: its layers, one or a group from docs/architecture.md "Blur and pixelate
 * strength". Each pixel takes the strongest effect and the highest opacity among the members covering it, and in a
 * [blurTile] a stronger effect fades out over the weaker members beside it instead of ending in a line. The union is
 * only ever made for one [tile] at a time, so long layers that cross never make a buffer of their joint box.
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
    ) {
        /** Round what is left of the members. */
        val box by lazy(LazyThreadSafetyMode.NONE) { members.map { it.left.box }.joint() }
        val fade by lazy(LazyThreadSafetyMode.NONE) { Fade(members.map { it.left }, effect * FADE_PER_SIGMA) }
    }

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
            .map { it.painted.coveredBox(image) }
            .fold(PixelRect(0, 0, 0, 0), PixelRect::union)
            .takeUnless { it.isEmpty }

    /** The box in [image] of the pixels that a [blurTile] can show [effect] in, one of [effects]. */
    fun blurBox(
        effect: Float,
        image: PixelRect,
    ): PixelRect {
        val own = of(effect).boxes(image).joint()
        if (own.isEmpty || effect == strengths.last().effect) return own
        return own.grownBy(blurFade(effect)).intersect(boxes(image).joint())
    }

    /** The union over [rect]. A single member's own masks are read in place. */
    fun tile(rect: PixelRect): CoverageTile = tile(rect, rect, fades = false)

    /**
     * [tile] for a blur, whose strengths fade into each other. The tile knows what they show in
     * [target] alone, a part of [rect].
     */
    fun blurTile(
        rect: PixelRect,
        target: PixelRect = rect,
    ): CoverageTile = tile(rect, target, fades = true)

    private fun tile(
        rect: PixelRect,
        target: PixelRect,
        fades: Boolean,
    ): CoverageTile {
        val painted = members.unionOver(rect) { it.painted }
        return CoverageTile(painted, shares(target, painted, fades))
    }

    /** What each strength shows of [rect], strongest first, without those that show nothing. [painted] covers it and may reach further. */
    private fun shares(
        rect: PixelRect,
        painted: Mask,
        fades: Boolean,
    ): List<CoverageShare> {
        val levels = if (opacity == null) levels(rect) else null
        strengths.singleOrNull()?.let { only ->
            val left = if (erased) only.members.unionOver(rect) { it.left } else painted
            return listOf(CoverageShare(only.effect, left, levels, opacity ?: 1f))
        }
        val left = if (erased) members.unionOver(rect) { it.left } else painted
        val taken = ByteArray(rect.width * rect.height)
        return strengths.mapIndexedNotNull { i, strength ->
            val own = strength.box.intersect(rect)
            // It fades over the weaker ones alone, so nothing else of what it reaches is worked out
            val weaker = if (fades) strengths.subList(i + 1, strengths.size).map { it.box }.joint() else PixelRect(0, 0, 0, 0)
            val faded =
                if (weaker.isEmpty) {
                    weaker
                } else {
                    strength.fade.box
                        .intersect(weaker)
                        .intersect(rect)
                }
            val box = own.union(faded)
            if (box.isEmpty) return@mapIndexedNotNull null
            val share = strength.members.map { it.left }.sumOver(box)
            share.takeFrom(left, taken, rect, if (faded.isEmpty) null else strength.fade.over(faded))
            CoverageShare(strength.effect, share, levels, opacity ?: 1f)
        }
    }

    /**
     * Cuts this one down to what is left of [left] once the stronger ones have [taken] theirs from the pixels of [rect],
     * adds what it shows [near] itself, and takes both.
     */
    private fun Mask.takeFrom(
        left: Mask,
        taken: ByteArray,
        rect: PixelRect,
        near: Fade.Near?,
    ) {
        for (y in top until top + height) {
            val row = (y - top) * width
            val takenRow = (y - rect.top) * rect.width + this.left - rect.left
            val leftRow = (y - left.top) * left.width + this.left - left.left
            near?.moveTo(y)
            for (i in 0 until width) {
                val stronger = taken[takenRow + i].toInt() and 0xFF
                // Never more than is covered here, so no pixel outside the layers changes
                val rest = (left.coverage[leftRow + i].toInt() and 0xFF) - stronger
                if (rest <= 0) {
                    coverage[row + i] = 0
                    continue
                }
                var shown = min(coverage[row + i].toInt() and 0xFF, rest)
                if (near != null && shown < rest) shown = max(shown, (rest * near.at(this.left + i)).rounded())
                coverage[row + i] = shown.toByte()
                taken[takenRow + i] = (stronger + shown).toByte()
            }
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

/**
 * How a strength fades out beside its own [masks]: from all of it at their edge to none [width] pixels away. Distances
 * are measured between cells a fraction of [width] wide, so a wide fade costs no more than a narrow one. The cells start
 * at the corner of the masks' box, so a render of part of the image that holds all of them fades as the whole does.
 */
private class Fade(
    private val masks: List<Mask>,
    private val width: Float,
) {
    private val cell: Int =
        run {
            var side = 1
            while (side * 2 * CELLS_PER_FADE <= width) side *= 2
            side
        }
    private val reach = ceil(width / cell).toInt()
    private val own = masks.map { it.box }.joint()

    /** The pixels it can reach. */
    val box: PixelRect = if (own.isEmpty) own else own.grownBy(ceil(width).toInt())

    private val cells = own.inCells()

    /** Which of [cells] hold a covered pixel. Null when a cell is a pixel, which the masks answer themselves. */
    private val covered: ByteArray? =
        if (cell == 1) {
            null
        } else {
            ByteArray(cells.width * cells.height).also { covered ->
                for (mask in masks) {
                    for (y in 0 until mask.height) {
                        val row = (mask.top + y - own.top) / cell * cells.width
                        var x = 0
                        while (x < mask.width) {
                            val column = (mask.left + x - own.left) / cell
                            val end = min(mask.width, (column + 1) * cell + own.left - mask.left)
                            if (covered[row + column] == NONE && mask.coversAny(y, x, end)) covered[row + column] = 1
                            x = end
                        }
                    }
                }
            }
        }

    private fun Mask.coversAny(
        row: Int,
        from: Int,
        to: Int,
    ): Boolean {
        for (i in row * width + from until row * width + to) if (coverage[i] != NONE) return true
        return false
    }

    /** Sets [line], the cells of [row] from [column] on, to which of them hold a covered pixel. False when none does. */
    private fun readRow(
        row: Int,
        column: Int,
        line: ByteArray,
    ): Boolean {
        if (row !in cells.top until cells.bottom) return false
        line.fill(NONE)
        if (covered != null) {
            copyRow(covered, row * cells.width, 0, cells.width, column, line)
        } else {
            for (mask in masks) {
                val y = own.top + row - mask.top
                if (y in 0 until mask.height) copyRow(mask.coverage, y * mask.width, mask.left - own.left, mask.width, column, line)
            }
        }
        return line.any { it != NONE }
    }

    /** Adds the [count] cells of [from] at [start], the first of which is [left], to [line], which begins at [column]. */
    private fun copyRow(
        from: ByteArray,
        start: Int,
        left: Int,
        count: Int,
        column: Int,
        line: ByteArray,
    ) {
        for (x in max(left, column) until min(left + count, column + line.size)) {
            val value = from[start + x - left]
            if (value != NONE) line[x - column] = value
        }
    }

    private fun PixelRect.inCells(): PixelRect {
        val column = (left - own.left).floorDiv(cell)
        val row = (top - own.top).floorDiv(cell)
        return PixelRect(
            column,
            row,
            (right - 1 - own.left).floorDiv(cell) - column + 1,
            (bottom - 1 - own.top).floorDiv(cell) - row + 1,
        )
    }

    /** The fade over [rect]. */
    fun over(rect: PixelRect): Near {
        // One more on each side, since a pixel lies between cells
        val area = rect.inCells().grownBy(1)
        val across = across(area)
        val shown = FloatArray(area.width * area.height)
        for (row in 0 until area.height) {
            for (column in 0 until area.width) {
                var nearest = reach * reach
                var down = 0
                while (down <= reach && down * down < nearest) {
                    val above = across[(row + reach - down) * area.width + column].toInt()
                    val below = across[(row + reach + down) * area.width + column].toInt()
                    val beside = min(above, below)
                    nearest = min(nearest, beside * beside + down * down)
                    down++
                }
                val away = min(1f, sqrt(nearest.toFloat()) * cell / width)
                shown[row * area.width + column] = 1f - away * away * (3f - 2f * away)
            }
        }
        return Near(own.left, own.top, area, cell, shown)
    }

    /** Cells to the nearest covered one in the same row, at most [reach], for [area] and [reach] rows above and below it. */
    private fun across(area: PixelRect): ByteArray {
        val rows = area.height + reach * 2
        val across = ByteArray(area.width * rows) { reach.toByte() }
        val line = ByteArray(area.width + reach * 2)
        for (row in 0 until rows) {
            if (!readRow(area.top - reach + row, area.left - reach, line)) continue
            // The place in [line] of a cell is [reach] more than its place in the row
            val start = row * area.width - reach
            var away = reach
            for (x in 0 until area.width + reach) {
                away = if (line[x] != NONE) 0 else min(reach, away + 1)
                if (x >= reach) across[start + x] = away.toByte()
            }
            away = reach
            for (x in line.lastIndex downTo reach) {
                away = if (line[x] != NONE) 0 else min(reach, away + 1)
                if (x < area.width + reach && away < across[start + x]) across[start + x] = away.toByte()
            }
        }
        return across
    }

    /** How much of the strength shows at each pixel, from 0 to 1, read between the cells of [area] from ([originX], [originY]). */
    class Near(
        private val originX: Int,
        private val originY: Int,
        private val area: PixelRect,
        private val cell: Int,
        private val shown: FloatArray,
    ) {
        private var top = 0
        private var down = 0f

        /** The row that [at] reads. */
        fun moveTo(y: Int) {
            if (cell == 1) {
                top = (y - originY - area.top) * area.width
                return
            }
            val row = (y - originY + 0.5f) / cell - 0.5f - area.top
            top = row.toInt() * area.width
            down = row - row.toInt()
        }

        fun at(x: Int): Float {
            if (cell == 1) return shown[top + x - originX - area.left]
            val column = (x - originX + 0.5f) / cell - 0.5f - area.left
            val index = top + column.toInt()
            val across = column - column.toInt()
            val upper = shown[index] + (shown[index + 1] - shown[index]) * across
            val lower = shown[index + area.width] + (shown[index + area.width + 1] - shown[index + area.width]) * across
            return upper + (lower - upper) * down
        }
    }
}

private fun List<Mask>.sumOver(rect: PixelRect): Mask {
    val sum = Mask(rect.left, rect.top, rect.width, rect.height, ByteArray(rect.width * rect.height))
    forEachIndexed { i, mask ->
        if (i == 0) {
            val area = mask.box.intersect(rect)
            for (y in if (area.isEmpty) IntRange.EMPTY else area.top until area.bottom) {
                val from = (y - mask.top) * mask.width + area.left - mask.left
                mask.coverage.copyInto(sum.coverage, (y - rect.top) * rect.width + area.left - rect.left, from, from + area.width)
            }
        } else {
            mask.forEachCovered(rect) { index, coverage ->
                sum.coverage[index] = min(255, (sum.coverage[index].toInt() and 0xFF) + coverage).toByte()
            }
        }
    }
    return sum
}

/** Runs [action] for each covered pixel of [rect], with its place in the rows of [rect]. */
private inline fun Mask.forEachCovered(
    rect: PixelRect,
    action: (index: Int, coverage: Int) -> Unit,
) {
    val area = box.intersect(rect)
    for (y in area.top until area.bottom) {
        val from = (y - top) * width + area.left - left
        val to = (y - rect.top) * rect.width + area.left - rect.left
        for (i in 0 until area.width) {
            val coverage = coverage[from + i].toInt() and 0xFF
            if (coverage > 0) action(to + i, coverage)
        }
    }
}

/** A [Coverage] over part of the image: what the members [painted], and what of it each strength shows, strongest first. */
class CoverageTile internal constructor(
    internal val painted: Mask,
    internal val shares: List<CoverageShare>,
) {
    /** Coverage at a pixel the tile was made for, from 0 to 255, before any erase. The effect samples these pixels. */
    fun at(
        x: Int,
        y: Int,
    ): Int = painted.at(x, y)

    /** The box of the covered pixels in [rect], which the tile was made for. Empty when it covers none. */
    fun coveredBox(rect: PixelRect): PixelRect = painted.coveredBox(rect)
}

/**
 * The part of a tile that takes one [effect]: what is left of its members where no stronger member covers, and in a blur
 * what it fades into. The parts of a pixel that several strengths share add up to what is covered of it. [levels] holds
 * the opacity of each pixel when the members' opacities differ.
 */
class CoverageShare internal constructor(
    val effect: Float,
    private val mask: Mask,
    private val levels: Mask?,
    private val opacity: Float,
) {
    /** What each coverage takes, before the [levels] if there are any. */
    private val shown = FloatArray(256) { if (levels == null) it / 255f * opacity else it / 255f }

    /** How much of the effect a pixel takes, from 0 to 1. None where it was erased or a stronger member covers. */
    fun amount(
        x: Int,
        y: Int,
    ): Float {
        if (!mask.box.contains(x, y)) return 0f
        return mask.at(x, y) / 255f * if (levels == null) opacity else levels.at(x, y) / 255f
    }

    /** [amount] of the pixels of row [y] from [left] on, which lie inside what the share was made for. */
    fun amounts(
        y: Int,
        left: Int,
        row: FloatArray,
        count: Int,
    ) {
        val own = (y - mask.top) * mask.width + left - mask.left
        for (i in 0 until count) row[i] = shown[mask.coverage[own + i].toInt() and 0xFF]
        if (levels == null) return
        val level = (y - levels.top) * levels.width + left - levels.left
        for (i in 0 until count) if (row[i] != 0f) row[i] *= (levels.coverage[level + i].toInt() and 0xFF) / 255f
    }

    /** The box of the pixels in [rect] that take any of it. Empty when none does. */
    fun coveredBox(rect: PixelRect): PixelRect = mask.coveredBox(rect)
}

internal val Mask.box: PixelRect get() = PixelRect(left, top, width, height)

/** The box of the pixels in [rect] that this covers. Empty when it covers none. Only the pixels outside it are looked at. */
internal fun Mask.coveredBox(rect: PixelRect): PixelRect {
    val area = rect.intersect(box)
    var first = area.right - left
    var last = area.left - left
    var upper = area.top - top
    var lower = area.bottom - top

    fun covers(row: Int): Boolean {
        for (i in row * width + area.left - left until row * width + area.right - left) if (coverage[i] != NONE) return true
        return false
    }
    while (upper < lower && !covers(upper)) upper++
    while (lower > upper && !covers(lower - 1)) lower--
    if (area.isEmpty || upper == lower) return PixelRect(0, 0, 0, 0)
    for (row in upper until lower) {
        val start = row * width
        var x = area.left - left
        while (x < first && coverage[start + x] == NONE) x++
        first = min(first, x)
        x = area.right - left
        while (x > last && coverage[start + x - 1] == NONE) x--
        last = max(last, x)
    }
    return PixelRect(left + first, top + upper, last - first, lower - upper)
}

private const val NONE: Byte = 0

/** Shapes alike to the eye can differ in the last digits of their size, and a pass for each would show no difference. */
private const val SAME_EFFECT = 0.99f

/** How many pixels a blur of [sigma] fades out over beside its layers. */
internal fun blurFade(sigma: Float): Int = ceil(sigma * FADE_PER_SIGMA).toInt()

/** How far a blur fades into a weaker one beside it, in sigmas of its own. */
private const val FADE_PER_SIGMA = 2f

/** The fewest cells a fade is measured in. */
private const val CELLS_PER_FADE = 8
