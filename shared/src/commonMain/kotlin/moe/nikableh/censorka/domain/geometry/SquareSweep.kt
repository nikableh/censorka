package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape

/**
 * Flat caps draw a stroke as a square stamp slid along its points, with the square's sides on the source axes and its
 * side the stroke's width, so the ends are whole squares and a tap is one square. A bar the ruler drew keeps butt
 * ends across the ruler instead, a rectangle along it.
 */
fun LayerShape.Stroke.sweepsSquare(): Boolean = caps == EndCaps.Flat && !(ruler && points.size > 1)

/**
 * The area a square [width] wide covers as it slides along [points], as polygons whose union is that area. Each
 * polygon is x and y pairs for one run of points that keeps going the same way in x and in y, and all of them wind
 * clockwise on screen, so one nonzero fill of all of them is their union. A run wound the other way would cancel
 * the runs it overlaps where the stroke doubles back.
 *
 * Along such a run the swept area lies between the path moved to the square's two corners that lead across it, so a
 * run of n points takes 2n + 2 corners however close together the points are.
 */
fun squareSweep(
    points: List<Point>,
    width: Float,
): List<FloatArray> {
    if (points.isEmpty()) return emptyList()
    val half = width / 2f
    val polygons = mutableListOf<FloatArray>()
    var start = 0
    var signX = 0
    var signY = 0
    var last = 0
    for (i in 1 until points.size) {
        val dx = sign(points[i].x - points[last].x)
        val dy = sign(points[i].y - points[last].y)
        if (dx == 0 && dy == 0) continue
        if ((dx != 0 && signX != 0 && dx != signX) || (dy != 0 && signY != 0 && dy != signY)) {
            polygons += run(points, start, last, signX, signY, half)
            start = last
            signX = 0
            signY = 0
        }
        if (dx != 0) signX = dx
        if (dy != 0) signY = dy
        last = i
    }
    polygons += run(points, start, last, signX, signY, half)
    return polygons
}

/**
 * True when the square of side twice [reach] centred on [point] meets the path through [points], which is when
 * [point] lies in the area [squareSweep] gives for a width of twice [reach].
 */
fun squareSweepCovers(
    points: List<Point>,
    reach: Float,
    point: Point,
): Boolean {
    if (points.isEmpty()) return false
    if (points.size == 1) return within(points[0].x - point.x, reach) && within(points[0].y - point.y, reach)
    return points.zipWithNext().any { (a, b) -> segmentMeetsSquare(a, b, point, reach.toDouble()) }
}

/** The four corners of the square [half] out from [centre] each way. */
internal fun squareCorners(
    centre: Point,
    half: Float,
): List<Point> =
    listOf(
        Point(centre.x - half, centre.y - half),
        Point(centre.x + half, centre.y - half),
        Point(centre.x + half, centre.y + half),
        Point(centre.x - half, centre.y + half),
    )

/**
 * Points [from] to [to] go the way [signX] and [signY] say, 0 where they never move that way. Seen with both signs
 * positive, the outline runs along the top right corners and back along the bottom left ones.
 */
private fun run(
    points: List<Point>,
    from: Int,
    to: Int,
    signX: Int,
    signY: Int,
    half: Float,
): FloatArray {
    val sx = if (signX < 0) -half else half
    val sy = if (signY < 0) -half else half

    fun kept(i: Int) = i == from || points[i] != points[i - 1]
    val count = (from..to).count(::kept)
    val outline = FloatArray((count * 2 + 2) * 2)
    var at = 0

    fun corner(
        point: Point,
        x: Float,
        y: Float,
    ) {
        outline[at++] = point.x + x
        outline[at++] = point.y + y
    }
    corner(points[from], -sx, -sy)
    for (i in from..to) if (kept(i)) corner(points[i], sx, -sy)
    corner(points[to], sx, sy)
    for (i in to downTo from) if (kept(i)) corner(points[i], -sx, sy)
    // A mirror in one axis turns the outline the other way round
    return if (sx * sy < 0) outline.reversedPairs() else outline
}

private fun FloatArray.reversedPairs(): FloatArray {
    val reversed = FloatArray(size)
    for (i in 0 until size / 2) {
        reversed[i * 2] = this[size - 2 - i * 2]
        reversed[i * 2 + 1] = this[size - 1 - i * 2]
    }
    return reversed
}

private fun sign(value: Float): Int =
    when {
        value > 0f -> 1
        value < 0f -> -1
        else -> 0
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
