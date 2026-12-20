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
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerShape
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
 * Frame 8's edge of an area being drawn: a white dashed line on an ink keyline. [path] is in source pixels and
 * [sourceToScreen] maps it, so the lines keep their width at any zoom.
 */
fun DrawScope.drawAreaOutline(
    path: Path,
    sourceToScreen: Matrix,
) = drawDashedEdge(Path().apply { addPath(path) }.also { it.transform(sourceToScreen) })

/** Frame 8's dashed white line on an ink keyline along [path], which is on screen. */
private fun DrawScope.drawDashedEdge(path: Path) {
    val overlay = OverlayColors
    drawPath(path, overlay.ink, style = Stroke(Strokes.thick.toPx() + Strokes.hairline.toPx()))
    drawPath(
        path,
        overlay.paper,
        style = Stroke(Strokes.overlayKeyline.toPx(), pathEffect = dashes(ComponentSizes.editOutlineDash, ComponentSizes.editOutlineGap)),
    )
}

/**
 * A selected polygon whose corners are being edited: its edge as frame 8 draws an area, accent knobs on the
 * [corners] and paper knobs on the [middles] of the sides that take one, and frame 8's closing ring around the
 * [marked] corner, the one Remove corner takes. All points are on screen.
 */
fun DrawScope.drawCornerOutline(
    corners: List<Offset>,
    middles: List<Offset>,
    marked: Int? = null,
) {
    closedPath(corners)?.let { drawDashedEdge(it) }
    val radius = ComponentSizes.editHandleLayer.toPx() / 2
    val line = Strokes.regular.toPx()
    middles.forEach { knob(it, radius, OverlayColors.paper, line) }
    corners.forEach { knob(it, radius, OverlayColors.accent, line) }
    corners.getOrNull(marked ?: -1)?.let { drawRing(it) }
}

/** Frame 8's accent ring with an ink keyline, which marks one corner. */
private fun DrawScope.drawRing(center: Offset) {
    val ring = OneOffSizes.closeRing.toPx() / 2
    drawCircle(OverlayColors.ink, ring, center, style = Stroke(OneOffSizes.closeRingKeyline.toPx()))
    drawCircle(OverlayColors.accent, ring, center, style = Stroke(OneOffSizes.closeRingLine.toPx()))
}

/**
 * Frame 8's polygon in progress: the placed corners joined by a dashed line, a dotted line from the last corner to the
 * finger, a ring on the first corner where the polygon closes and accent knobs on the rest.
 */
fun DrawScope.drawPolygonDraft(
    corners: List<Offset>,
    finger: Offset?,
) {
    if (corners.isEmpty()) return
    val overlay = OverlayColors
    if (corners.size > 1) {
        drawDashedEdge(Path().apply { corners.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } })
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
    drawRing(corners.first())
    corners.drop(1).forEach { knob(it, ComponentSizes.editHandleCorner.toPx() / 2, overlay.accent, Strokes.regular.toPx()) }
}

/**
 * Frame 10's outline around a selected layer: a white line at [corners] with an ink line at [keyline] just outside
 * it, and accent knobs on the handles. Both outlines are four corners on screen.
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

/** Frame 23's outline on a layer a template added: a dashed accent line with an ink keyline outside it. */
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

/** Frame 18's guide through both snapped features, accent on an ink keyline, with a diamond at each end. */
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
 * A layer at [shape] while a drag changes it, over the preview rendered without it, in [paint] at its preview
 * [opacity]. [paint] is the layer's own style, or a translucent stand-in while its effect renders.
 */
fun DrawScope.drawLiveLayer(
    shape: LayerShape,
    paint: StrokePaint,
    opacity: Float,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
) {
    clipPath(imageOutline(outputSize, outputToScreen)) {
        when (shape) {
            is LayerShape.Stroke -> {
                drawStroke(
                    shape.points,
                    StrokeLook(shape.width, shape.caps, paint, shape.ruler),
                    sourceToScreen,
                    outputSize,
                    outputToScreen,
                    opacity,
                )
            }

            is LayerShape.Region -> {
                drawPainted(regionPath(shape.parts), Fill, paint, sourceToScreen, outputSize, outputToScreen, opacity)
            }
        }
    }
}

/**
 * A new area at [area] in source pixels, in [paint] as a stroke in progress shows it, inside the image, since the
 * renderer draws nothing outside it.
 */
fun DrawScope.drawLiveArea(
    area: RegionPrimitive,
    paint: StrokePaint,
    sourceToScreen: Matrix,
    outputSize: ImageSize,
    outputToScreen: Matrix,
) = clipPath(imageOutline(outputSize, outputToScreen)) {
    drawPainted(area.path(), Fill, paint, sourceToScreen, outputSize, outputToScreen)
}

/** The image's edge on screen. */
private fun imageOutline(
    outputSize: ImageSize,
    outputToScreen: Matrix,
): Path =
    Path()
        .apply {
            addRect(Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat()))
        }.also { it.transform(outputToScreen) }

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
