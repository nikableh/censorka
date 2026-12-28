package moe.nikableh.censorka.domain.geometry

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A point in source image pixels, x to the right and y down. */
data class Point(
    val x: Float,
    val y: Float,
) {
    operator fun plus(other: Point): Point = Point(x + other.x, y + other.y)

    operator fun minus(other: Point): Point = Point(x - other.x, y - other.y)

    operator fun times(factor: Float): Point = Point(x * factor, y * factor)

    fun distanceTo(other: Point): Float = hypot(x - other.x, y - other.y)

    /** This vector turned clockwise on screen by [degrees], since y points down. */
    fun turned(degrees: Float): Point {
        if (degrees == 0f) return this
        val radians = degrees * PI / 180.0
        val c = cos(radians)
        val s = sin(radians)
        return Point((x * c - y * s).toFloat(), (x * s + y * c).toFloat())
    }

    /** This point turned clockwise on screen by [degrees] about [pivot]. */
    fun turnedAbout(
        pivot: Point,
        degrees: Float,
    ): Point = if (degrees == 0f) this else pivot + (this - pivot).turned(degrees)

    val isFinite: Boolean get() = x.isFinite() && y.isFinite()

    companion object {
        val Zero: Point = Point(0f, 0f)
    }
}

/** An image size in whole pixels. */
data class ImageSize(
    val width: Int,
    val height: Int,
) {
    val shorterSide: Int get() = minOf(width, height)

    /**
     * How many pixels of a [width] by [height] copy span one of this image. A decoder rounds each side of a copy to whole
     * pixels, which on a narrow side is a large part of it. So it is read off the longer side, and then nothing lies more
     * than about a pixel of the copy off either way.
     */
    fun scaleTo(
        width: Int,
        height: Int,
    ): Float = if (this.width >= this.height) width.toFloat() / this.width else height.toFloat() / this.height
}

/** An axis-aligned rectangle with [left] <= [right] and [top] <= [bottom]. */
data class Rect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val center: Point get() = Point((left + right) / 2f, (top + bottom) / 2f)

    operator fun contains(point: Point): Boolean = point.x in left..right && point.y in top..bottom

    /** True when the two share a point, their edges included. */
    fun meets(other: Rect): Boolean = left <= other.right && other.left <= right && top <= other.bottom && other.top <= bottom

    fun union(other: Rect): Rect =
        Rect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

    fun translate(delta: Point): Rect = Rect(left + delta.x, top + delta.y, right + delta.x, bottom + delta.y)

    fun inflate(amount: Float): Rect = inflate(amount, amount)

    fun inflate(
        across: Float,
        down: Float,
    ): Rect = Rect(left - across, top - down, right + across, bottom + down)

    companion object {
        fun of(points: Iterable<Point>): Rect {
            val iterator = points.iterator()
            require(iterator.hasNext()) { "No points" }
            val first = iterator.next()
            var left = first.x
            var top = first.y
            var right = first.x
            var bottom = first.y
            for (point in iterator) {
                left = minOf(left, point.x)
                top = minOf(top, point.y)
                right = maxOf(right, point.x)
                bottom = maxOf(bottom, point.y)
            }
            return Rect(left, top, right, bottom)
        }
    }
}
