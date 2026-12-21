package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * What the erases of a stroke layer leave of its strokes and merged areas. Square cells are measured against each piece,
 * and a cell that is neither whole nor empty splits in four, down to MIN_CELL. A search that runs into MAX_CELLS says
 * something is left, so a layer that shows something never counts as empty. Paths go in short pieces, so a cell measures
 * only what is near it.
 * None of this draws. The mask rasterizer does.
 */

/** True when something of the layer's strokes is left under the erase [path] and inside the closed outline [shown]. */
internal fun LayerShape.Stroke.isLeftUnder(
    path: StrokePath,
    shown: List<Point>,
): Boolean {
    val reach = path.bounds(ruler = false) ?: return false
    val area = reach.common(Rect.of(shown)) ?: return false
    val within = listOf(path.extents(ruler = false) { it }, listOf(Outline(shown)))
    return sections.any { it.remains.isAnyIn(area, within) }
}

/** True when something of the shape is left inside the closed outline [shown]. */
internal fun LayerShape.isLeftInside(shown: List<Point>): Boolean {
    val within = listOf(listOf(Outline(shown)))
    return sections.any { it.remains.isAnyIn(Rect.of(shown), within) }
}

/** True when something of the shape is left inside the closed outline [shown] and outside the convex [frame]. */
internal fun LayerShape.isLeftOutside(
    frame: List<Point>,
    shown: List<Point>,
): Boolean {
    val within = listOf(listOf(Outline(shown)), frame.indices.map { HalfPlane.outside(frame, it) })
    return sections.any { it.remains.isAnyIn(Rect.of(shown), within) }
}

internal sealed interface Extent {
    /** How far inside [point] lies, or outside when negative. Never more than the distance to the edge. */
    fun depth(point: Point): Double
}

private class Line(
    val points: List<Point>,
    val half: Double,
) : Extent {
    override fun depth(point: Point): Double = half - distanceToPolyline(point, points, closed = false)
}

/** A closed outline, filled by the nonzero rule. */
private class Outline(
    val points: List<Point>,
) : Extent {
    private val box = Rect.of(points)

    override fun depth(point: Point): Double {
        // The box is no nearer than the outline, and far cheaper to measure
        val outside = maxOf(box.left - point.x, point.x - box.right, box.top - point.y, point.y - box.bottom)
        if (outside > maxOf(box.width, box.height) / 4f) return -outside.toDouble()
        val edge = distanceToPolyline(point, points, closed = true)
        return if (windingNumber(points, point) != 0) edge else -edge
    }
}

/** Everything past the line through [on] in the direction of the unit vector [out]. */
private class HalfPlane(
    val on: Point,
    val out: Point,
) : Extent {
    override fun depth(point: Point): Double = (point.x.toDouble() - on.x) * out.x + (point.y.toDouble() - on.y) * out.y

    companion object {
        /** What lies past the side of the convex [frame] after corner [index], whichever way round its corners run. */
        fun outside(
            frame: List<Point>,
            index: Int,
        ): HalfPlane {
            val from = frame[index]
            val along = frame[(index + 1) % frame.size] - from
            val out = Point(along.y, -along.x) * (1f / hypot(along.x, along.y))
            val opposite = frame[(index + 2) % frame.size] - from
            return HalfPlane(from, if (out.x * opposite.x + out.y * opposite.y > 0f) out * -1f else out)
        }
    }
}

/** An ellipse by its [centre], the unit vector [axis] along its width and its half sizes [a] and [b]. */
private class Oval(
    val centre: Point,
    val axis: Point,
    val a: Double,
    val b: Double,
) : Extent {
    override fun depth(point: Point): Double {
        val x = (point.x.toDouble() - centre.x) * axis.x + (point.y.toDouble() - centre.y) * axis.y
        val y = (point.y.toDouble() - centre.y) * axis.x - (point.x.toDouble() - centre.x) * axis.y
        // The edge is no nearer than this, since the shorter half size is the steepest way down to it
        return (1.0 - hypot(x / a, y / b)) * min(a, b)
    }
}

private fun RegionPrimitive.extent(toFrame: (Point) -> Point): Extent =
    if (this is RegionPrimitive.Ellipse) {
        val centre = toFrame(center)
        Oval(centre, toFrame(center + Point(1f, 0f).turned(rotationDegrees)) - centre, width / 2.0, height / 2.0)
    } else {
        Outline(outline().map(toFrame))
    }

/** Pieces that together cover what the path does, which the [ruler] drew or a finger. */
private fun StrokePath.extents(
    ruler: Boolean,
    toFrame: (Point) -> Point,
): List<Extent> =
    when {
        points.isEmpty() -> {
            emptyList()
        }

        ruler && caps == EndCaps.Flat && points.first() != points.last() -> {
            listOf(Outline(segmentCorners(points.first(), points.last(), width).map(toFrame)))
        }

        sweepsSquare(ruler) -> {
            sweep().map { Outline(it.corners().map(toFrame)) }
        }

        else -> {
            val line = points.map(toFrame)
            // Each piece starts at the point the one before ended at
            (0..maxOf(0, line.lastIndex - 1) step PIECE).map { Line(line.subList(it, minOf(it + PIECE + 1, line.size)), width / 2.0) }
        }
    }

/** One piece of a path or an area. */
private class Piece(
    val extent: Extent,
    val erases: Boolean,
)

