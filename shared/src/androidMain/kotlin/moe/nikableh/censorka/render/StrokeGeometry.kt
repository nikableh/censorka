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
 */
fun LayerShape.Stroke.geometry(): List<StrokeGeometry> = paths.geometry()

fun List<StrokePath>.geometry(): List<StrokeGeometry> {
    val pieces = mutableListOf<StrokeGeometry>()
    var run = mutableListOf(first())

    fun close() {
        val first = run.first()
        val path = Path()
        val stretch = first.stretch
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
    for (next in drop(1)) {
        val last = run.first()
        val alike =
            next.erases == last.erases && next.caps == last.caps &&
                ((next.width == last.width && next.stretch == last.stretch) || next.caps == EndCaps.Flat)
        if (alike) {
            run += next
        } else {
            close()
            run = mutableListOf(next)
        }
    }
    close()
    return pieces
}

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
