package moe.nikableh.censorka.render

import android.graphics.Paint
import android.graphics.Path
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.sweep
import moe.nikableh.censorka.domain.geometry.sweepsSquare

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

    /** Stroke the centre line [path] at [width] with [cap] and round joins. */
    class Line(
        override val path: Path,
        override val erases: Boolean,
        val width: Float,
        val cap: Paint.Cap,
    ) : StrokeGeometry
}

/**
 * One piece for each run of paths that draw alike, in order. Paths of one piece share a contour set, so a piece paints
 * each path once and overlaps stay one coat. A layer whose paths share width and caps is one piece.
 */
fun LayerShape.Stroke.geometry(): List<StrokeGeometry> = paths.geometry(ruler)

/** The pieces of these paths, which a [ruler] drew or a finger. */
internal fun List<StrokePath>.geometry(ruler: Boolean): List<StrokeGeometry> {
    val pieces = mutableListOf<StrokeGeometry>()
    var run = mutableListOf(first())

    fun close() {
        val first = run.first()
        val path = Path()
        if (first.sweepsSquare(ruler)) {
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
        pieces += StrokeGeometry.Line(path, first.erases, first.width, if (first.caps == EndCaps.Round) Paint.Cap.ROUND else Paint.Cap.BUTT)
    }
    for (next in drop(1)) {
        val last = run.first()
        val alike =
            next.erases == last.erases && next.caps == last.caps && next.sweepsSquare(ruler) == last.sweepsSquare(ruler) &&
                (next.width == last.width || next.sweepsSquare(ruler))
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
