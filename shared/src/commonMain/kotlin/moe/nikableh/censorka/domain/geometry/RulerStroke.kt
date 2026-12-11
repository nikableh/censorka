package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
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
 * on the ruler's line through that start, so sideways movement is dropped. With [targets], the start snaps to layer
 * edges and ends, and the end slides along the line onto one, frame 18. [tolerance] is in image pixels.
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
    val start = snapPoint(points.first(), targets, tolerance)
    if (points.size == 1) return RulerStroke(listOf(start.point), start.guides, start.snapped)
    val direction = rulerDirection(rulerDegrees, imageSize, transform)
    val delta = points.last() - start.point
    val along = delta.x * direction.x + delta.y * direction.y
    val locked = start.point + direction * along
    val end = snapAlongLine(start.point, locked, direction, targets, tolerance)
    val guides = start.guides + end.guides
    val snapped = start.snapped || end.snapped
    if (end.point == start.point) return RulerStroke(listOf(start.point), guides, snapped)
    return RulerStroke(listOf(start.point, end.point), guides.distinct(), snapped)
}

private const val DIRECTION_REACH: Double = 1000.0
