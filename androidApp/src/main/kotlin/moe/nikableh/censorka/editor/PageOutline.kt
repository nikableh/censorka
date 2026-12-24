package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Perspective
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Strokes

/**
 * Frame 12d's outline through the four [corners] on screen: thirds in the page's own perspective, a white edge, a bar just
 * outside the middle of each side with room for one between the corners' [reach], and accent knobs. The [held] corner has
 * no knob, so the magnifier and the finger show what lies under it.
 */
internal fun DrawScope.drawPageOutline(
    corners: List<Offset>,
    held: Int?,
    reach: Float,
) {
    val overlay = OverlayColors
    val grid = Perspective.between(PageCorners.whole(GRID).points, corners.map(Offset::toPoint))

    fun at(
        x: Int,
        y: Int,
    ) = grid.map(Offset(x.toFloat(), y.toFloat()).toPoint()).toOffset()
    val hairline = Strokes.hairline.toPx()
    for (i in 1 until GRID.width) {
        drawLine(overlay.paperSoft, at(i, 0), at(i, GRID.height), hairline)
        drawLine(overlay.paperSoft, at(0, i), at(GRID.width, i), hairline)
    }
    drawPath(outlinePath(corners), overlay.paper, style = Stroke(Strokes.overlayKeyline.toPx(), join = StrokeJoin.Round))

    val thick = ComponentSizes.cropHandleThickness.toPx()
    val middle = corners.reduce(Offset::plus) / corners.size.toFloat()
    corners.indices.forEach { i ->
        val a = corners[i]
        val b = corners[(i + 1) % corners.size]
        val length = (b - a).getDistance()
        if (length < reach * 3) return@forEach
        val along = (b - a) / length
        val across = Offset(along.y, -along.x)
        val outward = if ((a - middle).dot(across) > 0) across else -across
        val centre = (a + b) / 2f + outward * (thick / 2)
        // The round ends add half the thickness each
        val half = along * ((ComponentSizes.cropSideLength.toPx() - thick) / 2)
        drawLine(overlay.paper, centre - half, centre + half, thick, StrokeCap.Round)
    }
    corners.forEachIndexed { i, corner ->
        if (i != held) drawKnob(corner, ComponentSizes.editHandleCorner.toPx() / 2, overlay.accent, Strokes.regular.toPx())
    }
}

/** What to keep system back away from in the Corners step: [reach] round each corner and the middle of each side. */
internal fun pageExclusions(
    corners: List<Offset>,
    reach: Float,
): List<Rect> =
    corners.indices
        .flatMap { i ->
            listOf(corners[i], (corners[i] + corners[(i + 1) % corners.size]) / 2f)
        }.map { Rect(it, reach) }

private fun Offset.dot(other: Offset): Float = x * other.x + y * other.y

private val GRID = ImageSize(3, 3)
