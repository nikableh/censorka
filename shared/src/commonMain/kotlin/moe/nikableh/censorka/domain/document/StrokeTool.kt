package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerStroke
import moe.nikableh.censorka.domain.geometry.SnapTargets
import moe.nikableh.censorka.domain.geometry.rulerDirection
import moe.nikableh.censorka.domain.geometry.rulerStroke
import kotlin.math.PI
import kotlin.math.atan2

/**
 * What the brush tool draws with. A null [style] is the eraser. With a [ruler] the finger's line is locked to it. The
 * canvas and the ViewModel both draw through [Document.drawStroke], so the stroke on screen is the one recorded.
 */
data class StrokeTool(
    val brush: Brush,
    val style: RedactionStyle?,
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

    /** How far clockwise from the source axes the square of flat caps is turned: along the ruler, or not at all. */
    fun stampDegrees(document: Document): Float {
        if (ruler == null) return 0f
        val along = rulerDirection(ruler.degrees, document.imageSize, document.transform)
        return along.degrees()
    }
}

/**
 * This document with the finger's line through [points] drawn by [tool]: a brush stroke, or a bar with the ruler on, as
 * [draw] places it, or an erase as [erase] does. Null when nothing is drawn. Points already locked to the ruler lock to
 * themselves.
 */
fun Document.drawStroke(
    points: List<Point>,
    tool: StrokeTool,
    current: CurrentLayer,
): Drawn? {
    val line = if (tool.ruler == null) points else tool.ruler.lock(points, this).points
    if (line.isEmpty() || line.any { !it.isFinite }) return null
    val width = tool.brush.imageWidth(imageSize)
    if (tool.style == null) {
        return erase(eraser(line, width, tool.brush.caps, locked = tool.ruler != null, tool.stampDegrees(this)), current)
    }
    // A tap on the ruler leaves one square, which lies along it as a bar would. A longer bar has no square to turn
    val degrees = if (line.size == 1) tool.stampDegrees(this) else 0f
    val path = StrokePath(line, width, tool.brush.caps, tool.style, degrees)
    return draw(LayerShape.Stroke(listOf(path), ruler = tool.ruler != null), current)
}

/**
 * The erase along [line]. One [locked] to the ruler erases what a bar there would cover. A bar's flat caps end at its ends,
 * while a brush stroke's reach half a width past them, so the ends move in and the stamp turns along the line.
 */
private fun eraser(
    line: List<Point>,
    width: Float,
    caps: EndCaps,
    locked: Boolean,
    tapDegrees: Float,
): StrokePath {
    if (!locked || caps == EndCaps.Round || line.size < 2) return StrokePath(line, width, caps, style = null, stampDegrees = tapDegrees)
    val (from, to) = line
    val along = to - from
    val inset = along * (minOf(width / from.distanceTo(to), 1f) / 2f)
    return StrokePath(listOf(from + inset, to - inset), width, caps, style = null, stampDegrees = along.degrees())
}

/** The way this vector points, clockwise from the x axis. */
private fun Point.degrees(): Float = (atan2(y, x) * 180.0 / PI).toFloat()
