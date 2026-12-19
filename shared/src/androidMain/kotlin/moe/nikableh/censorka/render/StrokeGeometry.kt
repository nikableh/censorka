package moe.nikableh.censorka.render

import android.graphics.Paint
import android.graphics.Path
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.squareSweep
import moe.nikableh.censorka.domain.geometry.sweepsSquare

/** How android.graphics draws a stroke, in source pixels. The mask and the editor's live drawing both use this. */
sealed interface StrokeGeometry {
    val path: Path

    /** Fill [path] with the default nonzero rule. */
    class Fill(
        override val path: Path,
    ) : StrokeGeometry

    /** Stroke the centre line [path] at the stroke's width with [cap] and round joins. */
    class Line(
        override val path: Path,
        val cap: Paint.Cap,
    ) : StrokeGeometry
}

fun LayerShape.Stroke.geometry(): StrokeGeometry {
    val path = Path()
    if (sweepsSquare()) {
        for (polygon in paths.flatMap { squareSweep(it, width) }) {
            path.moveTo(polygon[0], polygon[1])
            for (i in 2 until polygon.size step 2) path.lineTo(polygon[i], polygon[i + 1])
            path.close()
        }
        return StrokeGeometry.Fill(path)
    }
    // One contour per path, so a stroke paints each path once and overlaps stay one coat
    for (points in paths) {
        points.firstOrNull()?.let { path.moveTo(it.x, it.y) }
        // A round cap on a single point draws a dot only with a segment to cap
        if (points.size == 1) path.lineTo(points[0].x, points[0].y)
        for (i in 1 until points.size) path.lineTo(points[i].x, points[i].y)
    }
    return StrokeGeometry.Line(path, if (caps == EndCaps.Round) Paint.Cap.ROUND else Paint.Cap.BUTT)
}
