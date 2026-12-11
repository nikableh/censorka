package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerStroke
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.SpecGaps
import moe.nikableh.censorka.theme.Strokes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Frames 5 to 7 and 18: the ruler over the image, its snap guides and the locked stroke's trail. [locked] is the live
 * stroke locked to the ruler, or null when no stroke is in progress. [showTouch] draws the ring under the finger when
 * no loupe draws it.
 */
@Composable
fun RulerOverlay(
    rulerState: RulerViewState,
    frame: RulerFrame,
    toolState: CanvasToolState,
    locked: RulerStroke?,
    sourceToScreen: Matrix,
    showTouch: Boolean,
    onAngleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(rulerState, frame.angle) { rulerState.onStateAngle(frame.angle) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val overlay = CensorkaTheme.colors.overlay
        val raw = toolState.livePoints.toList()
        val touch = toolState.touch
        Canvas(Modifier.fillMaxSize()) {
            locked?.guides?.forEach { guide ->
                drawGuide(sourceToScreen.map(guide.start.offset()), sourceToScreen.map(guide.end.offset()))
            }
            if (locked != null && raw.size > 1) {
                val trail =
                    Path().apply {
                        raw.forEachIndexed { i, p ->
                            sourceToScreen.map(p.offset()).let {
                                if (i ==
                                    0
                                ) {
                                    moveTo(it.x, it.y)
                                } else {
                                    lineTo(it.x, it.y)
                                }
                            }
                        }
                    }
                drawPath(
                    trail,
                    overlay.ink,
                    style =
                        Stroke(
                            width = Strokes.regular.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(DOT, SpecGaps.trailDotGap.toPx())),
                        ),
                )
                drawLine(
                    overlay.ink,
                    sourceToScreen.map(raw.last().offset()),
                    sourceToScreen.map(locked.points.last().offset()),
                    strokeWidth = Strokes.overlayKeyline.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(SpecGaps.connectorDash.toPx(), SpecGaps.connectorDash.toPx())),
                )
            }
            if (showTouch && touch != null && toolState.drawing) drawTouchMarker(touch)
        }
        val density = LocalDensity.current
        val length = with(density) { hypot(maxWidth.toPx(), maxHeight.toPx()) * 2 }
        val twist = rulerState.twist
        val angle = rulerState.shownAngle(frame.angle)
        val centre = rulerState.screenCentre(frame)
        RulerBand(
            centre = centre,
            length = length,
            degrees = screenDegrees(angle, frame.view),
            angle = angle,
            showControls = twist == null,
            onChipWidth = { rulerState.chipWidth = it },
            onAngleClick = onAngleClick,
        )
        if (twist != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawProtractor(centre, frame.view.rotationDegrees, twist.shown, twist.step)
                twist.fingers.forEach { drawTouchMarker(it) }
            }
            val distance = with(density) { SpecGaps.snapReadoutDistance.toPx() }
            SnapReadout(
                angle = twist.shown,
                snapped = twist.step != null,
                modifier = Modifier.centredAt(centre + direction(frame.view.rotationDegrees - twist.shown) * distance),
            )
        }
    }
}

/** Frame 38's measure: a dashed line between the two points and the angle it would set. */
@Composable
fun MatchAngleOverlay(
    drag: MatchDrag,
    angle: Float?,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val from = drag.fromScreen
            val to = drag.toScreen
            drawLine(overlay.ink, from, to, strokeWidth = Strokes.regular.toPx() * 2)
            drawLine(
                overlay.accent,
                from,
                to,
                strokeWidth = Strokes.regular.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(SpecGaps.matchDash.toPx(), SpecGaps.matchGap.toPx())),
            )
            val radius = SpecGaps.matchDot.toPx() / 2
            listOf(from, to).forEach { point ->
                drawCircle(overlay.accent, radius, point)
                drawCircle(overlay.ink, radius, point, style = Stroke(Strokes.regular.toPx()))
            }
            drawTouchMarker(to)
        }
        if (angle != null) {
            val offset = with(LocalDensity.current) { SpecGaps.matchReadoutOffset.toPx() }
            val line = drag.toScreen - drag.fromScreen
            val length = line.getDistance()
            // The readout sits on the side of the line that faces up the screen
            val normal = if (length == 0f) Offset(0f, -1f) else Offset(line.y, -line.x) / length
            val up = if (normal.y > 0f) -normal else normal
            Surface(
                modifier = Modifier.centredAt((drag.fromScreen + drag.toScreen) / 2f + up * offset).height(Sizes.pill),
                shape = MaterialTheme.shapes.medium,
                color = overlay.accent,
                contentColor = overlay.onAccent,
            ) {
                Box(Modifier.padding(horizontal = Spacing.s10), contentAlignment = Alignment.Center) {
                    Text(text = stringResource(R.string.editor_angle, angle.roundToInt() % 180), style = CensorkaTheme.extras.monoLarge)
                }
            }
        }
    }
}