private fun StrokePath.pieces(
    ruler: Boolean,
    toFrame: (Point) -> Point,
): List<Piece> = extents(ruler, toFrame).map { Piece(it, erases) }

/**
 * A square cell with what still has to be decided in it: whether it is [covered] up to here, and the [pieces] left to
 * apply. What counts lies inside one extent of every list in [within]. [middleCovered] is known already, and stands for
 * the whole of the smallest cells.
 */
private class Cell(
    val centre: Point,
    val half: Float,
    val covered: Boolean,
    val pieces: List<Piece>,
    val within: List<List<Extent>>,
    val middleCovered: Boolean,
) {
    val rect: Rect get() = Rect(centre.x, centre.y, centre.x, centre.y).inflate(half)
    val decided: Boolean get() = pieces.isEmpty() && within.isEmpty()

    fun split(): List<Cell?> {
        val h = half / 2f
        return listOf(Point(-h, -h), Point(h, -h), Point(-h, h), Point(h, h)).map { cellOf(centre + it, h, covered, pieces, within) }
    }
}

/** The cell with the pieces that cover it whole or miss it worked in, or null when nothing in it can be covered. */
private fun cellOf(
    centre: Point,
    half: Float,
    covered: Boolean,
    pieces: List<Piece>,
    within: List<List<Extent>>,
): Cell? {
    val reach = half * DIAGONAL
    var middleWithin = true
    val open = mutableListOf<List<Extent>>()
    for (extents in within) {
        val depths = extents.map { it.depth(centre) }
        if (depths.none { it > -reach }) return null
        if (depths.none { it >= reach }) open += extents.filterIndexed { index, _ -> depths[index] > -reach }
        if (depths.none { it >= 0 }) middleWithin = false
    }
    var known = covered
    var middle = covered
    val undecided = mutableListOf<Piece>()
    for (piece in pieces) {
        val depth = piece.extent.depth(centre)
        if (depth >= 0) middle = !piece.erases
        when {
            depth >= reach -> {
                known = !piece.erases
                undecided.clear()
            }

            depth > -reach && (undecided.isNotEmpty() || known == piece.erases) -> {
                undecided += piece
            }
        }
    }
    return if (!known && undecided.isEmpty()) null else Cell(centre, half, known, undecided, open, middle && middleWithin)
}

internal class Remains(
    part: MergedPart,
    toFrame: (Point) -> Point = { it },
) {
    private val bounds = part.shape.bounds()
    private val pieces =
        when (val shape = part.shape) {
            is LayerShape.Stroke -> shape.paths.flatMap { it.pieces(shape.ruler, toFrame) }
            is LayerShape.Region -> shape.parts.map { Piece(it.primitive.extent(toFrame), it.op == CombineOp.Subtract) }
        } + part.erases.flatMap { it.pieces(ruler = false, toFrame) }

    /** Whether something is left within [slop] of [point]. */
    fun isAnyNear(
        point: Point,
        slop: Float,
    ): Boolean = isAnyIn(Rect(point.x, point.y, point.x, point.y).inflate(slop), listOf(listOf(Line(listOf(point), slop.toDouble()))))

    /** Whether something is left in [area] and inside one of each list in [within]. */
    fun isAnyIn(
        area: Rect,
        within: List<List<Extent>>,
    ): Boolean {
        val box = bounds?.common(area) ?: return false
        val cells = ArrayDeque(listOfNotNull(root(box, within)))
        var visited = 0
        while (cells.isNotEmpty()) {
            val cell = cells.removeLast()
            if (cell.decided || cell.middleCovered || ++visited > MAX_CELLS) return true
            if (cell.half * 2 > MIN_CELL) cells += cell.split().filterNotNull()
        }
        return false
    }

    /** The box round what is left. [painted] holds all of it. */
    fun box(painted: Rect): Rect? {
        val cells = ArrayDeque(listOfNotNull(root(painted, emptyList())))
        var box: Rect? = null
        var visited = 0
        while (cells.isNotEmpty()) {
            // Largest first, so the big whole cells soon hold most of the small ones
            val cell = cells.removeFirst()
            val rect = cell.rect.common(painted) ?: continue
            if (box != null && rect in box) continue
            val whole = cell.decided || ++visited > MAX_CELLS
            if (whole || cell.middleCovered) {
                val found = if (whole) rect else Rect(cell.centre.x, cell.centre.y, cell.centre.x, cell.centre.y)
                box = box?.union(found) ?: found
            }
            if (!whole && cell.half * 2 > MIN_CELL) cells += cell.split().filterNotNull()
        }
        return box
    }

    private fun root(
        box: Rect,
        within: List<List<Extent>>,
    ): Cell? = cellOf(box.center, max(max(box.width, box.height), MIN_CELL) / 2f, covered = false, pieces, within)
}

/** The part two rectangles share, or null when they do not touch. */
private fun Rect.common(other: Rect): Rect? =
    Rect(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
        .takeIf { it.left <= it.right && it.top <= it.bottom }

private operator fun Rect.contains(other: Rect): Boolean =
    other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

/** The side of the smallest cell, in source pixels. A thinner line of leftovers may count as gone. */
private const val MIN_CELL = 0.25f
private const val MAX_CELLS = 4096

/** Segments of a line measured together. */
private const val PIECE = 8
private val DIAGONAL = sqrt(2.0)
