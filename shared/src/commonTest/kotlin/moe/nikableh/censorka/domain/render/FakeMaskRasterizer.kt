package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hard edged coverage from pixel centres, with no antialiasing. Strokes cover pixels within half their width of the
 * path whatever their tip and caps, which is enough for the renderer's tests.
 */
class FakeMaskRasterizer : MaskRasterizer {
    override fun rasterize(
        shape: LayerShape,
        scale: Float,
        width: Int,
        height: Int,
    ): Mask? {
        val bounds = shape.bounds() ?: return null
        val left = floor(bounds.left * scale).toInt().coerceIn(0, width)
        val top = floor(bounds.top * scale).toInt().coerceIn(0, height)
        val right = ceil(bounds.right * scale).toInt().coerceIn(0, width)
        val bottom = ceil(bounds.bottom * scale).toInt().coerceIn(0, height)
        if (right <= left || bottom <= top) return null
        val coverage = ByteArray((right - left) * (bottom - top))
        for (y in top until bottom) {
            for (x in left until right) {
                val point = Point((x + 0.5f) / scale, (y + 0.5f) / scale)
                if (covers(shape, point)) coverage[(y - top) * (right - left) + (x - left)] = FULL
            }
        }
        return Mask(left, top, right - left, bottom - top, coverage)
    }

    private fun covers(
        shape: LayerShape,
        point: Point,
    ): Boolean =
        when (shape) {
            is LayerShape.Stroke -> {
                (shape.points.size == 1 && shape.points[0].distanceTo(point) <= shape.width / 2f) ||
                    shape.points.zipWithNext().any { (a, b) -> distanceToSegment(point, a, b) <= shape.width / 2f }
            }

            is LayerShape.Region -> {
                shape.parts.fold(false) { inside, part ->
                    val hit = part.primitive.contains(point)
                    if (part.op == CombineOp.Add) inside || hit else inside && !hit
                }
            }
        }

    private fun RegionPrimitive.contains(point: Point): Boolean =
        when (this) {
            is RegionPrimitive.Rectangle -> {
                val local = unrotate(point, center, rotationDegrees)
                kotlin.math.abs(local.x) <= width / 2f && kotlin.math.abs(local.y) <= height / 2f
            }

            is RegionPrimitive.Ellipse -> {
                val local = unrotate(point, center, rotationDegrees)
                val nx = local.x / (width / 2f)
                val ny = local.y / (height / 2f)
                nx * nx + ny * ny <= 1f
            }

            is RegionPrimitive.Lasso -> {
                winding(points, point) != 0
            }

            is RegionPrimitive.Polygon -> {
                winding(points, point) != 0
            }
        }

    private fun unrotate(
        point: Point,
        center: Point,
        degrees: Float,
    ): Point {
        val radians = -degrees * kotlin.math.PI.toFloat() / 180f
        val d = point - center
        return Point(d.x * cos(radians) - d.y * sin(radians), d.x * sin(radians) + d.y * cos(radians))
    }

    private fun winding(
        points: List<Point>,
        point: Point,
    ): Int {
        var winding = 0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            val cross = (b.x - a.x) * (point.y - a.y) - (point.x - a.x) * (b.y - a.y)
            if (a.y <= point.y && b.y > point.y && cross > 0) winding++
            if (a.y > point.y && b.y <= point.y && cross < 0) winding--
        }
        return winding
    }

    private fun distanceToSegment(
        point: Point,
        a: Point,
        b: Point,
    ): Float {
        val ab = b - a
        val lengthSquared = ab.x * ab.x + ab.y * ab.y
        if (lengthSquared == 0f) return point.distanceTo(a)
        val t = max(0f, min(1f, ((point.x - a.x) * ab.x + (point.y - a.y) * ab.y) / lengthSquared))
        return point.distanceTo(a + ab * t)
    }

    private companion object {
        const val FULL: Byte = -1
    }
}
