package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** One primitive's outline in source pixels. Lassos and polygons fill by nonzero winding, as the renderer does. */
fun RegionPrimitive.path(): Path =
    when (this) {
        is RegionPrimitive.Rectangle -> {
            polygonPath(rectangleCorners(center, width, height, rotationDegrees))
        }

        is RegionPrimitive.Ellipse -> {
            Path().apply {
                addOval(Rect(Offset(center.x - width / 2, center.y - height / 2), Size(width, height)))
                if (rotationDegrees != 0f) {
                    transform(
                        Matrix().apply {
                            translate(center.x, center.y)
                            rotateZ(rotationDegrees)
                            translate(-center.x, -center.y)
                        },
                    )
                }
            }
        }

        is RegionPrimitive.Lasso -> {
            polygonPath(points)
        }

        is RegionPrimitive.Polygon -> {
            polygonPath(points)
        }
    }

/** A region in source pixels: each Add part joined and each Subtract part cut, in order. */
fun regionPath(parts: List<RegionPart>): Path {
    var result = Path()
    for (part in parts) {
        val next = Path()
        next.op(result, part.primitive.path(), if (part.op == CombineOp.Add) PathOperation.Union else PathOperation.Difference)
        result = next
    }
    return result
}

fun rectangleCorners(
    center: Point,
    width: Float,
    height: Float,
    degrees: Float,
): List<Point> {
    val radians = degrees * PI / 180.0
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()
    return listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (sx, sy) ->
        val x = sx * width / 2
        val y = sy * height / 2
        Point(center.x + x * c - y * s, center.y + x * s + y * c)
    }
}

private fun polygonPath(points: List<Point>): Path =
    Path().apply {
        points.firstOrNull()?.let { moveTo(it.x, it.y) }
        points.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }

fun Matrix.map(point: Point): Offset = map(Offset(point.x, point.y))

/**
 * Frame 9's live selection: lime at a quarter inside, then a white dashed line on an ink keyline. [path] is in source
 * pixels and [sourceToScreen] maps it, so the lines keep their width at any zoom.
 */
fun DrawScope.drawSelectionOutline(
    path: Path,
    sourceToScreen: Matrix,
    filled: Boolean = true,
) {
    val overlay = OverlayColors
    // addPath copies the outlines but not the fill type, and a region with a hole may need even-odd
    val screen =
        Path().apply {
            addPath(path)
            fillType = path.fillType
            transform(sourceToScreen)
        }
    if (filled) drawPath(screen, overlay.accentFill)
    drawPath(screen, overlay.ink, style = Stroke(Strokes.thick.toPx() + Strokes.hairline.toPx()))
    drawPath(
        screen,
        overlay.paper,
        style = Stroke(Strokes.overlayKeyline.toPx(), pathEffect = dashes(ComponentSizes.editOutlineDash, ComponentSizes.editOutlineGap)),
    )
}

/** Frame 9's handles: a lime knob at each corner and a small white one in the middle of each side. */
fun DrawScope.drawSelectionHandles(
    corners: List<Offset>,
    sides: List<Offset>,
) {
    val overlay = OverlayColors
    val keyline = Strokes.regular.toPx()
    sides.forEach { knob(it, ComponentSizes.editHandleSide.toPx() / 2, overlay.paper, keyline) }
    corners.forEach { knob(it, ComponentSizes.editHandleCorner.toPx() / 2, overlay.accent, keyline) }
}

/**
 * Frame 8's polygon in progress: the placed corners joined by a dashed line, a dotted line from the last corner to the
 * finger, a ring on the first corner where the polygon closes and lime knobs on the rest.
 */
