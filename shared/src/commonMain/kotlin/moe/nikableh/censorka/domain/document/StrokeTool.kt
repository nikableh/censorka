package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.SnapFrame
import moe.nikableh.censorka.domain.geometry.alongRuler

/**
 * What the brush tool draws with. A null [style] is the eraser, and a null [ruler] is the ruler off. The canvas and the
 * ViewModel both draw through [Document.drawStroke], so the stroke on screen is the one recorded.
 */
data class StrokeTool(
    val brush: Brush,
    val style: RedactionStyle?,
    val ruler: Ruler? = null,
) {
    /** The ruler at [degrees] on the image as shown, lying at [place]. */
    data class Ruler(
        val degrees: Float,
        val place: RulerPlace,
    )
}

/**
 * The path [tool] draws for the finger's line through [points], which end where the finger is. With the ruler on it
 * stays off the band as [alongRuler] says, and its stamp turns with the ruler, so flat caps leave a clean rectangle along
 * the edge and reach half the width to it as round ones do.
 */
fun Document.strokePath(
    points: List<Point>,
    tool: StrokeTool,
): StrokePath {
    val width = tool.brush.imageWidth(imageSize)
    val ruler = tool.ruler ?: return StrokePath(points, width, tool.brush.caps, tool.style)
    val frame = SnapFrame.ruler(ruler.degrees, imageSize, transform)
    return StrokePath(alongRuler(points, frame, ruler.place, width / 2), width, tool.brush.caps, tool.style, frame.degrees)
}

/**
 * This document with the finger's line through [points] drawn by [tool]: a brush stroke as [draw] places it, or an
 * erase as [erase] does. Null when nothing is drawn.
 */
fun Document.drawStroke(
    points: List<Point>,
    tool: StrokeTool,
    current: CurrentLayer,
): Drawn? {
    if (points.isEmpty() || points.any { !it.isFinite }) return null
    val path = strokePath(points, tool)
    return if (path.erases) erase(path, current) else draw(LayerShape.Stroke(listOf(path)), current)
}
