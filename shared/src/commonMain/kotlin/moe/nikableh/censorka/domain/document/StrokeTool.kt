package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerStroke
import moe.nikableh.censorka.domain.geometry.SnapTargets
import moe.nikableh.censorka.domain.geometry.rulerStroke

/**
 * What the brush tool draws with. With a [ruler] the finger's line is locked to it. The canvas and the ViewModel both
 * draw through [Document.drawStroke], so the stroke on screen is the one recorded.
 */
data class StrokeTool(
    val brush: Brush,
    val style: RedactionStyle,
    val ruler: Ruler? = null,
) {
    /** The ruler at [degrees] and what a stroke's ends snap to within [tolerance] image pixels. */
    data class Ruler(
        val degrees: Float,
        val targets: SnapTargets = SnapTargets.None,
        val tolerance: Float = 0f,
    ) {
        fun lock(
            points: List<Point>,
            document: Document,
        ): RulerStroke = rulerStroke(points, degrees, document.imageSize, document.transform, targets, tolerance)
    }
}

/**
 * This document with the finger's line through [points] drawn by [tool]: a brush stroke, or a bar with the ruler on, as
 * [draw] places it. Null when nothing is drawn. Points already locked to the ruler lock to themselves.
 */
fun Document.drawStroke(
    points: List<Point>,
    tool: StrokeTool,
    current: CurrentLayer,
): Drawn? {
    val line = if (tool.ruler == null) points else tool.ruler.lock(points, this).points
    if (line.isEmpty() || line.any { !it.isFinite }) return null
    val width = tool.brush.imageWidth(imageSize)
    return draw(LayerShape.Stroke.single(line, width, tool.brush.caps, ruler = tool.ruler != null, style = tool.style), current)
}
