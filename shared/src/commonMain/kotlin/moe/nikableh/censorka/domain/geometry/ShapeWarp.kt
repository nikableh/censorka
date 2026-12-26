package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Takes (x, y) to ([xx] x + [xy] y + [dx], [yx] x + [yy] y + [dy]). */
data class Affine(
    val xx: Float,
    val xy: Float,
    val dx: Float,
    val yx: Float,
    val yy: Float,
    val dy: Float,
) {
    fun map(point: Point): Point = Point(xx * point.x + xy * point.y + dx, yx * point.x + yy * point.y + dy)

    companion object {
        val Identity = Affine(1f, 0f, 0f, 0f, 1f, 0f)
    }
}

/**
 * What takes this shape to [other], the same layer after a drag moved, resized or turned it. A shape that gained or lost
 * points, as a lasso being drawn does, goes from its box to the other's.
 */
fun LayerShape.warpTo(other: LayerShape): Affine {
    if (this == other) return Affine.Identity
    val from = marks()
    val to = other.marks()
    if (from.size == to.size) fit(from, to)?.let { return it }
    val a = bounds() ?: return Affine.Identity
    val b = other.bounds() ?: return Affine.Identity
    val x = max(b.width, 1f) / max(a.width, 1f)
    val y = max(b.height, 1f) / max(a.height, 1f)
    return Affine(x, 0f, b.left - a.left * x, 0f, y, b.top - a.top * y)
}

/** Points that go along with the shape. */
private fun LayerShape.marks(): List<Point> =
    when (this) {
        is LayerShape.Stroke -> {
            merged.flatMap { it.shape.marks() } + painted.flatMap { it.marks() }
        }

        is LayerShape.Region -> {
            parts.flatMap { part ->
                when (val primitive = part.primitive) {
                    is RegionPrimitive.Rectangle -> corners(primitive.center, primitive.width, primitive.height, primitive.rotationDegrees)
                    is RegionPrimitive.Ellipse -> corners(primitive.center, primitive.width, primitive.height, primitive.rotationDegrees)
                    is RegionPrimitive.Lasso -> primitive.points
                    is RegionPrimitive.Polygon -> primitive.points
                }
            }
        }

        is LayerShape.Framed -> {
            corners(frame.center, frame.width, frame.height, frame.rotationDegrees)
        }
    }

/** Both sides of a straight path, whose two points alone say nothing about its width, and the corners of a stretched dot. */
private fun StrokePath.marks(): List<Point> {
    if (stretch != null && points.size < 3) {
        val plain = plain
        val marks = if (points.size == 1) corners(plain.points.single(), width, width, stampDegrees) else plain.marks()
        return marks.map(stretch::map)
    }
    if (points.size != 2) return points
    val (start, end) = points
    val length = start.distanceTo(end)
    if (length == 0f) return corners(start, width, width, 0f)
    val side = Point((start.y - end.y) / length * width / 2f, (end.x - start.x) / length * width / 2f)
    return listOf(start + side, start - side, end + side, end - side)
}

private fun corners(
    center: Point,
    width: Float,
    height: Float,
    degrees: Float,
): List<Point> {
    val radians = degrees * PI / 180.0
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()
    return listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (across, down) ->
        val x = across * width / 2f
        val y = down * height / 2f
        Point(center.x + x * c - y * s, center.y + x * s + y * c)
    }
}

/** The least squares fit from [from] to [to], or null when [from] lie too close to one line to tell. */
private fun fit(
    from: List<Point>,
    to: List<Point>,
): Affine? {
    if (from.size < 3) return null
    val ax = from.sumOf { it.x.toDouble() } / from.size
    val ay = from.sumOf { it.y.toDouble() } / from.size
    val bx = to.sumOf { it.x.toDouble() } / to.size
    val by = to.sumOf { it.y.toDouble() } / to.size
    var sxx = 0.0
    var sxy = 0.0
    var syy = 0.0
    var ux = 0.0
    var uy = 0.0
    var vx = 0.0
    var vy = 0.0
    for (i in from.indices) {
        val x = from[i].x - ax
        val y = from[i].y - ay
        val u = to[i].x - bx
        val v = to[i].y - by
        sxx += x * x
        sxy += x * y
        syy += y * y
        ux += u * x
        uy += u * y
        vx += v * x
        vy += v * y
    }
    val det = sxx * syy - sxy * sxy
    if (det <= THIN * (sxx + syy) * (sxx + syy)) return null
    val xx = (ux * syy - uy * sxy) / det
    val xy = (uy * sxx - ux * sxy) / det
    val yx = (vx * syy - vy * sxy) / det
    val yy = (vy * sxx - vx * sxy) / det
    return Affine(
        xx.toFloat(),
        xy.toFloat(),
        (bx - xx * ax - xy * ay).toFloat(),
        yx.toFloat(),
        yy.toFloat(),
        (by - yx * ax - yy * ay).toFloat(),
    )
}

private const val THIN = 1e-6
