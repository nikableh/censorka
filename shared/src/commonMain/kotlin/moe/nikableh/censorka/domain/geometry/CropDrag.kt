package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.AspectPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

/** Which part of the crop frame a finger holds, by the sides it moves. */
enum class CropGrab(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    TopLeft(left = true, top = true),
    TopRight(right = true, top = true),
    BottomLeft(left = true, bottom = true),
    BottomRight(right = true, bottom = true),
    Left(left = true),
    Top(top = true),
    Right(right = true),
    Bottom(bottom = true),
    Move,
    ;

    internal val movesX: Boolean get() = left || right
    internal val movesY: Boolean get() = top || bottom
}

/**
 * [start] after a finger holding [grab] moved by [delta], in oriented image pixels. The frame stops where it would leave
 * the image of [size] turned clockwise by [degrees], or the image before that turn, so straightening back to 0 keeps it.
 *
 * Free moves only the held sides. With a ratio, a corner takes the largest frame of it between the opposite corner and
 * the finger, and a side takes the other dimension with it, evenly about the frame's middle line. A held side may cross
 * the opposite one, and the frame then lies on the other side of it. A move keeps the size and slides along the edge.
 *
 * [start] is on whole pixels and so is the result: a held side goes to the nearest one that keeps the frame inside, and
 * the other sides stay on theirs. A side of a ratio keeps the frame's middle to within half a pixel, and a drag there
 * and back returns to the same one.
 *
 * Null when no frame of at least [MIN_CROP_SIZE] fits.
 */
internal fun dragCrop(
    start: Rect,
    grab: CropGrab,
    delta: Point,
    size: ImageSize,
    degrees: Float,
    aspect: AspectPreset,
): Rect? {
    val edges = imageEdges(size, degrees)
    return when {
        grab == CropGrab.Move -> moved(start, delta, edges)
        !(grab.movesX && grab.movesY) -> sideDragged(start, grab, delta, edges, aspect.ratio(size, start))
        aspect == AspectPreset.Free -> cornerDragged(start, grab, delta, edges)
        else -> ratioCornerDragged(start, grab, delta, edges, size, aspect)
    }
}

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

private class Spot(
    val x: Double,
    val y: Double,
)

private class Frame(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    val corners get() = listOf(Spot(left, top), Spot(right, top), Spot(right, bottom), Spot(left, bottom))
}

/** Whether [frame] lies inside all of these. */
internal fun List<Edge>.hold(frame: Rect): Boolean =
    frame.toFrame().corners.all { corner -> all { it.room(corner.x, corner.y) >= -EDGE_SLACK } }

/** The sides of the image of [size] before and after it is turned by [degrees] about its centre. */
internal fun imageEdges(
    size: ImageSize,
    degrees: Float,
): List<Edge> {
    val halfW = size.width / 2.0
    val halfH = size.height / 2.0
    return setOf(0f, degrees + 0f).flatMap { angle ->
        val c = cos(angle * PI / 180.0)
        val s = sin(angle * PI / 180.0)
        listOf(Triple(c, s, halfW), Triple(-c, -s, halfW), Triple(-s, c, halfH), Triple(s, -c, halfH))
            .map { (nx, ny, half) -> Edge(nx, ny, half + nx * halfW + ny * halfH) }
    }
}

private fun moved(
    start: Rect,
    delta: Point,
    edges: List<Edge>,
): Rect? {
    val limits = stepLimits(start, edges)
    val wanted = Spot(delta.x.toDouble(), delta.y.toDouble())
    val spot = nearest(wanted, limits) ?: return null
    return wholeNear(spot.x)
        .flatMap { x -> wholeNear(spot.y).map { y -> Spot(x, y) } }
        .filter { step -> limits.all { it.room(step.x, step.y) >= -EDGE_SLACK } }
        .minByOrNull { square(it.x - wanted.x) + square(it.y - wanted.y) }
        ?.let { start.translate(Point(it.x.toFloat(), it.y.toFloat())) }
        ?: start
}

/** How far [frame] may move before a corner leaves [edges]. */
private fun stepLimits(
    frame: Rect,
    edges: List<Edge>,
): List<Edge> {
    val corners = frame.toFrame().corners
    return edges.map { edge -> Edge(edge.nx, edge.ny, corners.minOf { edge.room(it.x, it.y) }) }
}

/**
 * [frame], which may cross the edges of the image of [size] turned by [degrees], moved to the nearest place inside it. A
 * turned image can leave a large frame a strip to move in too narrow for whole pixels, and then the frame goes along it
 * towards the middle until it finds one. Null when it finds none.
 */
