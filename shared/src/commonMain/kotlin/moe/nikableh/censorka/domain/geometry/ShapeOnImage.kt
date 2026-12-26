package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * True when the shape covers some of the image as [transform] shows it, after crop and straighten: a stroke with its
 * width and caps, a region with its Add parts. One that only touches the edge from outside covers nothing.
 */
fun LayerShape.showsOnImage(
    imageSize: ImageSize,
    transform: ImageTransform,
): Boolean {
    val output = outputSize(imageSize, transform)
    val frame = Rect(0f, 0f, output.width.toFloat(), output.height.toFloat())

    // Flips, turns and straighten keep lengths, so a width in source pixels is the same in the output frame
    fun shown(point: Point): Point = sourceToOutput(point, imageSize, transform)
    return when (this) {
        is LayerShape.Stroke -> {
            merged.any { it.shape.showsOnImage(imageSize, transform) } ||
                paths.any { path ->
                    if (path.caps == EndCaps.Flat) {
                        path.sweep().any { frame.overlaps(it.corners().map(::shown)) }
                    } else if (path.stretch != null) {
                        path.stretchedShowsIn(frame, path.stretch, shownOutline(imageSize, transform), ::shown)
                    } else {
                        path.copy(points = path.points.map(::shown)).lineShowsIn(frame)
                    }
                }
        }

        is LayerShape.Region -> {
            parts.any { part ->
                part.op == CombineOp.Add &&
                    when (val primitive = part.primitive) {
                        is RegionPrimitive.Rectangle -> frame.overlaps(primitive.corners().map(::shown))
                        is RegionPrimitive.Lasso -> frame.overlaps(primitive.points.map(::shown))
                        is RegionPrimitive.Polygon -> frame.overlaps(primitive.points.map(::shown))
                        is RegionPrimitive.Ellipse -> primitive.meets(shownOutline(imageSize, transform))
                    }
            }
        }

        is LayerShape.Framed -> {
            frame.overlaps(this.frame.corners().map(::shown))
        }
    }
}

/** The corners of the image as [transform] shows it, in source pixels. */
internal fun shownOutline(
    imageSize: ImageSize,
    transform: ImageTransform,
): List<Point> {
    val output = outputSize(imageSize, transform)
    return Rect(0f, 0f, output.width.toFloat(), output.height.toFloat()).corners().map { outputToSource(it, imageSize, transform) }
}

/** A line drawn at a width is a rectangle along each of its segments and a disc on each point. */
private fun StrokePath.lineShowsIn(frame: Rect): Boolean =
    points.any { frame.distanceTo(it) < width / 2f } ||
        points.zipWithNext().any { (a, b) -> a != b && frame.overlaps(segmentCorners(a, b, width)) }

/** The same line with a stretched brush: an ellipse on each point, and each segment's rectangle stretched. */
private fun StrokePath.stretchedShowsIn(
    frame: Rect,
    stretch: Stretch,
    outline: List<Point>,
    shown: (Point) -> Point,
): Boolean =
    points.any { RegionPrimitive.Ellipse(it, width * stretch.times, width, stretch.degrees).meets(outline) } ||
        plain.points.zipWithNext().any { (a, b) ->
            a != b && frame.overlaps(segmentCorners(a, b, width).map { shown(stretch.map(it)) })
        }

internal fun segmentCorners(
    a: Point,
    b: Point,
    width: Float,
): List<Point> {
    val along = b - a
    val side = Point(-along.y, along.x) * (width / 2f / a.distanceTo(b))
    return listOf(a + side, b + side, b - side, a - side)
}

internal fun RegionPrimitive.Rectangle.corners(): List<Point> =
    Rect(center.x - width / 2f, center.y - height / 2f, center.x + width / 2f, center.y + height / 2f)
        .corners()
        .map { it.turnedAbout(center, rotationDegrees) }

/** True when the ellipse shares some area with the polygon through [outline], measured where the ellipse is a unit circle. */
private fun RegionPrimitive.Ellipse.meets(outline: List<Point>): Boolean {
    val a = abs(width) / 2f
    val b = abs(height) / 2f
    if (a == 0f || b == 0f) return false
    val centre = Point(0f, 0f)
    val round =
        outline.map { corner ->
            val local = corner.turnedAbout(center, -rotationDegrees) - center
            Point(local.x / a, local.y / b)
        }
    return windingNumber(round, centre) != 0 || distanceToPolyline(centre, round, closed = true) < 1.0
}

internal fun Rect.corners(): List<Point> = listOf(Point(left, top), Point(right, top), Point(right, bottom), Point(left, bottom))

private fun Rect.distanceTo(point: Point): Float = hypot(point.x - point.x.coerceIn(left, right), point.y - point.y.coerceIn(top, bottom))

/**
 * True when the closed outline through [corners], filled by the nonzero rule, shares some area with this rectangle. The
 * fill changes across every edge, so an edge that runs through the inside has some of it on one side. With none inside,
 * the rectangle is covered whole or not at all.
 */
private fun Rect.overlaps(corners: List<Point>): Boolean =
    corners.indices.any { i -> crossedBy(corners[i], corners[(i + 1) % corners.size]) } || windingNumber(corners, center) != 0

/** True when some of the line from [a] to [b] lies inside, not only on the edge. */
private fun Rect.crossedBy(
    a: Point,
    b: Point,
): Boolean {
    var from = 0.0
    var to = 1.0

    fun between(
        start: Double,
        end: Double,
        low: Double,
        high: Double,
    ): Boolean {
        val run = end - start
        if (run == 0.0) return start > low && start < high
        val first = (low - start) / run
        val second = (high - start) / run
        from = max(from, min(first, second))
        to = min(to, max(first, second))
        return from < to
    }
    return between(a.x.toDouble(), b.x.toDouble(), left.toDouble(), right.toDouble()) &&
        between(a.y.toDouble(), b.y.toDouble(), top.toDouble(), bottom.toDouble())
}
