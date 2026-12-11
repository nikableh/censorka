package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The ruler angle is measured on the image as shown: after flips, quarter turns and straighten, before the view
 * rotation. Strokes and snap targets are in source pixels. These functions take source points and map them through
 * the image transform, so a flip mirrors the ruler's direction on the source the way the user sees it.
 */

/** Two match angle points closer than this on screen give no angle. Divide by the view scale for image pixels. */
const val MATCH_MIN_DISTANCE_DP: Float = 16f

/** The match angle minimum in source pixels at [viewScale] dp per pixel: [MATCH_MIN_DISTANCE_DP] on screen, never under [MIN_MATCH_DISTANCE]. */
fun matchMinDistance(viewScale: Float): Float {
    val onScreen = if (viewScale.isFinite() && viewScale > 0f) MATCH_MIN_DISTANCE_DP / viewScale else 0f
    return maxOf(onScreen, MIN_MATCH_DISTANCE)
}

/** The ruler angle of the line through two source points, or null when they are closer than [minDistance] pixels. */
fun matchRulerAngle(
    from: Point,
    to: Point,
    imageSize: ImageSize,
    transform: ImageTransform,
    minDistance: Float = MIN_MATCH_DISTANCE,
): Float? = matchAngle(sourceToOutput(from, imageSize, transform), sourceToOutput(to, imageSize, transform), minDistance)

/** The ruler's direction at [rulerDegrees] as a unit vector in source pixels. */
fun rulerDirection(
    rulerDegrees: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
): Point {
    val origin = sourceToOutput(Point.Zero, imageSize, transform)
    val radians = rulerDegrees * PI / 180.0
    val ahead = Point((origin.x + DIRECTION_REACH * cos(radians)).toFloat(), (origin.y - DIRECTION_REACH * sin(radians)).toFloat())
    val (x, y) = outputToSource(ahead, imageSize, transform)
    // The output frame is the source turned and mirrored, so lengths keep and normalizing only clears rounding
    val length = hypot(x, y)
    return Point(x / length, y / length)
}

/** What a stroke drawn with the ruler on becomes: its points, the snap guides to draw and whether it snapped. */
data class RulerStroke(
    val points: List<Point>,
    val guides: List<Segment>,
    val snapped: Boolean,
)

/**
 * Locks a stroke to the ruler, frame 7. The stroke starts where the finger landed and ends where the last point lands
 * on the ruler's line through that start, so sideways movement is dropped. With [targets], both ends snap to the
 * [SnapTargets.points] of other layers measured in the ruler's frame, frame 18. The start snaps along the ruler and
 * across it, each on its own. The end only slides along the line, so the bar never bends off the ruler. A guide runs
 * through the snapped point and every feature lined up with it, so on screen it tilts with the ruler. [tolerance] is
 * in image pixels.
 *
 * The app calls it on every move for the live bar, and the editor calls it again on the finished stroke, which gives
 * the same points for raw finger points and for points this already returned.
 */
fun rulerStroke(
    points: List<Point>,
    rulerDegrees: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
    targets: SnapTargets = SnapTargets.None,
    tolerance: Float = 0f,
): RulerStroke {
    if (points.isEmpty()) return RulerStroke(emptyList(), emptyList(), false)
    val axes = RulerAxes(rulerDirection(rulerDegrees, imageSize, transform))
    val features = targets.points.map { axes.coordinates(it) to it }
    val first = axes.coordinates(points.first())
    val startAlong = nearestFeature(first.along, features, tolerance) { it.along }
    val startAcross = nearestFeature(first.across, features, tolerance) { it.across }
    val startAt = RulerCoordinates(startAlong ?: first.along, startAcross ?: first.across)
    val start = points.first() + axes.shift(startAt.along - first.along, startAt.across - first.across)
    val startGuides =
        listOfNotNull(
            startAlong?.let { guide(start, startAt.along, features, axes.across) { it.along } },
            startAcross?.let { guide(start, startAt.across, features, axes.along) { it.across } },
        )
    val startSnapped = startAlong != null || startAcross != null
    if (points.size == 1) return RulerStroke(listOf(start), startGuides, startSnapped)
    val fingerAlong = axes.coordinates(points.last()).along
    // The end comes from the start and the feature alone, so the guide stays equal while the finger moves and ticks once
    val endAlong = nearestFeature(fingerAlong, features, tolerance) { it.along }
    val end = start + axes.shift((endAlong ?: fingerAlong) - startAt.along, 0.0)
    val guides = startGuides + listOfNotNull(endAlong?.let { guide(end, it, features, axes.across) { it.along } })
    val snapped = startSnapped || endAlong != null
    if (end == start) return RulerStroke(listOf(start), guides.distinct(), snapped)
    return RulerStroke(listOf(start, end), guides.distinct(), snapped)
}

/** A source point measured along the ruler's direction and across it, in source pixels from the source origin. */
private data class RulerCoordinates(
    val along: Double,
    val across: Double,
)

private class RulerAxes(
    direction: Point,
) {
    val along = direction
    val across = Point(-direction.y, direction.x)

    fun coordinates(point: Point): RulerCoordinates = RulerCoordinates(dot(point, along), dot(point, across))

    // A shift rather than a point rebuilt from coordinates, so a point that does not snap keeps its exact value
    fun shift(
        alongBy: Double,
        acrossBy: Double,
    ): Point = Point((alongBy * along.x + acrossBy * across.x).toFloat(), (alongBy * along.y + acrossBy * across.y).toFloat())
}

private fun dot(
    a: Point,
    b: Point,
): Double = a.x.toDouble() * b.x + a.y.toDouble() * b.y

/** The feature coordinate nearest [value], if one is within [tolerance]. */
private fun nearestFeature(
    value: Double,
    features: List<Pair<RulerCoordinates, Point>>,
    tolerance: Float,
    coordinate: (RulerCoordinates) -> Double,
): Double? =
    features
        .map { coordinate(it.first) }
        .filter { abs(it - value) <= tolerance }
        .minByOrNull { abs(it - value) }

/** The segment along [running] that covers [point] and every feature whose [coordinate] is [value]. */
private fun guide(
    point: Point,
    value: Double,
    features: List<Pair<RulerCoordinates, Point>>,
    running: Point,
    coordinate: (RulerCoordinates) -> Double,
): Segment {
    val lined = features.filter { abs(coordinate(it.first) - value) <= ALIGNED_EPSILON }.map { it.second } + point
    return Segment(lined.minBy { dot(it, running) }, lined.maxBy { dot(it, running) })
}

private const val ALIGNED_EPSILON: Double = 1e-3

private const val DIRECTION_REACH: Double = 1000.0