/** The band of frame 5: translucent ink with ticks along its top edge, the grip, the angle chip and the rotate handle. */
@Composable
private fun RulerBand(
    centre: Offset,
    length: Float,
    degrees: Float,
    angle: Float,
    showControls: Boolean,
    onChipWidth: (Float) -> Unit,
    onAngleClick: () -> Unit,
) {
    val overlay = CensorkaTheme.colors.overlay
    val density = LocalDensity.current
    val height = with(density) { Sizes.bar.roundToPx() }
    Box(
        modifier =
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(length.roundToInt(), height))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place((centre.x - length / 2).roundToInt(), (centre.y - height / 2f).roundToInt())
                    }
                }.graphicsLayer { rotationZ = degrees },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) { drawBand() }
        if (showControls) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s10), verticalAlignment = Alignment.CenterVertically) {
                val move = stringResource(R.string.ruler_move)
                Box(
                    modifier =
                        Modifier
                            .size(Sizes.control)
                            .background(overlay.paperFaint, CircleShape)
                            .semantics { contentDescription = move },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_drag_grip), null, tint = overlay.paper, modifier = Modifier.size(IconSizes.large))
                }
                val whole = angle.roundToInt() % 180
                val description = pluralStringResource(R.plurals.ruler_angle_description, whole, whole)
                Surface(
                    onClick = onAngleClick,
                    modifier =
                        Modifier
                            .height(Sizes.control)
                            .onSizeChanged { onChipWidth(it.width.toFloat()) }
                            .graphicsLayer { rotationZ = -degrees }
                            .semantics { contentDescription = description },
                    shape = CensorkaTheme.extras.chip,
                    color = overlay.accent,
                    contentColor = overlay.onAccent,
                ) {
                    Box(Modifier.padding(horizontal = Spacing.s12), contentAlignment = Alignment.Center) {
                        Text(text = stringResource(R.string.editor_angle, whole), style = CensorkaTheme.extras.monoLarge)
                    }
                }
                val rotate = stringResource(R.string.ruler_rotate)
                Box(
                    modifier =
                        Modifier
                            .size(Sizes.control)
                            .background(overlay.paper, CircleShape)
                            .semantics {
                                contentDescription = rotate
                                role = Role.Button
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_rotate), null, tint = overlay.ink, modifier = Modifier.size(IconSizes.medium))
                }
            }
        }
    }
}

/** Frame 6's readout while twisting: the angle, with a magnet while it snaps. */
@Composable
private fun SnapReadout(
    angle: Float,
    snapped: Boolean,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    Surface(
        modifier = modifier.size(width = SpecGaps.snapReadoutWidth, height = Sizes.control),
        shape = MaterialTheme.shapes.large,
        color = overlay.accent,
        contentColor = overlay.onAccent,
        shadowElevation = Elevations.level2,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s6, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (snapped) Icon(painterResource(R.drawable.ic_magnet), null, modifier = Modifier.size(IconSizes.small))
            Text(text = stringResource(R.string.editor_angle, angle.roundToInt() % 180), style = CensorkaTheme.extras.monoDisplay)
        }
    }
}

private fun DrawScope.drawBand() {
    val overlay = OverlayPaletteForRuler
    drawRect(overlay.mask)
    val edge = Strokes.overlayKeyline.toPx()
    drawLine(overlay.paperStrong, Offset(0f, edge / 2), Offset(size.width, edge / 2), edge)
    drawLine(overlay.paperStrong, Offset(0f, size.height - edge / 2), Offset(size.width, size.height - edge / 2), edge)
    val minor = SpecGaps.rulerMinorTickSpacing.toPx()
    val perMajor = (SpecGaps.rulerMajorTickSpacing.toPx() / minor).roundToInt()
    val middle = size.width / 2
    val count = (middle / minor).toInt()
    for (i in -count..count) {
        val x = middle + i * minor
        val major = i % perMajor == 0
        val width = if (major) Strokes.regular.toPx() else Strokes.hairline.toPx()
        val tick = if (major) SpecGaps.rulerMajorTickLength.toPx() else SpecGaps.rulerMinorTickLength.toPx()
        drawLine(overlay.paperStrong, Offset(x, 0f), Offset(x, tick), width)
    }
}