internal fun movedInside(
    frame: Rect,
    size: ImageSize,
    degrees: Float,
): Rect? {
    val edges = imageEdges(size, degrees)
    val spot = nearest(Spot(0.0, 0.0), stepLimits(frame, edges)) ?: return null
    val wayX = size.width / 2.0 - frame.center.x - spot.x
    val wayY = size.height / 2.0 - frame.center.y - spot.y
    val steps = max(1, ceil(max(abs(wayX), abs(wayY))).toInt())
    return (0..steps).firstNotNullOfOrNull { step ->
        val x = spot.x + wayX * step / steps
        val y = spot.y + wayY * step / steps
        wholeNear(x)
            .flatMap { atX -> wholeNear(y).map { atY -> Spot(atX, atY) } }
            .sortedBy { square(it.x - x) + square(it.y - y) }
            .map { frame.translate(Point(it.x.toFloat(), it.y.toFloat())) }
            .firstOrNull(edges::hold)
    }
}

/** The whole numbers round [value], two each way, since a slanted edge can cut off the nearest. */
private fun wholeNear(value: Double): List<Double> = floor(value).let { (-1..2).map { step -> it + step } }

private fun sideDragged(
    start: Rect,
    grab: CropGrab,
    delta: Point,
    edges: List<Edge>,
    ratio: Float?,
): Rect? {
    val horizontal = grab.movesX

    // The dragged dimension runs along, the other one across
    fun frame(
        along0: Double,
        across0: Double,
        along1: Double,
        across1: Double,
    ) = if (horizontal) Frame(along0, across0, along1, across1) else Frame(across0, along0, across1, along1)

    val finger = finger(start, grab, delta)
    val opposite = opposite(start, grab)
    val anchor = if (horizontal) opposite.x else opposite.y
    val side = if (grab.right || grab.bottom) 1.0 else -1.0
    val wanted = (if (horizontal) finger.x else finger.y) - anchor
    val (across0, across1) = if (horizontal) start.top to start.bottom else start.left to start.right
    val middle = (across0.toDouble() + across1) / 2.0
    val growth = ratio?.let { if (horizontal) 1.0 / it else it.toDouble() }
    val base = if (growth == null) frame(anchor, across0.toDouble(), anchor, across1.toDouble()) else frame(anchor, middle, anchor, middle)
    val half = (growth ?: 0.0) / 2.0
    return directions(wanted, side).firstNotNullOfOrNull { way ->
        val rate = frame(min(way, 0.0), -half, max(way, 0.0), half)
        val rough =
            grown(base, rate, wanted * way, least = MIN_CROP_SIZE * max(1.0, 1.0 / (growth ?: 1.0)), edges)
                ?: return@firstNotNullOfOrNull null
        if (ratio == null) {
            val held = anchor + way * if (horizontal) rough.width else rough.height
            wholeSides(held, anchor)
                .map { frame(min(anchor, it), across0.toDouble(), max(anchor, it), across1.toDouble()).toRect() }
                .firstOrNull(edges::hold)
        } else {
            wholeOfRatio(rough, ratio, edges) { width, height ->
                val (along, across) = if (horizontal) width to height else height to width
                val start = startAbout(middle, across).toDouble()
                val end = anchor + way * along
                frame(min(anchor, end), start, max(anchor, end), start + across).toRect()
            }
        }
    }
}

private fun cornerDragged(
    start: Rect,
    grab: CropGrab,
    delta: Point,
    edges: List<Edge>,
): Rect? {
    val anchor = opposite(start, grab)
    val held = finger(start, grab, Point(0f, 0f))
    val finger = finger(start, grab, delta)
    val limits =
        edges +
            // The two corners that share a side with the held one
            edges.map { Edge(it.nx, 0.0, it.room(0.0, anchor.y)) } +
            edges.map { Edge(0.0, it.ny, it.room(anchor.x, 0.0)) } +
            // Sliding along a slanted edge must not pull a side back from where the finger wants it
            listOf(
                Edge(-1.0, 0.0, -min(held.x, finger.x)),
                Edge(1.0, 0.0, max(held.x, finger.x)),
                Edge(0.0, -1.0, -min(held.y, finger.y)),
                Edge(0.0, 1.0, max(held.y, finger.y)),
            )
    val ways = directions(finger.x - anchor.x, sideX(grab)).flatMap { x -> directions(finger.y - anchor.y, sideY(grab)).map { x to it } }
    return ways
        .mapNotNull { (x, y) ->
            val beyondAnchor = listOf(Edge(-x, 0.0, -x * anchor.x - MIN_CROP_SIZE), Edge(0.0, -y, -y * anchor.y - MIN_CROP_SIZE))
            nearest(finger, limits + beyondAnchor)
        }.minByOrNull { square(it.x - finger.x) + square(it.y - finger.y) }
        ?.let { spot ->
            wholeSides(spot.x, anchor.x)
                .flatMap { x -> wholeSides(spot.y, anchor.y).map { y -> Spot(x, y) } }
                .filter { edges.hold(frameBetween(anchor, it)) }
                .minByOrNull { square(it.x - spot.x) + square(it.y - spot.y) }
                ?.let { frameBetween(anchor, it) }
        }
}

