package moe.nikableh.censorka.render

import android.graphics.Path
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.sweep
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** How android.graphics draws a stroke, in source pixels. The mask and the editor's live drawing both use this. */
sealed interface StrokeGeometry {
    val path: Path

    /** Takes away what the pieces before it drew. */
    val erases: Boolean

    /** Fill [path] with the default nonzero rule. */
    class Fill(
        override val path: Path,
        override val erases: Boolean,
    ) : StrokeGeometry

    /** Stroke the centre line [path] at [width] with round caps and joins. */
    class Line(
        override val path: Path,
        override val erases: Boolean,
        val width: Float,
    ) : StrokeGeometry
}

/**
 * One piece for each run of paths that draw alike, in order. Paths of one piece share a contour set, so a piece paints
 * each path once and overlaps stay one coat. A layer whose paths share width and caps is one piece.
 *
 * Without antialiasing a path under [SURE_WIDTH] pixels can pass between the middles of the pixels and cover none. Give
 * the [scale] it is drawn at, in pixels per source pixel, and such a path comes as the pixels it runs
 * through. Leave it out for smooth drawing.
 */
fun LayerShape.Stroke.geometry(scale: Float? = null): List<StrokeGeometry> = paths.geometry(scale)

internal fun List<StrokePath>.geometry(scale: Float?): List<StrokeGeometry> {
    val pieces = mutableListOf<StrokeGeometry>()
    var run = mutableListOf(first())

    fun StrokePath.isThin() = scale != null && width * scale < SURE_WIDTH

    fun close() {
        val first = run.first()
        val path = Path()
        if (scale != null && first.isThin()) {
            for (stroke in run) path.addPixels(stroke.points, scale)
            pieces += StrokeGeometry.Fill(path, first.erases)
            return
        }
        if (first.caps == EndCaps.Flat) {
            for (polygon in run.flatMap { it.sweep() }) {
                path.moveTo(polygon[0], polygon[1])
                for (i in 2 until polygon.size step 2) path.lineTo(polygon[i], polygon[i + 1])
                path.close()
            }
            pieces += StrokeGeometry.Fill(path, first.erases)
            return
        }
        for (stroke in run) {
            val points = stroke.points
            points.firstOrNull()?.let { path.moveTo(it.x, it.y) }
            // A round cap on a single point draws a dot only with a segment to cap
            if (points.size == 1) path.lineTo(points[0].x, points[0].y)
            for (i in 1 until points.size) path.lineTo(points[i].x, points[i].y)
        }
        pieces += StrokeGeometry.Line(path, first.erases, first.width)
    }

    fun StrokePath.drawsLike(other: StrokePath) =
        when {
            erases != other.erases || isThin() != other.isThin() -> false
            isThin() -> true
            else -> caps == other.caps && (width == other.width || caps == EndCaps.Flat)
        }
    for (next in drop(1)) {
        if (next.drawsLike(run.first())) {
            run += next
        } else {
            close()
            run = mutableListOf(next)
        }
    }
    close()
    return pieces
}

/**
 * Squares over a line one pixel thick through the pixels that [points] lie in. A straight line runs from the first pixel
 * to the last alone, so it keeps its angle.
 */
private fun Path.addPixels(
    points: List<Point>,
    scale: Float,
) {
    if (points.isEmpty()) return
    val corners = if (points.areStraight(TOLERANCE / scale)) listOf(points.first(), points.last()) else points

    fun pixel(at: Point) = floor(at.x * scale).toInt() to floor(at.y * scale).toInt()

    fun fill(
        x: Int,
        y: Int,
    ) = addRect(x / scale, y / scale, (x + 1) / scale, (y + 1) / scale, Path.Direction.CW)
    var (x, y) = pixel(corners[0])
    fill(x, y)
    for (corner in corners.drop(1)) {
        val (toX, toY) = pixel(corner)
        val steps = max(abs(toX - x), abs(toY - y))
        for (step in 1..steps) {
            val on = step / steps.toFloat()
            fill(x + ((toX - x) * on).roundToInt(), y + ((toY - y) * on).roundToInt())
        }
        x = toX
        y = toY
    }
}

/** Whether every point lies within [tolerance] of the line from the first to the last, none of them past its ends. */
private fun List<Point>.areStraight(tolerance: Float): Boolean {
    val start = first()
    val along = last() - start
    val length = hypot(along.x, along.y)
    if (length == 0f) return all { hypot(it.x - start.x, it.y - start.y) <= tolerance }
    return all {
        val from = it - start
        val on = (from.x * along.x + from.y * along.y) / length
        abs(from.x * along.y - from.y * along.x) / length <= tolerance && on >= -tolerance && on <= length + tolerance
    }
}

/** A stroke this wide in output pixels, the diagonal of one, covers the middle of a pixel wherever it lies. */
private const val SURE_WIDTH = 1.4143f

/** In output pixels. Covers the rounding of points that were turned or moved. */
private const val TOLERANCE = 0.05f