/**
 * Frame 6's protractor about the ruler centre. [base] is the screen direction of the image's 0 degrees, clockwise. It
 * draws the quarter or half that holds [angle], a tick per step and the wedge from 0 to the angle.
 */
private fun DrawScope.drawProtractor(
    centre: Offset,
    base: Float,
    angle: Float,
    step: Int?,
) {
    val overlay = OverlayPaletteForRuler
    val radius = SpecGaps.protractorRadius.toPx()
    val top = if (angle <= QUARTER) QUARTER else HALF
    val topLeft = centre - Offset(radius, radius)
    val box = Size(radius * 2, radius * 2)
    drawArc(overlay.accentFill, base - angle, angle, useCenter = true, topLeft = topLeft, size = box)
    val keyline = SpecGaps.protractorKeyline.toPx()
    val line = Strokes.regular.toPx()
    drawArc(overlay.ink, base - top, top, useCenter = false, topLeft = topLeft, size = box, style = Stroke(keyline, cap = StrokeCap.Round))
    drawArc(overlay.paper, base - top, top, useCenter = false, topLeft = topLeft, size = box, style = Stroke(line, cap = StrokeCap.Round))
    drawLine(
        overlay.paper,
        centre,
        centre + direction(base) * radius,
        line,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(SpecGaps.protractorDash.toPx(), SpecGaps.protractorGap.toPx())),
        cap = StrokeCap.Round,
    )
    val tick = SpecGaps.protractorTickLength.toPx()
    val every = max(step ?: UNSNAPPED_TICKS, MIN_TICK_STEP)
    var degrees = 0
    while (degrees <= top) {
        val dir = direction(base - degrees)
        drawLine(overlay.paper, centre + dir * (radius - tick * TICK_INSIDE), centre + dir * (radius + tick * (1 - TICK_INSIDE)), line)
        degrees += every
    }
    val active = SpecGaps.protractorActiveTickLength.toPx()
    val dir = direction(base - angle)
    drawLine(
        overlay.accent,
        centre + dir * (radius - active * ACTIVE_INSIDE),
        centre + dir * (radius + active * (1 - ACTIVE_INSIDE)),
        SpecGaps.protractorActiveTickWidth.toPx(),
        cap = StrokeCap.Round,
    )
}

/** Frame 18's guide through both snapped ends, lime on an ink keyline, with a diamond at each end. */
private fun DrawScope.drawGuide(
    start: Offset,
    end: Offset,
) {
    val overlay = OverlayPaletteForRuler
    val span = end - start
    val length = span.getDistance()
    val line = Strokes.regular.toPx()
    if (length > 0f) {
        val reach = span / length * Spacing.s20.toPx()
        drawLine(overlay.ink, start - reach, end + reach, line + Strokes.hairline.toPx() * 2)
        drawLine(overlay.accent, start - reach, end + reach, line)
    }
    val side = SpecGaps.snapDiamond.toPx()
    listOf(start, end).distinct().forEach { point ->
        rotate(DIAMOND, point) {
            drawRect(overlay.accent, point - Offset(side / 2, side / 2), Size(side, side))
            drawRect(
                overlay.ink,
                point - Offset(side / 2, side / 2),
                Size(side, side),
                style = Stroke(Strokes.overlayKeyline.toPx()),
            )
        }
    }
}

/** Places the content with its centre on [point], in the parent's pixels. */
private fun Modifier.centredAt(point: Offset): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(placeable.width, placeable.height) {
            placeable.place((point.x - placeable.width / 2f).roundToInt(), (point.y - placeable.height / 2f).roundToInt())
        }
    }

/** A unit vector at [degrees] clockwise on screen. */
private fun direction(degrees: Float): Offset {
    val radians = degrees * PI / 180.0
    return Offset(cos(radians).toFloat(), sin(radians).toFloat())
}

private fun Point.offset(): Offset = Offset(x, y)

private val OverlayPaletteForRuler = moe.nikableh.censorka.theme.OverlayColors

private const val QUARTER = 90f
private const val HALF = 180f
private const val DIAMOND = 45f
private const val DOT = 0.1f
private const val UNSNAPPED_TICKS = 15
private const val MIN_TICK_STEP = 5

// Frame 6 runs plain ticks 8 inside the arc and 2 outside, and the active tick 14 inside and 8 outside
private const val TICK_INSIDE = 0.8f
private const val ACTIVE_INSIDE = 0.64f