private fun ratioCornerDragged(
    start: Rect,
    grab: CropGrab,
    delta: Point,
    edges: List<Edge>,
    size: ImageSize,
    aspect: AspectPreset,
): Rect? {
    val anchor = opposite(start, grab)
    val finger = finger(start, grab, delta)
    val held = Spot(finger.x.coerceIn(0.0, size.width.toDouble()), finger.y.coerceIn(0.0, size.height.toDouble()))
    // 4:3 and 16:9 lie the way the finger draws the frame
    val shape = aspect.ratio(size, frameBetween(anchor, held)) ?: return null
    val ratio = shape.toDouble()
    val wantedX = held.x - anchor.x
    val wantedY = held.y - anchor.y
    return directions(wantedX, sideX(grab)).firstNotNullOfOrNull { x ->
        directions(wantedY, sideY(grab)).firstNotNullOfOrNull { y ->
            val rate = Frame(min(x, 0.0), min(y, 0.0) / ratio, max(x, 0.0), max(y, 0.0) / ratio)
            val base = Frame(anchor.x, anchor.y, anchor.x, anchor.y)
            grown(base, rate, min(wantedX * x, wantedY * y * ratio), least = MIN_CROP_SIZE * max(1.0, ratio), edges)
                ?.let { rough ->
                    wholeOfRatio(rough, shape, edges) { width, height ->
                        frameBetween(anchor, Spot(anchor.x + x * width, anchor.y + y * height))
                    }
                }
        }
    }
}

/** The whole pixels a side at [value] may go to: the nearest, then the next one towards the opposite side at [anchor]. */
private fun wholeSides(
    value: Double,
    anchor: Double,
): List<Double> {
    val inward = if (value > anchor) floor(value + EDGE_SLACK) else -floor(-value + EDGE_SLACK)
    // Adding 0 keeps a side off -0, which is not equal to 0 in a data class
    return listOf(round(value) + 0.0, inward + 0.0).filter { abs(it - anchor) >= MIN_CROP_SIZE }.distinct()
}

/** The whole pixel frame of [ratio] nearest in size to [rough] or under it that [edges] hold, where [place] puts it. */
private fun wholeOfRatio(
    rough: Rect,
    ratio: Float,
    edges: List<Edge>,
    place: (width: Int, height: Int) -> Rect,
): Rect? {
    val longer = max(rough.width, rough.height).roundToInt().coerceAtLeast(1)
    return (longer downTo 1).firstNotNullOfOrNull { side ->
        val (width, height) = wholeSize(side, ratio)
        place(width, height).takeIf(edges::hold)
    }
}

/** The ways a frame may lie from its anchor: where the finger is, or back on [side] when there is no room across it. */
private fun directions(
    wanted: Double,
    side: Double,
): List<Double> = if (wanted * side < 0) listOf(-side, side) else listOf(side)

/** [base] with its sides moved [wanted] times [rate], or as far as [edges] allow. Null with no room for [least]. */
private fun grown(
    base: Frame,
    rate: Frame,
    wanted: Double,
    least: Double,
    edges: List<Edge>,
): Rect? {
    val most =
        edges.minOf { edge ->
            base.corners.zip(rate.corners).minOf { (corner, step) ->
                val used = edge.nx * step.x + edge.ny * step.y
                if (used > EPSILON) edge.room(corner.x, corner.y) / used else Double.MAX_VALUE
            }
        }
    if (most < least) return null
    val t = wanted.coerceIn(least, most)
    return Rect(
        (base.left + rate.left * t).toFloat(),
        (base.top + rate.top * t).toFloat(),
        (base.right + rate.right * t).toFloat(),
        (base.bottom + rate.bottom * t).toFloat(),
    )
}

/**
 * The point nearest to [target] inside every one of [limits], or null when they leave none. They bound a convex area, so
 * it is the target, its foot on one edge or a point where two edges meet.
 */
private fun nearest(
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

/** Where the held corner of [start] is after [delta]. A side that is not held counts as the right or bottom one. */
private fun finger(
    start: Rect,
    grab: CropGrab,
    delta: Point,
): Spot =
    Spot(
        (if (grab.left) start.left else start.right).toDouble() + delta.x,
        (if (grab.top) start.top else start.bottom).toDouble() + delta.y,
    )

private fun opposite(
    start: Rect,
    grab: CropGrab,
): Spot =
    Spot(
        (if (grab.left) start.right else start.left).toDouble(),
        (if (grab.top) start.bottom else start.top).toDouble(),
    )

private fun sideX(grab: CropGrab): Double = if (grab.left) -1.0 else 1.0

private fun sideY(grab: CropGrab): Double = if (grab.top) -1.0 else 1.0

private fun frameBetween(
    a: Spot,
    b: Spot,
): Rect = Rect(min(a.x, b.x).toFloat(), min(a.y, b.y).toFloat(), max(a.x, b.x).toFloat(), max(a.y, b.y).toFloat())

private fun Frame.toRect() = Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun Rect.toFrame() = Frame(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble())

private fun square(value: Double): Double = value * value

private const val EPSILON = 1e-9
