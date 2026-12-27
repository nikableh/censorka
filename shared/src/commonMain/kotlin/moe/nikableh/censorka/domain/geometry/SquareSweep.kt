package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.sqrt

/**
 * [squareSweep] of this path. Flat caps draw a stroke as a square stamp slid along its points, with the square's sides
 * turned [StrokePath.stampDegrees] from the source axes and its side the stroke's width, so the ends are whole squares
 * and a tap is one square. A stretched brush sweeps before the stretch, and its polygons are stretched. The polygons are
 * shared, so nothing may write to them.
 */
fun StrokePath.sweep(): List<FloatArray> = swept

internal fun StrokePath.sweepAlong(): List<FloatArray> {
    val swept = plain.let { squareSweep(it.points, width, stampDegrees = stampDegrees) }
    if (stretch == null) return swept
    return swept.map { polygon -> polygon.mapped(stretch::map) }
}

private fun FloatArray.mapped(map: (Point) -> Point): FloatArray {
    val mapped = FloatArray(size)
    for (i in indices step 2) {
        val at = map(Point(this[i], this[i + 1]))
        mapped[i] = at.x
        mapped[i + 1] = at.y
    }
    return mapped
}

/**
 * How far the outline of a flat freehand stroke may reach past its squares to fill the steps finger jitter leaves in
 * them. A finger wobbles by a few screen pixels and the brush width is set on screen, so both scale with the zoom.
 */
internal fun jitterTolerance(width: Float): Float = maxOf(1f, width / 10f)

/**
 * The area a square [width] wide covers as it slides along [points], with the steps of finger jitter filled, as
 * polygons whose union is that area. [grow] moves every side out by that many pixels, as a hit slop does.
 *
 * The points split into runs that keep going one way in x and in y, where turning back by less than
 * [jitterTolerance] does not count as a turn. A run's polygon follows the corners of the squares that lead across it,
 * each pushed out to the furthest the run reached before and after it, and then cuts across the dents a wobble
 * leaves, up to the tolerance deep. So it covers every square along the run and reaches at most twice the tolerance past them, only where
 * the run wobbled. All polygons wind clockwise on screen, so one nonzero fill of all of them is their union.
 *
 * A square turned [stampDegrees] sweeps the points turned back by that much about the first, and its polygons turn
 * forward again.
 */
fun squareSweep(
    points: List<Point>,
    width: Float,
    grow: Float = 0f,
    stampDegrees: Float = 0f,
): List<FloatArray> {
    if (points.isEmpty()) return emptyList()
    val tolerance = jitterTolerance(width)
    if (stampDegrees == 0f) return runs(points, tolerance).map { it.outline(width / 2f + grow, tolerance) }
    val pivot = points.first()
    val upright = points.map { it.turnedAbout(pivot, -stampDegrees) }
    return runs(upright, tolerance).map { polygon ->
        polygon.outline(width / 2f + grow, tolerance).mapped { it.turnedAbout(pivot, stampDegrees) }
    }
}

/** True when [point] lies in the area [squareSweep] gives for these arguments. */
fun squareSweepCovers(
    points: List<Point>,
    width: Float,
    point: Point,
    grow: Float = 0f,
    stampDegrees: Float = 0f,
): Boolean = squareSweep(points, width, grow, stampDegrees).any { windingNumber(it.corners(), point) != 0 }

internal fun FloatArray.corners(): List<Point> = (indices step 2).map { Point(this[it], this[it + 1]) }

/** Points that go the way [signX] and [signY] say, give or take the tolerance. */
private class Run(
    val points: List<Point>,
    val signX: Int,
    val signY: Int,
)

