package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.hypot

/**
 * True when the stroke, with its width and caps, covers some of the image as [transform] shows it, after crop and
 * straighten. One that only touches the edge from outside covers nothing.
 */
fun LayerShape.Stroke.showsOnImage(
    imageSize: ImageSize,
    transform: ImageTransform,
): Boolean {
    val output = outputSize(imageSize, transform)
    val frame = Rect(0f, 0f, output.width.toFloat(), output.height.toFloat())

    // Flips, turns and straighten keep lengths, so a width in source pixels is the same in the output frame
    fun shown(point: Point): Point = sourceToOutput(point, imageSize, transform)
    return paths.any { path ->
        if (path.sweepsSquare(ruler)) {
            path.sweep().any { frame.overlaps(it.corners().map(::shown)) }
        } else {
            path.copy(points = path.points.map(::shown)).lineShowsIn(frame)
        }
    }
}

/** A line drawn at a width is a rectangle along each of its segments, and with round caps a disc on each point. */
private fun StrokePath.lineShowsIn(frame: Rect): Boolean =
    (caps == EndCaps.Round && points.any { frame.distanceTo(it) < width / 2f }) ||
        points.zipWithNext().any { (a, b) -> a != b && frame.overlaps(segmentCorners(a, b, width)) }

private fun segmentCorners(
    a: Point,
    b: Point,
    width: Float,
): List<Point> {
    val along = b - a
    val side = Point(-along.y, along.x) * (width / 2f / a.distanceTo(b))
    return listOf(a + side, b + side, b - side, a - side)
}

private fun Rect.distanceTo(point: Point): Float = hypot(point.x - point.x.coerceIn(left, right), point.y - point.y.coerceIn(top, bottom))

/** True when the polygon through [corners] shares some area with this rectangle. */
private fun Rect.overlaps(corners: List<Point>): Boolean {
    val inside =
        corners
            .cut { it.x - left }
            .cut { right - it.x }
            .cut { it.y - top }
            .cut { bottom - it.y }
    return doubleSignedArea(inside) != 0.0
}

/** The part of the polygon where [depth], which is linear in the point, is not negative. */
private fun List<Point>.cut(depth: (Point) -> Float): List<Point> {
    val kept = mutableListOf<Point>()
    for (i in indices) {
        val a = this[i]
        val b = this[(i + 1) % size]
        val from = depth(a)
        val to = depth(b)
        if (from >= 0f) kept += a
        if ((from < 0f && to > 0f) || (from > 0f && to < 0f)) kept += a + (b - a) * (from / (from - to))
    }
    return kept
}
