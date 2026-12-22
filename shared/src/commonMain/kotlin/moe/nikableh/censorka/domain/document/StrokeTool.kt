package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point

/**
 * What the brush tool draws with. A null [style] is the eraser. The canvas and the ViewModel both draw through
 * [Document.drawStroke], so the stroke on screen is the one recorded.
 */
data class StrokeTool(
    val brush: Brush,
    val style: RedactionStyle?,
)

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
    val path = StrokePath(points, tool.brush.imageWidth(imageSize), tool.brush.caps, tool.style)
    return if (path.erases) erase(path, current) else draw(LayerShape.Stroke(listOf(path)), current)
}
