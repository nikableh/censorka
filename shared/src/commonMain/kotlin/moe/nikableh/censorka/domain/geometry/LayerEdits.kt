package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.math.hypot

/** No edit leaves a width, height or stroke end segment below this many pixels. */
const val MIN_LAYER_SIZE: Float = 1f

/** Corners of a grown lasso or polygon reach at most this many times the grow amount from where they were. */
private const val MITER_LIMIT: Double = 4.0

private const val SAME_POINT: Double = 1e-4

/** Edges this close to doubling back have a normal sum too small to give the miter a direction. */
private const val SPIKE_NORMAL_SUM: Double = 1e-6

/** An offset outline closer than this to the original counts as touching it. */
private const val TOUCH_DISTANCE: Double = 1e-5

/** How many times an offset that fails the containment check is halved before the outline is left as it was. */
private const val OFFSET_TRIES: Int = 8

fun nudge(
    layer: Layer,
    dx: Float,
    dy: Float,
): Layer {
    val shape = layer.shape.translated(Point(dx, dy))
    return if (shape.isFinite()) layer.copy(shape = shape) else layer
}

fun LayerShape.translated(delta: Point): LayerShape =
    when (this) {
        is LayerShape.Stroke -> copy(points = points.map { it + delta })
        is LayerShape.Region -> copy(parts = parts.map { it.copy(primitive = it.primitive.translated(delta)) })
    }

fun RegionPrimitive.translated(delta: Point): RegionPrimitive =
    when (this) {
        is RegionPrimitive.Rectangle -> copy(center = center + delta)
        is RegionPrimitive.Ellipse -> copy(center = center + delta)
        is RegionPrimitive.Lasso -> copy(points = points.map { it + delta })
        is RegionPrimitive.Polygon -> copy(points = points.map { it + delta })
    }

/**
 * Moves every edge outward by [amount] pixels, or inward when it is negative. Subtract parts of a region shrink while
 * the region grows, so the holes move outward with the rest. A grow never uncovers a pixel the layer covered and a
 * shrink never covers one it did not, so an outline that cannot move the full amount safely moves less or stays put.
 */
fun growShrink(
    layer: Layer,
    amount: Float,
): Layer = layer.copy(shape = layer.shape.grown(amount))

fun LayerShape.grown(amount: Float): LayerShape {
    if (!amount.isFinite()) return this
    return when (this) {
        is LayerShape.Stroke -> {
            grownStroke(this, amount)
        }

        is LayerShape.Region -> {
            copy(parts = parts.map { it.copy(primitive = it.primitive.grown(if (it.op == CombineOp.Add) amount else -amount)) })
        }
    }
}

fun RegionPrimitive.grown(amount: Float): RegionPrimitive {
    if (!amount.isFinite()) return this
    return when (this) {
        is RegionPrimitive.Rectangle -> copy(width = grownSize(width, amount), height = grownSize(height, amount))
        is RegionPrimitive.Ellipse -> copy(width = grownSize(width, amount), height = grownSize(height, amount))
        is RegionPrimitive.Lasso -> copy(points = offsetOutline(points, amount))
        is RegionPrimitive.Polygon -> copy(points = offsetOutline(points, amount))
    }
}

/** Leaves anything that is not a stroke as it is. */
fun setStrokeWidth(
    layer: Layer,
    width: Float,
): Layer {
    val shape = layer.shape as? LayerShape.Stroke ?: return layer
    return layer.copy(shape = shape.copy(width = width.coerceAtLeast(MIN_LAYER_SIZE)))
}

/**
 * Moves the start or end of [stroke] along its end tangent to the projection of [newEnd] onto it. The end segment
 * stays at least [MIN_LAYER_SIZE] long. A stroke with no two distinct points has no tangent and comes back unchanged.
 */
fun extendStrokeEnd(
    stroke: LayerShape.Stroke,
    atStart: Boolean,
    newEnd: Point,
): LayerShape.Stroke {
    val end = strokeEnd(stroke.points, atStart) ?: return stroke
    val along = ((newEnd.x - end.neighbour.x) * end.ux + (newEnd.y - end.neighbour.y) * end.uy).coerceAtLeast(MIN_LAYER_SIZE.toDouble())
    val moved = end.neighbour.offset(end.ux, end.uy, along)
    return if (moved.isFinite) stroke.copy(points = end.replace(stroke.points, moved)) else stroke
}

private fun grownSize(
    size: Float,
    amount: Float,
): Float {
    val grown = (size + 2 * amount).coerceAtLeast(minOf(size, MIN_LAYER_SIZE))
    return if (grown.isFinite()) grown else size
}

/**
 * Width changes by twice [amount] and each end moves by [amount] along its end direction. A shrinking end stops while
 * its end segment is still [MIN_LAYER_SIZE] long, counting both ends of a two point stroke.
 */
