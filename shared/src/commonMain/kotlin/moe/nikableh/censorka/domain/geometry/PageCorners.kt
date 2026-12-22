package moe.nikableh.censorka.domain.geometry

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The four corners of a page in a photo taken at an angle, in photo pixels. The page they mark is flattened into an
 * upright image, and the document then has that image in place of the photo. They make a convex shape inside the photo.
 */
data class PageCorners(
    val topLeft: Point,
    val topRight: Point,
    val bottomRight: Point,
    val bottomLeft: Point,
) {
    /** Clockwise from the top left. */
    val points: List<Point> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    /** As wide and as tall as the longer of the page's two sides each way. */
    val flatSize: ImageSize
        get() =
            ImageSize(
                width = max(topLeft.distanceTo(topRight), bottomLeft.distanceTo(bottomRight)).roundToInt().coerceAtLeast(1),
                height = max(topLeft.distanceTo(bottomLeft), topRight.distanceTo(bottomRight)).roundToInt().coerceAtLeast(1),
            )

    /** Photo pixels to those of the flat page. */
    fun toFlat(): Perspective = Perspective.between(points, whole(flatSize).points)

    /** Pixels of the flat page to those of the photo. */
    fun toPhoto(): Perspective = Perspective.between(whole(flatSize).points, points)

    /** Whether a photo of [photoSize] can be flattened by these. */
    fun fits(photoSize: ImageSize): Boolean =
        points.all { it.isFinite && it.x in 0f..photoSize.width.toFloat() && it.y in 0f..photoSize.height.toFloat() } &&
            bends().all { it >= leastBend(photoSize) }

    /**
     * These with the corners that [grab] holds moved by [delta]. They go as near to it as the photo of [photoSize] and a
     * convex shape allow, in whole pixels. A delta that is not finite changes nothing.
     */
    fun dragged(
        grab: PageGrab,
        delta: Point,
        photoSize: ImageSize,
    ): PageCorners {
        if (!delta.isFinite) return this
        val limits = grab.corners.flatMap { roomRound(points[it], photoSize) } + bendLimits(grab, photoSize)
        val wanted = Spot(delta.x.toDouble(), delta.y.toDouble())
        val spot = nearestInside(wanted, limits) ?: return this
        return wholeNear(spot.x)
            .flatMap { x -> wholeNear(spot.y).map { y -> Spot(x, y) } }
            .filter { step -> limits.all { it.room(step.x, step.y) >= -EDGE_SLACK } }
            .minByOrNull { square(it.x - wanted.x) + square(it.y - wanted.y) }
            ?.let { moved(grab, it) }
            ?.takeIf { it.fits(photoSize) }
            ?: this
    }

    private fun moved(
        grab: PageGrab,
        by: Spot,
    ): PageCorners {
        val step = Point(by.x.toFloat(), by.y.toFloat())
        val (a, b, c, d) = points.mapIndexed { i, corner -> if (i in grab.corners) corner + step else corner }
        return PageCorners(a, b, c, d)
    }

    /** The moves of [grab] that keep the shape convex. A bend changes evenly with the move, so three samples give its line. */
    private fun bendLimits(
        grab: PageGrab,
        photoSize: ImageSize,
    ): List<Edge> {
        val still = bends()
        val right = moved(grab, Spot(1.0, 0.0)).bends()
        val down = moved(grab, Spot(0.0, 1.0)).bends()
        return still.indices.mapNotNull { i ->
            val nx = still[i] - right[i]
            val ny = still[i] - down[i]
            val length = hypot(nx, ny)
            if (length == 0.0) null else Edge(nx / length, ny / length, (still[i] - leastBend(photoSize)) / length)
        }
    }

    /** Twice the area of the triangle at each corner in turn, over 0 where the outline bends clockwise. */
    private fun bends(): List<Double> {
        val all = points
        return all.indices.map { i ->
            val a = all[i]
            val b = all[(i + 1) % all.size]
            val c = all[(i + 2) % all.size]
            (b.x.toDouble() - a.x) * (c.y.toDouble() - b.y) - (b.y.toDouble() - a.y) * (c.x.toDouble() - b.x)
        }
    }

    companion object {
        /** The corners of an image of [size] itself. */
        fun whole(size: ImageSize): PageCorners {
            val (a, b, c, d) = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat()).corners()
            return PageCorners(a, b, c, d)
        }
    }
}

/** Which part of the page's outline a finger holds, by the places in [PageCorners.points] it moves. */
enum class PageGrab(
    internal val corners: List<Int>,
) {
    TopLeft(listOf(0)),
    TopRight(listOf(1)),
    BottomRight(listOf(2)),
    BottomLeft(listOf(3)),
    Top(listOf(0, 1)),
    Right(listOf(1, 2)),
    Bottom(listOf(2, 3)),
    Left(listOf(3, 0)),
    ;

    /** The held corner's place in [PageCorners.points], or null for a side. */
    val corner: Int? get() = corners.singleOrNull()
}

/**
 * What a finger at [finger] holds of the outline through [corners], in the order of [PageCorners.points]: the nearest
 * corner within [reach], or else the nearest side.
 */
fun pageGrab(
    corners: List<Point>,
    finger: Point,
    reach: Float,
): PageGrab? {
    fun nearestOf(grabs: List<PageGrab>): PageGrab? =
        grabs
            .map { grab -> grab to distanceToPolyline(finger, grab.corners.map(corners::get), closed = false) }
            .filter { it.second <= reach }
            .minByOrNull { it.second }
            ?.first
    val (single, sides) = PageGrab.entries.partition { it.corner != null }
    return nearestOf(single) ?: nearestOf(sides)
}

private fun roomRound(
    corner: Point,
    photoSize: ImageSize,
) = listOf(
    Edge(-1.0, 0.0, corner.x.toDouble()),
    Edge(0.0, -1.0, corner.y.toDouble()),
    Edge(1.0, 0.0, photoSize.width - corner.x.toDouble()),
    Edge(0.0, 1.0, photoSize.height - corner.y.toDouble()),
)

/** With less than this at a corner the shape is nearly a triangle, and the flat page would be stretched without end. */
private fun leastBend(photoSize: ImageSize): Double = photoSize.width.toDouble() * photoSize.height * LEAST_BEND

private const val LEAST_BEND = 0.002
