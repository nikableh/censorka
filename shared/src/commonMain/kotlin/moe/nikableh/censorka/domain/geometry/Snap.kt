package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import kotlin.math.abs

/** How far a feature reaches for a target, in dp on screen. Divide by the view scale for image pixels. */
const val SNAP_DISTANCE_DP: Float = 8f

/** A line segment in source pixels. */
data class Segment(
    val start: Point,
    val end: Point,
)

/**
 * One feature another layer offers to snap to. For x it is the vertical line x = [position], and the feature runs from
 * y = [from] to y = [to]. For y the axes swap. A stroke end is a feature with [from] equal to [to].
 */
data class SnapLine(
    val position: Float,
    val from: Float,
    val to: Float,
)

data class SnapTargets(
    val x: List<SnapLine>,
    val y: List<SnapLine>,
) {
    companion object {
        val None: SnapTargets = SnapTargets(emptyList(), emptyList())
    }
}

/** [snapped] is true when either axis snapped, which the app turns into a haptic tick. */
data class PointSnap(
    val point: Point,
    val guides: List<Segment>,
    val snapped: Boolean,
)

data class BoxSnap(
    val box: Rect,
    val guides: List<Segment>,
    val snapped: Boolean,
)

enum class BoxEdge {
    Left,
    Top,
    Right,
    Bottom,
}

/**
 * The bounding box edges of every visible layer except [exclude], plus the end points of visible strokes. A stroke
 * still being drawn has no id yet, so [exclude] may be null.
 */
fun snapTargets(
    document: Document,
    exclude: LayerId?,
): SnapTargets {
    val x = mutableListOf<SnapLine>()
    val y = mutableListOf<SnapLine>()
    for (layer in document.layers) {
        if (layer.hidden || layer.id == exclude) continue
        layer.bounds()?.let { box ->
            x += SnapLine(box.left, box.top, box.bottom)
            x += SnapLine(box.right, box.top, box.bottom)
            y += SnapLine(box.top, box.left, box.right)
            y += SnapLine(box.bottom, box.left, box.right)
        }
        val shape = layer.shape
        if (shape is LayerShape.Stroke && shape.points.isNotEmpty()) {
            for (end in listOf(shape.points.first(), shape.points.last()).distinct()) {
                x += SnapLine(end.x, end.y, end.y)
                y += SnapLine(end.y, end.x, end.x)
            }
        }
    }
    return SnapTargets(x, y)
}

/** Snaps a moving point, like the end of a stroke being drawn. x and y snap independently to the nearest target. */
fun snapPoint(
    point: Point,
    targets: SnapTargets,
    tolerance: Float,
): PointSnap {
    val dx = nearestDelta(listOf(point.x), targets.x, tolerance)
    val dy = nearestDelta(listOf(point.y), targets.y, tolerance)
    val snapped = Point(point.x + (dx ?: 0f), point.y + (dy ?: 0f))
    val guides =
        (if (dx != null) xGuides(listOf(snapped.x), snapped.y, snapped.y, targets) else emptyList()) +
            (if (dy != null) yGuides(listOf(snapped.y), snapped.x, snapped.x, targets) else emptyList())
    return PointSnap(snapped, guides, dx != null || dy != null)
}

/**
 * Snaps a point that may only slide along the line through [origin] in [direction], like the end of a stroke locked
 * to the ruler. It moves to the nearest place on that line where its x or y meets a target, at most [tolerance] away.
 * [direction] must have length 1.
 */
fun snapAlongLine(
    origin: Point,
    point: Point,
    direction: Point,
    targets: SnapTargets,
    tolerance: Float,
): PointSnap {
    val along = (point.x.toDouble() - origin.x) * direction.x + (point.y.toDouble() - origin.y) * direction.y
    var best: Point? = null
    var bestShift = Double.MAX_VALUE

    fun consider(
        lines: List<SnapLine>,
        axis: Double,
        start: Double,
        onLine: (Float, Double) -> Point,
    ) {
        if (abs(axis) < PARALLEL_EPSILON) return
        for (line in lines) {
            val t = (line.position - start) / axis
            val shift = abs(t - along)
            if (shift <= tolerance && shift < bestShift) {
                bestShift = shift
                best = onLine(line.position, t)
            }
        }
    }
    consider(targets.x, direction.x.toDouble(), origin.x.toDouble()) { x, t -> Point(x, (origin.y + t * direction.y).toFloat()) }
    consider(targets.y, direction.y.toDouble(), origin.y.toDouble()) { y, t -> Point((origin.x + t * direction.x).toFloat(), y) }
    val snapped = best ?: return PointSnap(point, emptyList(), false)
    val guides = xGuides(listOf(snapped.x), snapped.y, snapped.y, targets) + yGuides(listOf(snapped.y), snapped.x, snapped.x, targets)
    return PointSnap(snapped, guides, true)
}