private fun grownStroke(
    stroke: LayerShape.Stroke,
    amount: Float,
): LayerShape.Stroke {
    var points = stroke.points
    // Both ends are measured on the original points, so the second end does not see the first one's shrink
    for (end in listOfNotNull(strokeEnd(stroke.points, atStart = true), strokeEnd(stroke.points, atStart = false))) {
        val shift = if (amount >= 0) amount.toDouble() else maxOf(amount.toDouble(), -maxOf(0.0, (end.length - MIN_LAYER_SIZE) / 2))
        points = end.replace(points, end.tip.offset(end.ux, end.uy, shift))
    }
    if (points.any { !it.isFinite }) return stroke
    return stroke.copy(points = points, width = grownSize(stroke.width, amount))
}

/**
 * One end of a stroke. Points at the very end that sit on [tip] form a run that moves together. [neighbour]
 * is the first point past that run and (ux, uy) points from it to the end.
 */
private class StrokeEnd(
    val run: IntRange,
    val tip: Point,
    val neighbour: Point,
    val ux: Double,
    val uy: Double,
    val length: Double,
) {
    fun replace(
        points: List<Point>,
        point: Point,
    ): List<Point> = points.mapIndexed { index, old -> if (index in run) point else old }
}

private fun strokeEnd(
    points: List<Point>,
    atStart: Boolean,
): StrokeEnd? {
    if (points.size < 2) return null
    val order = if (atStart) points.indices else points.indices.reversed()
    val tip = points[order.first]
    val neighbourIndex = order.firstOrNull { distance(points[it], tip) > SAME_POINT } ?: return null
    val neighbour = points[neighbourIndex]
    val length = distance(tip, neighbour)
    val run = if (atStart) 0 until neighbourIndex else (neighbourIndex + 1)..points.lastIndex
    return StrokeEnd(run, tip, neighbour, (tip.x - neighbour.x) / length, (tip.y - neighbour.y) / length, length)
}

/**
 * Offsets each vertex along the miter of its two edge normals, which keeps every edge [amount] from where it was.
 * Duplicate points move with their twin. Outward is taken from the net signed area, which is wrong for a figure eight
 * lobe and lets a concave neck pinch, so the shift is halved until [keepsContainment] accepts the result.
 */
private fun offsetOutline(
    points: List<Point>,
    amount: Float,
): List<Point> {
    if (points.size < 3 || amount == 0f) return points
    val area = doubleSignedArea(points)
    if (area == 0.0 || !area.isFinite()) return points
    val outward = if (area > 0) 1.0 else -1.0
    val miters =
        points.indices.map { i ->
            val previous = distinctNeighbour(points, i, -1) ?: return points
            val next = distinctNeighbour(points, i, 1) ?: return points
            val (n1x, n1y) = edgeNormal(previous, points[i], outward)
            val (n2x, n2y) = edgeNormal(points[i], next, outward)
            miter(n1x, n1y, n2x, n2y, points[i].x - previous.x.toDouble(), points[i].y - previous.y.toDouble())
        }
    var shift = maxOf(amount.toDouble(), -shrinkLimit(points, miters))
    repeat(OFFSET_TRIES) {
        if (shift == 0.0) return points
        val moved = points.indices.map { i -> points[i].offset(miters[i].first, miters[i].second, shift) }
        if (keepsContainment(points, moved, grow = amount > 0)) return moved
        shift /= 2
    }
    return points
}

/**
 * Whether the nonzero fill of [moved] contains the fill of [original] when [grow], or lies inside it otherwise. Both
 * are connected closed curves, so once they keep apart each lies in a single face of the other. A bounded face of a
 * closed curve has no holes, so a curve inside one winds zero times around everything outside it. A grown outline
 * therefore holds [original] when it winds around a point of it and sits in its outer face, and a shrunk one lies
 * inside when it sits in a filled face.
 */
private fun keepsContainment(
    original: List<Point>,
    moved: List<Point>,
    grow: Boolean,
): Boolean {
    if (moved.any { !it.isFinite } || !outlinesApart(original, moved)) return false
    val movedInFilledFace = windingNumber(original, moved[0]) != 0
    return if (grow) !movedInFilledFace && windingNumber(moved, original[0]) != 0 else movedInFilledFace
}

private fun outlinesApart(
    a: List<Point>,
    b: List<Point>,
): Boolean {
    for (i in a.indices) {
        val a0 = a[i]
        val a1 = a[(i + 1) % a.size]
        val left = minOf(a0.x, a1.x) - TOUCH_DISTANCE
        val right = maxOf(a0.x, a1.x) + TOUCH_DISTANCE
        val top = minOf(a0.y, a1.y) - TOUCH_DISTANCE
        val bottom = maxOf(a0.y, a1.y) + TOUCH_DISTANCE
        for (j in b.indices) {
            val b0 = b[j]
            val b1 = b[(j + 1) % b.size]
            if (maxOf(b0.x, b1.x) < left || minOf(b0.x, b1.x) > right || maxOf(b0.y, b1.y) < top || minOf(b0.y, b1.y) > bottom) {
                continue
            }
            if (segmentsTouch(a0, a1, b0, b1)) return false
        }
    }
    return true
}

