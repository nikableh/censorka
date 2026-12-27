package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Axis-aligned bounds in source pixels, or null when the shape has no points or no Add parts. */
fun Layer.bounds(): Rect? = shape.bounds()

/**
 * Each stroke path reaches half its width out on every side of its points, whatever its caps, except that the corners
 * of a turned or stretched flat stamp reach further, so that path's box is the box of its sweep. A region covers its Add parts only,
 * since Subtract parts can only remove area, and so can the erases of a stroke layer.
 */
fun LayerShape.bounds(): Rect? =
    when (this) {
        is LayerShape.Stroke -> {
            (merged.mapNotNull { it.shape.bounds() } + painted.mapNotNull { it.bounds() }).reduceOrNull(Rect::union)
        }

        is LayerShape.Region -> {
            parts
                .filter { it.op == CombineOp.Add }
                .mapNotNull { it.primitive.bounds() }
                .reduceOrNull(Rect::union)
        }

        is LayerShape.Framed -> {
            reach.bounds()
        }
    }

internal fun StrokePath.bounds(): Rect? = box

internal fun StrokePath.boxAround(): Rect? =
    when {
        points.isEmpty() -> null
        caps == EndCaps.Flat && (stampDegrees != 0f || stretch != null) -> Rect.of(sweep().flatMap { it.corners() })
        else -> Rect.of(points).inflate(reachAlong(Point(1f, 0f)), reachAlong(Point(0f, 1f)))
    }

fun RegionPrimitive.bounds(): Rect? =
    when (this) {
        is RegionPrimitive.Rectangle -> rotatedRectBounds(center, width, height, rotationDegrees)
        is RegionPrimitive.Ellipse -> rotatedEllipseBounds(center, width, height, rotationDegrees)
        is RegionPrimitive.Lasso -> if (points.isEmpty()) null else Rect.of(points)
        is RegionPrimitive.Polygon -> if (points.isEmpty()) null else Rect.of(points)
    }

private fun rotatedRectBounds(
    center: Point,
    width: Float,
    height: Float,
    degrees: Float,
): Rect {
    val radians = degrees * PI / 180.0
    val c = abs(cos(radians))
    val s = abs(sin(radians))
    val a = abs(width) / 2.0
    val b = abs(height) / 2.0
    return centredRect(center, a * c + b * s, a * s + b * c)
}

private fun rotatedEllipseBounds(
    center: Point,
    width: Float,
    height: Float,
    degrees: Float,
): Rect {
    val radians = degrees * PI / 180.0
    val c = cos(radians)
    val s = sin(radians)
    val a = width / 2.0
    val b = height / 2.0
    return centredRect(center, sqrt(a * a * c * c + b * b * s * s), sqrt(a * a * s * s + b * b * c * c))
}

private fun centredRect(
    center: Point,
    halfWidth: Double,
    halfHeight: Double,
): Rect =
    Rect(
        (center.x - halfWidth).toFloat(),
        (center.y - halfHeight).toFloat(),
        (center.x + halfWidth).toFloat(),
        (center.y + halfHeight).toFloat(),
    )
