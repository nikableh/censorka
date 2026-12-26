package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.SnapFrame
import moe.nikableh.censorka.domain.geometry.alongRuler
import kotlin.math.floor
import kotlin.math.roundToInt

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
 * the edge and reach half the width to it as round ones do. A brush one pixel wide draws the pixels under the finger, see
 * [pixelPath].
 */
fun Document.strokePath(
    points: List<Point>,
    tool: StrokeTool,
): StrokePath {
    val width = tool.brush.imageWidth(imageSize)
    // The size the brush's row shows, since a percent kept from another image can come to a pixel and a bit
    val onePixel = width.roundToInt() == 1
    val ruler = tool.ruler
    if (ruler == null) return if (onePixel) pixelPath(points, tool.style) else StrokePath(points, width, tool.brush.caps, tool.style)
    val frame = SnapFrame.ruler(ruler.degrees, imageSize, transform)
    val along = alongRuler(points, frame, ruler.place, width / 2)
    if (onePixel) {
        // A line along the ruler keeps its angle, which steps from pixel to pixel would lose
        val path = pixelPath(along, tool.style)
        return if (path.points.size == 1) path else path.copy(points = along)
    }
    return StrokePath(along, width, tool.brush.caps, tool.style, frame.degrees)
}

/**
 * One pixel wide through the middles of the pixels [points] lie in, so a tap covers the pixel under the finger and no
 * other. Between two middles it could miss both, as a pixel is covered by its middle alone. Its caps are round whatever the
 * brush has. One pixel looks the same with either, and flat ones would fill the steps of a slanted line.
 */
private fun pixelPath(
    points: List<Point>,
    style: RedactionStyle?,
): StrokePath {
    val middles = points.map { Point(floor(it.x) + 0.5f, floor(it.y) + 0.5f) }
    return StrokePath(middles.filterIndexed { i, middle -> i == 0 || middle != middles[i - 1] }, 1f, EndCaps.Round, style)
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