/** One axis of a run: which way it goes once it has moved more than the tolerance, and how far it got each way. */
private class Axis(
    private val tolerance: Float,
    start: Float,
    at: Int,
) {
    var sign = 0
        private set
    private var low = start
    private var high = start
    private var lowAt = at
    private var highAt = at

    /** The point where the run got furthest the way it goes. */
    val furthest: Int get() = if (sign < 0) lowAt else highAt

    fun turnsBack(value: Float): Boolean =
        when (sign) {
            1 -> high - value > tolerance
            -1 -> value - low > tolerance
            else -> false
        }

    fun add(
        value: Float,
        at: Int,
    ) {
        if (value <= low) {
            low = value
            lowAt = at
        }
        if (value >= high) {
            high = value
            highAt = at
        }
        if (sign == 0 && high - low > tolerance) sign = if (value == high) 1 else -1
    }
}

/**
 * A run ends where it got furthest the way it then turned back, as the stroke turned there, and the next run starts
 * at that point. So a turn has the corner a turn without jitter has, and the steps back after it go to the next run.
 */
private fun runs(
    points: List<Point>,
    tolerance: Float,
): List<Run> {
    val distinct = points.filterIndexed { i, point -> i == 0 || point != points[i - 1] }
    val runs = mutableListOf<Run>()
    var start = 0
    var x = Axis(tolerance, distinct[0].x, 0)
    var y = Axis(tolerance, distinct[0].y, 0)
    var i = 1
    while (i < distinct.size) {
        val point = distinct[i]
        val turns = listOfNotNull(x.furthest.takeIf { x.turnsBack(point.x) }, y.furthest.takeIf { y.turnsBack(point.y) })
        if (turns.isEmpty()) {
            x.add(point.x, i)
            y.add(point.y, i)
            i++
            continue
        }
        val end = turns.min().takeIf { it > start } ?: (i - 1)
        runs += Run(distinct.subList(start, end + 1), x.sign, y.sign)
        start = end
        x = Axis(tolerance, distinct[start].x, start)
        y = Axis(tolerance, distinct[start].y, start)
        i = start + 1
    }
    runs += Run(distinct.subList(start, distinct.size), x.sign, y.sign)
    return runs
}

/**
 * Seen with both signs positive, the outline runs along the top right corners and back along the bottom left ones.
 * The top right ones take the furthest right the run got so far and the highest it gets from there on, and the bottom
 * left ones the other way round, so a step back within the tolerance pushes the outline out instead of cutting in.
 */
private fun Run.outline(
    half: Float,
    tolerance: Float,
): FloatArray {
    val sx = if (signX < 0) -1f else 1f
    val sy = if (signY < 0) -1f else 1f
    val u = FloatArray(points.size) { points[it].x * sx }
    val v = FloatArray(points.size) { points[it].y * sy }
    val outerU = u.copyOf().also { for (i in 1 until it.size) it[i] = maxOf(it[i], it[i - 1]) }
    val outerV = v.copyOf().also { for (i in it.size - 2 downTo 0) it[i] = minOf(it[i], it[i + 1]) }
    val innerU = u.copyOf().also { for (i in it.size - 2 downTo 0) it[i] = minOf(it[i], it[i + 1]) }
    val innerV = v.copyOf().also { for (i in 1 until it.size) it[i] = maxOf(it[i], it[i - 1]) }
    val outer = cutDents(outerU, outerV, 1f, tolerance)
    val inner = cutDents(innerU, innerV, -1f, tolerance)
    val outline = FloatArray((outer.size + inner.size + 2) * 2)
    var at = 0

    fun corner(
        cu: Float,
        cv: Float,
    ) {
        outline[at++] = cu * sx
        outline[at++] = cv * sy
    }
    corner(innerU[0] - half, outerV[0] - half)
    for (i in outer) corner(outerU[i] + half, outerV[i] - half)
    corner(outerU.last() + half, innerV.last() + half)
    for (i in inner.reversed()) corner(innerU[i] - half, innerV[i] + half)
    // A mirror in one axis turns the outline the other way round
    return if (sx * sy < 0) outline.reversedPairs() else outline
}

