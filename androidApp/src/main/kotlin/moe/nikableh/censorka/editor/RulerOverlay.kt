package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerStroke
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Frames 5 to 7 and 18: the ruler over the image, its snap guides and the dashed line from the finger to the bar.
 * [locked] is the live stroke locked to the ruler, or null when no stroke is in progress.
 */
@Composable
fun RulerOverlay(
    rulerState: RulerViewState,
    frame: RulerFrame,
    toolState: CanvasToolState,
    locked: RulerStroke?,
    sourceToScreen: Matrix,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(rulerState, frame.angle) { rulerState.onStateAngle(frame.angle) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val overlay = CensorkaTheme.colors.overlay
        val finger = toolState.livePoints.lastOrNull()
        Canvas(Modifier.fillMaxSize()) {
            locked?.guides?.forEach { guide ->
                drawSnapGuide(sourceToScreen.map(guide.start.offset()), sourceToScreen.map(guide.end.offset()))
            }
            val onBar = locked?.finger
            if (finger != null && onBar != null) {
                drawLine(
                    overlay.ink,
                    sourceToScreen.map(finger.offset()),
                    sourceToScreen.map(onBar.offset()),
                    strokeWidth = Strokes.overlayKeyline.toPx(),
                    pathEffect =
                        PathEffect.dashPathEffect(
                            floatArrayOf(OneOffSizes.connectorDash.toPx(), OneOffSizes.connectorDash.toPx()),
                        ),
                )
            }
        }
        val density = LocalDensity.current
        val length = with(density) { hypot(maxWidth.toPx(), maxHeight.toPx()) * 2 }
        val twist = rulerState.twist
        RulerBand(
            centre = rulerState.screenCentre(frame),
            length = length,
            height = frame.halfHeight * 2,
            degrees = screenDegrees(rulerState.shownAngle(frame.angle), frame.view),
            showControls = twist == null,
        )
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
                pathEffect =
                    PathEffect.dashPathEffect(
                        floatArrayOf(ComponentSizes.editOutlineDash.toPx(), ComponentSizes.editOutlineGap.toPx()),
                    ),
            )
            val radius = ComponentSizes.editHandleCorner.toPx() / 2
            listOf(from, to).forEach { point ->
                drawCircle(overlay.accent, radius, point)
                drawCircle(overlay.ink, radius, point, style = Stroke(Strokes.regular.toPx()))
            }
        }
        if (angle != null) {
            val offset = with(LocalDensity.current) { OneOffSizes.matchReadoutOffset.toPx() }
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

/** The band of frame 5: translucent ink with ticks along its top edge, and the grip and the rotate handle under them. */
@Composable
private fun RulerBand(
    centre: Offset,
    length: Float,
    height: Float,
    degrees: Float,
    showControls: Boolean,
) {
    val overlay = CensorkaTheme.colors.overlay
    Box(
        modifier =
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(length.roundToInt(), height.roundToInt()))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place((centre.x - length / 2).roundToInt(), (centre.y - height / 2).roundToInt())
                    }
                }.graphicsLayer { rotationZ = degrees },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) { drawBand() }
        if (showControls) {
            val move = stringResource(R.string.ruler_move)
            Box(
                modifier =
                    Modifier
                        .offset(y = rulerControlAcross)
                        .size(ComponentSizes.rulerControl)
                        .background(overlay.paperFaint, CircleShape)
                        .semantics { contentDescription = move },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_drag_grip), null, tint = overlay.paper, modifier = Modifier.size(IconSizes.large))
            }
            val rotate = stringResource(R.string.ruler_rotate)
            Box(
                modifier =
                    Modifier
                        .offset(x = OneOffSizes.rulerHandleAlong, y = rulerControlAcross)
                        .size(ComponentSizes.rulerControl)
                        .background(overlay.paper, CircleShape)
                        .semantics { contentDescription = rotate },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_rotate), null, tint = overlay.ink, modifier = Modifier.size(IconSizes.medium))
            }
        }
    }
}

/** Frame 6's readout while turning the ruler, on the zoom chip line: the angle, with a magnet while it snaps. */
@Composable
fun SnapReadout(
    angle: Float,
    snapped: Boolean,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    val whole = angle.roundToInt() % 360
    val description = pluralStringResource(R.plurals.editor_angle_description, whole, whole)
    Surface(
        modifier =
            modifier
                .size(width = OneOffSizes.snapReadoutWidth, height = Sizes.control)
                .clearAndSetSemantics { contentDescription = description },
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
            Text(text = stringResource(R.string.editor_angle, whole), style = CensorkaTheme.extras.monoDisplay)
        }
    }
}

private fun DrawScope.drawBand() {
    val overlay = OverlayPaletteForRuler
    drawRect(overlay.mask)
    val edge = Strokes.overlayKeyline.toPx()
    drawLine(overlay.paperStrong, Offset(0f, edge / 2), Offset(size.width, edge / 2), edge)
    drawLine(overlay.paperStrong, Offset(0f, size.height - edge / 2), Offset(size.width, size.height - edge / 2), edge)
    val minor = ComponentSizes.rulerMinorSpacing.toPx()
    val perMajor = (ComponentSizes.rulerMajorSpacing.toPx() / minor).roundToInt()
    val middle = size.width / 2
    val count = (middle / minor).toInt()
    for (i in -count..count) {
        val x = middle + i * minor
        val major = i % perMajor == 0
        val width = if (major) Strokes.regular.toPx() else Strokes.hairline.toPx()
        val tick = if (major) ComponentSizes.rulerMajorTick.toPx() else ComponentSizes.rulerMinorTick.toPx()
        drawLine(overlay.paperStrong, Offset(x, 0f), Offset(x, tick), width)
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

private fun Point.offset(): Offset = Offset(x, y)

/** From the band's middle line to the middle of its controls, halfway between the long ticks' ends and the far edge. */
internal val rulerControlAcross: Dp = ComponentSizes.rulerMajorTick / 2

private val OverlayPaletteForRuler = moe.nikableh.censorka.theme.OverlayColors
