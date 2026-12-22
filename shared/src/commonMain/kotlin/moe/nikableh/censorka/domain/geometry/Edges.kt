package moe.nikableh.censorka.domain.geometry

import kotlin.math.abs
import kotlin.math.floor

/** The points with [nx] * x + [ny] * y at most [limit]. */
internal class Edge(
    val nx: Double,
    val ny: Double,
    val limit: Double,
) {
    fun room(
        x: Double,
        y: Double,
    ): Double = limit - nx * x - ny * y
}

internal class Spot(
    val x: Double,
    val y: Double,
)

/**
 * The point nearest to [target] inside every one of [limits], or null when they leave none. They bound a convex area, so
 * it is the target, its foot on one edge or a point where two edges meet.
 */
internal fun nearestInside(
    target: Spot,
    limits: List<Edge>,
): Spot? {
    fun Spot.fits() = limits.all { it.room(x, y) >= -EDGE_SLACK }
    if (target.fits()) return target
    val lines = limits.filter { abs(it.nx) > EPSILON || abs(it.ny) > EPSILON }
    val candidates = mutableListOf<Spot>()
    lines.forEachIndexed { i, a ->
        val step = a.room(target.x, target.y) / (square(a.nx) + square(a.ny))
        candidates += Spot(target.x + a.nx * step, target.y + a.ny * step)
        for (j in i + 1 until lines.size) {
            val b = lines[j]
            val cross = a.nx * b.ny - a.ny * b.nx
            if (abs(cross) > EPSILON) {
                candidates += Spot((a.limit * b.ny - b.limit * a.ny) / cross, (a.nx * b.limit - b.nx * a.limit) / cross)
            }
        }
    }
    return candidates.filter { it.fits() }.minByOrNull { square(it.x - target.x) + square(it.y - target.y) }
}

/** The whole numbers round [value], two each way, since a slanted edge can cut off the nearest. */
internal fun wholeNear(value: Double): List<Double> = floor(value).let { (-1..2).map { step -> it + step } }

internal fun square(value: Double): Double = value * value

private const val EPSILON = 1e-9