fun DrawScope.drawPolygonDraft(
    corners: List<Offset>,
    finger: Offset?,
) {
    if (corners.isEmpty()) return
    val overlay = OverlayColors
    if (corners.size > 1) {
        val path = Path().apply { corners.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(path, overlay.ink, style = Stroke(Strokes.thick.toPx() + Strokes.hairline.toPx()))
        drawPath(
            path,
            overlay.paper,
            style =
                Stroke(
                    Strokes.overlayKeyline.toPx(),
                    pathEffect = dashes(ComponentSizes.editOutlineDash, ComponentSizes.editOutlineGap),
                ),
        )
    }
    if (finger != null) {
        val last = corners.last()
        drawLine(overlay.ink, last, finger, Strokes.thick.toPx() + Strokes.hairline.toPx() / 2)
        drawLine(
            overlay.paper,
            last,
            finger,
            Strokes.overlayKeyline.toPx(),
            pathEffect = dashes(Spacing.s2, ComponentSizes.editOutlineGap),
        )
    }
    val first = corners.first()
    val ring = OneOffSizes.closeRing.toPx() / 2
    drawCircle(overlay.ink, ring, first, style = Stroke(OneOffSizes.closeRingKeyline.toPx()))
    drawCircle(overlay.accent, ring, first, style = Stroke(OneOffSizes.closeRingLine.toPx()))
    corners.drop(1).forEach { knob(it, ComponentSizes.editHandleCorner.toPx() / 2, overlay.accent, Strokes.regular.toPx()) }
}

/**
 * Frame 10's outline around a selected layer: a white line at [corners] with an ink line at [keyline] just outside
 * it, and lime knobs on the handles. Both outlines are four corners on screen.
 */
fun DrawScope.drawLayerOutline(
    corners: List<Offset>,
    keyline: List<Offset>,
    handles: List<Offset>,
) {
    val overlay = OverlayColors
    val line = Strokes.regular.toPx()
    closedPath(keyline)?.let { drawPath(it, overlay.ink, style = Stroke(line)) }
    closedPath(corners)?.let { drawPath(it, overlay.paper, style = Stroke(line)) }
    handles.forEach { knob(it, ComponentSizes.editHandleLayer.toPx() / 2, overlay.accent, line) }
}

/** Frame 23's outline on a layer a template added: a dashed lime line with an ink keyline outside it. */
fun DrawScope.drawReviewOutline(
    corners: List<Offset>,
    keyline: List<Offset>,
) {
    val overlay = OverlayColors
    closedPath(keyline)?.let { drawPath(it, overlay.ink, style = Stroke(Strokes.overlayKeyline.toPx())) }
    closedPath(corners)?.let {
        drawPath(
            it,
            overlay.accent,
            style = Stroke(Strokes.regular.toPx(), pathEffect = dashes(ComponentSizes.editOutlineDash, ComponentSizes.editOutlineGap)),
        )
    }
}

private fun closedPath(corners: List<Offset>): Path? {
    if (corners.size < 2) return null
    return Path().apply {
        corners.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }
}

/** Frame 18's guide through both snapped features, lime on an ink keyline, with a diamond at each end. */
fun DrawScope.drawSnapGuide(
    start: Offset,
    end: Offset,
) {
    val overlay = OverlayColors
    val span = end - start
    val length = span.getDistance()
    val line = Strokes.regular.toPx()
    if (length > 0f) {
        val reach = span / length * Spacing.s20.toPx()
        drawLine(overlay.ink, start - reach, end + reach, line + Strokes.hairline.toPx() * 2)
        drawLine(overlay.accent, start - reach, end + reach, line)
    }
    val side = OneOffSizes.snapDiamond.toPx()
    listOf(start, end).distinct().forEach { point ->
        rotate(DIAMOND, point) {
            drawRect(overlay.accent, point - Offset(side / 2, side / 2), Size(side, side))
            drawRect(overlay.ink, point - Offset(side / 2, side / 2), Size(side, side), style = Stroke(Strokes.overlayKeyline.toPx()))
        }
    }
}

/**
 * A layer at [shape] while a drag changes it, over the preview rendered without it. Solid colours are exact, the
 * effects draw in [stand] until the preview renders them, as a stroke in progress does.
 */
fun DrawScope.drawLiveLayer(
    layer: Layer,
    shape: LayerShape,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    stand: Color,
) {
    if (layer.hidden) return
    val style = layer.style
    val colour = (if (style is RedactionStyle.Solid) Color(OPAQUE or style.rgb) else stand).copy(alpha = layer.previewOpacity)
    val image =
        Path()
            .apply {
                addRect(Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat()))
            }.also { it.transform(outputToScreen) }
    clipPath(image) {
        when (shape) {
            is LayerShape.Stroke -> {
                drawStroke(
                    shape.points,
                    StrokeLook(shape.width, shape.caps, StrokePaint.Solid(colour), shape.ruler),
                    sourceToScreen,
                    outputSize,
                    outputToScreen,
                )
            }

            is LayerShape.Region -> {
                drawPath(regionPath(shape.parts).also { it.transform(sourceToScreen) }, colour)
            }
        }
    }
}

private fun DrawScope.knob(
    centre: Offset,
    radius: Float,
    fill: Color,
    keyline: Float,
) {
    drawCircle(fill, radius, centre)
    drawCircle(OverlayColors.ink, radius - keyline / 2, centre, style = Stroke(keyline))
}

private fun DrawScope.dashes(
    dash: Dp,
    gap: Dp,
): PathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx()))

private const val DIAMOND = 45f
private const val OPAQUE = 0xFF000000.toInt()
