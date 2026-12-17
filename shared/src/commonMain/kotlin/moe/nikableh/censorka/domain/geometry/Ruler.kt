package moe.nikableh.censorka.domain.geometry

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/*
 * Ruler angles are degrees counterclockwise on screen in 0 until 360, since the ruler's ticks show which way round it
 * lies. A line read from two points has no way round, so match angle gives 0 until 180, as frame 38 labels it. The
 * functions take points in whatever x right, y down frame the angle is measured in.
 */

/** Two points closer than this, in pixels, give no angle. */
const val MIN_MATCH_DISTANCE: Float = 1f

/** [degrees] as a ruler angle in 0 until 360. */
fun normalizeRulerAngle(degrees: Float): Float = wrap(degrees, FULL_TURN)

/** The nearest multiple of [stepDegrees], normalized, so 358 snaps to 0 at a step of 15. */
fun snapRulerAngle(
    degrees: Float,
    stepDegrees: Int,
): Float {
    require(stepDegrees > 0) { "Step must be positive" }
    val steps = (degrees.toDouble() / stepDegrees).roundToLong()
    return normalizeRulerAngle((steps * stepDegrees).toFloat())
}

/** The angle of the line through two points in 0 until 180, or null when they are closer than [minDistance]. */
fun matchAngle(
    p1: Point,
    p2: Point,
    minDistance: Float = MIN_MATCH_DISTANCE,
): Float? {
    val dx = p2.x.toDouble() - p1.x
    val dy = p2.y.toDouble() - p1.y
    if (hypot(dx, dy) < minDistance) return null
    return wrap((atan2(-dy, dx) * 180.0 / PI).toFloat(), HALF_TURN)
}

/** Projects [finger] onto the line through [origin] at [rulerDegrees], dropping the sideways part of the movement. */
fun directionLock(
    origin: Point,
    finger: Point,
    rulerDegrees: Float,
): Point {
    val radians = rulerDegrees * PI / 180.0
    val ux = cos(radians)
    val uy = -sin(radians)
    val along = (finger.x.toDouble() - origin.x) * ux + (finger.y.toDouble() - origin.y) * uy
    return Point((origin.x + along * ux).toFloat(), (origin.y + along * uy).toFloat())
}

private const val FULL_TURN = 360.0
private const val HALF_TURN = 180.0

private fun wrap(
    degrees: Float,
    turn: Double,
): Float {
    val wrapped = degrees.toDouble().mod(turn)
    // A tiny negative input wraps to a whole turn exactly after rounding to Float, and adding 0 turns -0 into 0
    return if (wrapped >= turn || wrapped.toFloat() >= turn.toFloat()) 0f else wrapped.toFloat() + 0f
}
