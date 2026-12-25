package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How far outside a layer a tap still selects it, in dp on screen. Divide by the view scale for image pixels. */
const val HIT_SLOP_DP: Float = 12f

/**
 * The topmost visible layer under [point], both in source pixels. Locked layers count, since they can be selected.
 * [slop] widens every hit target by that many pixels, and shrinks the holes that Subtract parts and erases cut.
 */
fun hitTest(
    document: Document,
    point: Point,
    slop: Float,
): LayerId? = document.layers.lastOrNull { !it.hidden && it.shape.isHit(point, slop) }?.id

fun LayerShape.isHit(
    point: Point,
    slop: Float,
): Boolean =
    when (this) {
        is LayerShape.Stroke -> {
            when {
                merged.isNotEmpty() -> sections.any { it.isHit(point, slop) }
                !hasErases -> paths.any { it.covers(point, slop) }
                slop > 0f -> sections.single().remains.isAnyNear(point, slop)
                else -> paths.fold(false) { covered, path -> if (path.covers(point, slop)) !path.erases else covered }
            }
        }

        is LayerShape.Region -> {
            parts.fold(false) { inside, part ->
                val margin = if (part.op == CombineOp.Add) slop else -slop
                if (part.primitive.contains(point, margin)) part.op == CombineOp.Add else inside
            }
        }

        is LayerShape.Framed -> {
            frame.contains(point, slop)
        }
    }

private fun MergedPart.isHit(
    point: Point,
    slop: Float,
): Boolean =
    when {
        erases.isEmpty() -> shape.isHit(point, slop)
        slop > 0f -> remains.isAnyNear(point, slop)
        else -> shape.isHit(point, slop) && erases.none { it.covers(point, slop) }
    }

private fun StrokePath.covers(
    point: Point,
    slop: Float,
): Boolean =
    when {
        points.isEmpty() -> false
        caps == EndCaps.Flat -> squareSweepCovers(points, width, point, slop, stampDegrees)
        else -> distanceToPolyline(point, points, closed = false) <= width / 2.0 + slop
    }

/** A positive [margin] grows the primitive by that many pixels and a negative one shrinks it. */
fun RegionPrimitive.contains(
    point: Point,
    margin: Float = 0f,
): Boolean =
    when (this) {
        is RegionPrimitive.Rectangle -> {
            val (x, y) = toLocal(point, center, rotationDegrees)
            abs(x) <= abs(width) / 2.0 + margin && abs(y) <= abs(height) / 2.0 + margin
        }

        is RegionPrimitive.Ellipse -> {
            val (x, y) = toLocal(point, center, rotationDegrees)
            val a = abs(width) / 2.0 + margin
            val b = abs(height) / 2.0 + margin
            a > 0 && b > 0 && (x / a) * (x / a) + (y / b) * (y / b) <= 1.0
        }

        is RegionPrimitive.Lasso -> {
            outlineContains(points, point, margin)
        }

        is RegionPrimitive.Polygon -> {
            outlineContains(points, point, margin)
        }
    }

private fun outlineContains(
    outline: List<Point>,
    point: Point,
    margin: Float,
): Boolean {
    if (outline.isEmpty()) return false
    val inside = windingNumber(outline, point) != 0
    return when {
        margin > 0f -> inside || distanceToPolyline(point, outline, closed = true) <= margin
        margin < 0f -> inside && distanceToPolyline(point, outline, closed = true) > -margin
        else -> inside
    }
}

/**
 * Lassos and polygons fill by the nonzero rule, the default fill type of Android and Compose paths, so a hit matches
 * what the renderer draws with a default path.
 */
internal fun windingNumber(
    outline: List<Point>,
    point: Point,
): Int {
    var winding = 0
    val px = point.x.toDouble()
    val py = point.y.toDouble()
    for (i in outline.indices) {
        val a = outline[i]
        val b = outline[(i + 1) % outline.size]
        val side = (b.x.toDouble() - a.x) * (py - a.y) - (px - a.x) * (b.y.toDouble() - a.y)
        if (a.y <= py) {
            if (b.y > py && side > 0) winding++
        } else if (b.y <= py && side < 0) {
            winding--
        }
    }
    return winding
}

internal fun distanceToPolyline(
    point: Point,
    points: List<Point>,
    closed: Boolean,
): Double {
    if (points.size == 1) return hypot(point.x.toDouble() - points[0].x, point.y.toDouble() - points[0].y)
    val segments = if (closed) points.size else points.size - 1
    var best = Double.POSITIVE_INFINITY
    for (i in 0 until segments) {
        best = minOf(best, distanceToSegment(point, points[i], points[(i + 1) % points.size]))
    }
    return best
}

internal fun distanceToSegment(
    point: Point,
    a: Point,
    b: Point,
): Double {
    val dx = b.x.toDouble() - a.x
    val dy = b.y.toDouble() - a.y
    val lengthSquared = dx * dx + dy * dy
    val t = if (lengthSquared == 0.0) 0.0 else (((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSquared).coerceIn(0.0, 1.0)
    return hypot(point.x - (a.x + t * dx), point.y - (a.y + t * dy))
}

/** Undoes a clockwise rotation of [degrees] about [center], so the primitive's own axes line up with x and y. */
private fun toLocal(
    point: Point,
    center: Point,
    degrees: Float,
): Pair<Double, Double> {
    val dx = point.x.toDouble() - center.x
    val dy = point.y.toDouble() - center.y
    if (degrees == 0f) return dx to dy
    val radians = degrees * PI / 180.0
    val c = cos(radians)
    val s = sin(radians)
    return (dx * c + dy * s) to (-dx * s + dy * c)
}