/**
 * The corners of a chain that goes right and down to keep. A dent is the corners between two that bulge out past
 * their neighbours, and it goes when it lies within [tolerance] of the line between those two. That repeats, as a
 * corner a dent ended at can turn into a dent between the corners left. Outside is up and right for a [side] of 1 and
 * down and left for -1. Only corners inside go, so the chain moves out and covers all it covered before. A curve
 * bending in has no corner bulging out, so it stays as it is and does not turn into facets.
 */
private fun cutDents(
    u: FloatArray,
    v: FloatArray,
    side: Float,
    tolerance: Float,
): IntArray {
    var corners = u.indices.filter { i -> i == 0 || u[i] != u[i - 1] || v[i] != v[i - 1] }

    // How far inside the line from a to c the corner b lies, negative when it lies outside
    fun depth(
        a: Int,
        b: Int,
        c: Int,
    ): Float {
        val du = u[c] - u[a]
        val dv = v[c] - v[a]
        return -side * ((u[b] - u[a]) * dv - (v[b] - v[a]) * du) / sqrt(du * du + dv * dv)
    }
    repeat(MAX_DENT_PASSES) {
        val bulges =
            corners.indices.filter { k ->
                k == 0 || k == corners.lastIndex || depth(corners[k - 1], corners[k], corners[k + 1]) <= 0f
            }
        val kept = mutableListOf<Int>()
        for ((from, to) in bulges.zipWithNext()) {
            kept += corners[from]
            val dent = corners.subList(from + 1, to)
            // With no corner bulging out between its ends, the whole chain bends in and is no wobble
            val whole = from == 0 && to == corners.lastIndex
            if (whole || dent.any { depth(corners[from], it, corners[to]) > tolerance }) kept += dent
        }
        kept += corners.last()
        if (kept.size == corners.size) return kept.toIntArray()
        corners = kept
    }
    return corners.toIntArray()
}

/** Each pass cuts a dent within a dent, and a few cover the wobble of a finger. */
private const val MAX_DENT_PASSES = 8

/**
 * True when the square of side twice [reach] centred on [point] meets the path through [points], the exact area a
 * square slid along the points covers, before [squareSweep] fills the jitter.
 */
internal fun squareSweepReaches(
    points: List<Point>,
    reach: Float,
    point: Point,
): Boolean {
    if (points.isEmpty()) return false
    if (points.size == 1) return within(points[0].x - point.x, reach) && within(points[0].y - point.y, reach)
    return points.zipWithNext().any { (a, b) -> segmentMeetsSquare(a, b, point, reach.toDouble()) }
}

private fun FloatArray.reversedPairs(): FloatArray {
    val reversed = FloatArray(size)
    for (i in 0 until size / 2) {
        reversed[i * 2] = this[size - 2 - i * 2]
        reversed[i * 2 + 1] = this[size - 1 - i * 2]
    }
    return reversed
}

private fun within(
    offset: Float,
    reach: Float,
): Boolean = offset in -reach..reach

/** Clips the segment to the square's slab in x, then in y, and checks that some of it is left. */
private fun segmentMeetsSquare(
    a: Point,
    b: Point,
    centre: Point,
    reach: Double,
): Boolean {
    val inX = slab(a.x.toDouble(), b.x.toDouble(), centre.x - reach, centre.x + reach) ?: return false
    val inY = slab(a.y.toDouble(), b.y.toDouble(), centre.y - reach, centre.y + reach) ?: return false
    return maxOf(inX.start, inY.start) <= minOf(inX.endInclusive, inY.endInclusive)
}

/** The part of 0..1 where start + t × (end - start) lies in low..high, or null when there is none. */
private fun slab(
    start: Double,
    end: Double,
    low: Double,
    high: Double,
): ClosedFloatingPointRange<Double>? {
    val delta = end - start
    if (delta == 0.0) return if (start in low..high) 0.0..1.0 else null
    val t1 = (low - start) / delta
    val t2 = (high - start) / delta
    val from = maxOf(0.0, minOf(t1, t2))
    val until = minOf(1.0, maxOf(t1, t2))
    return if (from <= until) from..until else null
}