private fun segmentsTouch(
    a0: Point,
    a1: Point,
    b0: Point,
    b1: Point,
): Boolean {
    val d1 = cross(a0, a1, b0)
    val d2 = cross(a0, a1, b1)
    val d3 = cross(b0, b1, a0)
    val d4 = cross(b0, b1, a1)
    val properCrossing = ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    return properCrossing ||
        distanceToSegment(b0, a0, a1) <= TOUCH_DISTANCE ||
        distanceToSegment(b1, a0, a1) <= TOUCH_DISTANCE ||
        distanceToSegment(a0, b0, b1) <= TOUCH_DISTANCE ||
        distanceToSegment(a1, b0, b1) <= TOUCH_DISTANCE
}

private fun cross(
    origin: Point,
    a: Point,
    b: Point,
): Double = (a.x.toDouble() - origin.x) * (b.y.toDouble() - origin.y) - (a.y.toDouble() - origin.y) * (b.x.toDouble() - origin.x)

/**
 * How far an outline may shrink before it gets narrower than [MIN_LAYER_SIZE]. Each edge shortens linearly with the
 * shrink and would turn over at its own limit, so the outline stops half a pixel short of the first edge to collapse.
 * That is exact for convex outlines. A jittery freehand lasso stops at its tightest bend, which may be less than asked.
 * A concave neck can still pinch within this limit, and [keepsContainment] catches that.
 */
private fun shrinkLimit(
    points: List<Point>,
    miters: List<Pair<Double, Double>>,
): Double {
    val box = Rect.of(points)
    var limit = (minOf(box.width, box.height) - MIN_LAYER_SIZE) / 2.0
    for (i in points.indices) {
        val j = (i + 1) % points.size
        val length = distance(points[i], points[j])
        if (length <= SAME_POINT) continue
        val ux = (points[j].x - points[i].x.toDouble()) / length
        val uy = (points[j].y - points[i].y.toDouble()) / length
        val shortening = (miters[j].first - miters[i].first) * ux + (miters[j].second - miters[i].second) * uy
        if (shortening > 0) limit = minOf(limit, length / shortening - MIN_LAYER_SIZE / 2.0)
    }
    return maxOf(0.0, limit)
}

/**
 * The miter vector for unit normals n1 and n2, capped at [MITER_LIMIT]. [ex], [ey] is the incoming edge. The length
 * is 2 / |n1 + n2|, the same as sqrt(2 / (1 + n1.n2)) for unit normals, but it cannot go negative under the root when
 * the normals are nearly opposite.
 */
private fun miter(
    n1x: Double,
    n1y: Double,
    n2x: Double,
    n2y: Double,
    ex: Double,
    ey: Double,
): Pair<Double, Double> {
    val sumX = n1x + n2x
    val sumY = n1y + n2y
    val sumLength = hypot(sumX, sumY)
    // A spike that doubles back has opposite normals and a sum made of rounding error, so the miter runs on along the incoming edge
    if (sumLength < SPIKE_NORMAL_SUM) {
        val length = hypot(ex, ey)
        return (ex / length * MITER_LIMIT) to (ey / length * MITER_LIMIT)
    }
    val miterLength = minOf(2.0 / sumLength, MITER_LIMIT)
    return (sumX / sumLength * miterLength) to (sumY / sumLength * miterLength)
}

/** With y down, a positive [doubleSignedArea] means the outward normal of edge (dx, dy) is (dy, -dx). */
private fun edgeNormal(
    from: Point,
    to: Point,
    outward: Double,
): Pair<Double, Double> {
    val dx = to.x.toDouble() - from.x
    val dy = to.y.toDouble() - from.y
    val length = hypot(dx, dy)
    return (outward * dy / length) to (outward * -dx / length)
}

private fun distinctNeighbour(
    points: List<Point>,
    index: Int,
    direction: Int,
): Point? {
    for (step in 1 until points.size) {
        val candidate = points[(index + direction * step).mod(points.size)]
        if (distance(candidate, points[index]) > SAME_POINT) return candidate
    }
    return null
}

private fun doubleSignedArea(points: List<Point>): Double {
    var sum = 0.0
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
    }
    return sum
}

private fun distance(
    a: Point,
    b: Point,
): Double = hypot(a.x.toDouble() - b.x, a.y.toDouble() - b.y)

private fun LayerShape.isFinite(): Boolean =
    when (this) {
        is LayerShape.Stroke -> {
            points.all { it.isFinite }
        }

        is LayerShape.Region -> {
            parts.all { part ->
                when (val primitive = part.primitive) {
                    is RegionPrimitive.Rectangle -> primitive.center.isFinite
                    is RegionPrimitive.Ellipse -> primitive.center.isFinite
                    is RegionPrimitive.Lasso -> primitive.points.all { it.isFinite }
                    is RegionPrimitive.Polygon -> primitive.points.all { it.isFinite }
                }
            }
        }
    }

private fun Point.offset(
    ux: Double,
    uy: Double,
    distance: Double,
): Point = Point((x + ux * distance).toFloat(), (y + uy * distance).toFloat())
