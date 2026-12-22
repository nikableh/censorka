package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The ruler angle is measured on the image as shown: after flips, quarter turns and straighten, before the view
 * rotation. Strokes are in source pixels. These functions take source points and map them through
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

private const val DIRECTION_REACH: Double = 1000.0
