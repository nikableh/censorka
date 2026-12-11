package moe.nikableh.censorka.domain.geometry

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/*
 * Ruler angles are degrees counterclockwise on screen in 0 until 180, as frame 6 labels them. A line and its reverse
 * have the same angle. The functions take points in whatever x right, y down frame the angle is measured in.
 */

/** Two points closer than this, in pixels, give no angle. */
const val MIN_MATCH_DISTANCE: Float = 1f

fun normalizeRulerAngle(degrees: Float): Float {
    val wrapped = degrees.toDouble().mod(180.0)
    // A tiny negative input wraps to 180 exactly after rounding to Float, and adding 0 turns -0 into 0
    return if (wrapped >= 180.0 || wrapped.toFloat() >= 180f) 0f else wrapped.toFloat() + 0f
}

/** The nearest multiple of [stepDegrees], normalized, so 178 snaps to 0 at a step of 15. */
fun snapRulerAngle(
    degrees: Float,
    stepDegrees: Int,
): Float {
    require(stepDegrees > 0) { "Step must be positive" }
    val steps = (degrees.toDouble() / stepDegrees).roundToLong()
    return normalizeRulerAngle((steps * stepDegrees).toFloat())
}

/**
 * True when the ruler turned onto or across a multiple of [stepDegrees] going from [previousDegrees] to [newDegrees],
 * taking the shorter way round, so 179 to 1 crosses 0. Turning away from a multiple it rests on is not a crossing.
 */
fun crossedSnap(
    previousDegrees: Float,
    newDegrees: Float,
    stepDegrees: Int,
): Boolean {
    require(stepDegrees > 0) { "Step must be positive" }
    val previous = normalizeRulerAngle(previousDegrees).toDouble()
    var delta = normalizeRulerAngle(newDegrees).toDouble() - previous
    if (delta > 90.0) delta -= 180.0
    if (delta <= -90.0) delta += 180.0
    val end = previous + delta
    val step = stepDegrees.toDouble()
    return when {
        delta > 0.0 -> floor(end / step) > floor(previous / step)
        delta < 0.0 -> ceil(end / step) < ceil(previous / step)
        else -> false
    }
}

/** The ruler angle of the line through two points, or null when they are closer than [minDistance]. */
fun matchAngle(
    p1: Point,
    p2: Point,
    minDistance: Float = MIN_MATCH_DISTANCE,
): Float? {
    val dx = p2.x.toDouble() - p1.x
    val dy = p2.y.toDouble() - p1.y
    if (hypot(dx, dy) < minDistance) return null
    return normalizeRulerAngle((atan2(-dy, dx) * 180.0 / PI).toFloat())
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
