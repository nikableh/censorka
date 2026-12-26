package moe.nikableh.censorka.render

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Stretch
import moe.nikableh.censorka.domain.geometry.plain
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

fun List<StrokePath>.geometry(scale: Float? = null): List<StrokeGeometry> {
    val pieces = mutableListOf<StrokeGeometry>()
    var run = mutableListOf(first())

    fun StrokePath.isThin() = scale != null && longerSide * scale < SURE_WIDTH

    fun close() {
        val first = run.first()
        val path = Path()
        val stretch = first.stretch
        if (scale != null) {
            // All a thin brush covers, and what one stretched thin has to cover beside its own shape
            val pixels = Path()
            for (stroke in run) if (stroke.width * scale < SURE_WIDTH) pixels.addPixels(stroke, scale)
            if (!pixels.isEmpty) pieces += StrokeGeometry.Fill(pixels, first.erases)
            if (first.isThin()) return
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
            val points = stroke.plain.points
            points.firstOrNull()?.let { path.moveTo(it.x, it.y) }
            // A round cap on a single point draws a dot only with a segment to cap
            if (points.size == 1) path.lineTo(points[0].x, points[0].y)
            for (i in 1 until points.size) path.lineTo(points[i].x, points[i].y)
        }
        pieces +=
            if (stretch == null) {
                StrokeGeometry.Line(path, first.erases, first.width)
            } else {
                StrokeGeometry.Fill(path.drawnWide(first.width).also { it.transform(stretch.matrix()) }, first.erases)
            }
    }

    fun StrokePath.drawsLike(other: StrokePath) =
        when {
            erases != other.erases || isThin() != other.isThin() -> false
            isThin() -> true
            else -> caps == other.caps && ((width == other.width && stretch == other.stretch) || caps == EndCaps.Flat)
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

private val StrokePath.longerSide: Float get() = width * (stretch?.times ?: 1f)

/** The pixels [stroke] runs through, and those a stretched brush lies on along its longer side at either end. */
private fun Path.addPixels(
    stroke: StrokePath,
    scale: Float,
) {
    val points = stroke.points
    addPixels(points, scale)
    val stretch = stroke.stretch ?: return
    // The outer pixels lie half a pixel inside the brush
    val reach = max(0f, stroke.longerSide - 1 / scale) / 2f
    val side = Point(reach, 0f).turned(stretch.degrees)
    for (end in setOf(points.first(), points.last())) addPixels(listOf(end - side, end, end + side), scale)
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

/** The outline of what this line covers at [width] with round caps. */
private fun Path.drawnWide(width: Float): Path {
    val pen =
        Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = width * FINE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    val fine = Path().also { transform(Matrix().apply { setScale(FINE, FINE) }, it) }
    val outline = Path().also { pen.getFillPath(fine, it) }
    return outline.apply { transform(Matrix().apply { setScale(1 / FINE, 1 / FINE) }) }
}

private fun Stretch.matrix(): Matrix {
    val x = map(Point(1f, 0f))
    val y = map(Point(0f, 1f))
    return Matrix().apply { setValues(floatArrayOf(x.x, y.x, 0f, x.y, y.y, 0f, 0f, 0f, 1f)) }
}

/** Skia rounds the curves of an outline to a fraction of a pixel, which a stretch would make a corner anyone sees. */
private const val FINE = 16f