/** Snaps a box that moves as a whole. Either vertical edge may snap in x, and either horizontal edge in y. */
fun snapMove(
    box: Rect,
    targets: SnapTargets,
    tolerance: Float,
): BoxSnap {
    val dx = nearestDelta(listOf(box.left, box.right), targets.x, tolerance)
    val dy = nearestDelta(listOf(box.top, box.bottom), targets.y, tolerance)
    val moved = box.translate(Point(dx ?: 0f, dy ?: 0f))
    val guides =
        (if (dx != null) xGuides(listOf(moved.left, moved.right), moved.top, moved.bottom, targets) else emptyList()) +
            (if (dy != null) yGuides(listOf(moved.top, moved.bottom), moved.left, moved.right, targets) else emptyList())
    return BoxSnap(moved, guides, dx != null || dy != null)
}

/**
 * Snaps the [moving] edges of a box being resized. Each edge snaps on its own, and an edge never snaps to a place that
 * would leave the box narrower than [MIN_LAYER_SIZE].
 */
fun snapResize(
    box: Rect,
    moving: Set<BoxEdge>,
    targets: SnapTargets,
    tolerance: Float,
): BoxSnap {
    fun snapEdge(
        edge: BoxEdge,
        value: Float,
        lines: List<SnapLine>,
        allowed: (Float) -> Boolean,
    ): Float? = if (edge in moving) nearestDelta(listOf(value), lines.filter { allowed(it.position) }, tolerance) else null

    var left = snapEdge(BoxEdge.Left, box.left, targets.x) { it <= box.right - MIN_LAYER_SIZE }
    var right = snapEdge(BoxEdge.Right, box.right, targets.x) { it >= box.left + MIN_LAYER_SIZE }
    var top = snapEdge(BoxEdge.Top, box.top, targets.y) { it <= box.bottom - MIN_LAYER_SIZE }
    var bottom = snapEdge(BoxEdge.Bottom, box.bottom, targets.y) { it >= box.top + MIN_LAYER_SIZE }
    // Two opposite edges may each pass the check alone and still cross each other
    if (box.right + (right ?: 0f) - box.left - (left ?: 0f) < MIN_LAYER_SIZE) {
        left = null
        right = null
    }
    if (box.bottom + (bottom ?: 0f) - box.top - (top ?: 0f) < MIN_LAYER_SIZE) {
        top = null
        bottom = null
    }
    val result = Rect(box.left + (left ?: 0f), box.top + (top ?: 0f), box.right + (right ?: 0f), box.bottom + (bottom ?: 0f))
    val xs = listOfNotNull(left?.let { result.left }, right?.let { result.right })
    val ys = listOfNotNull(top?.let { result.top }, bottom?.let { result.bottom })
    val guides = xGuides(xs, result.top, result.bottom, targets) + yGuides(ys, result.left, result.right, targets)
    return BoxSnap(result, guides, left != null || right != null || top != null || bottom != null)
}

/** The smallest shift that puts one of [features] on a target line, if one is within [tolerance]. */
private fun nearestDelta(
    features: List<Float>,
    lines: List<SnapLine>,
    tolerance: Float,
): Float? {
    var best: Float? = null
    for (feature in features) {
        for (line in lines) {
            val delta = line.position - feature
            if (abs(delta) <= tolerance && (best == null || abs(delta) < abs(best))) best = delta
        }
    }
    return best
}

private fun xGuides(
    xs: List<Float>,
    top: Float,
    bottom: Float,
    targets: SnapTargets,
): List<Segment> =
    alignedLines(xs, targets.x).map { line ->
        Segment(Point(line.position, minOf(top, line.from)), Point(line.position, maxOf(bottom, line.to)))
    }

private fun yGuides(
    ys: List<Float>,
    left: Float,
    right: Float,
    targets: SnapTargets,
): List<Segment> =
    alignedLines(ys, targets.y).map { line ->
        Segment(Point(minOf(left, line.from), line.position), Point(maxOf(right, line.to), line.position))
    }

private fun alignedLines(
    features: List<Float>,
    lines: List<SnapLine>,
): List<SnapLine> = lines.filter { line -> features.any { abs(it - line.position) <= ALIGNED_EPSILON } }

private const val ALIGNED_EPSILON: Float = 1e-3f

// A line this close to parallel with a target would need a huge slide to meet it
private const val PARALLEL_EPSILON: Double = 1e-6
