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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where the magnifier goes for a finger at [touch] in a [canvas] whose status bar ends at [top]: [offset] above it, or as far
 * below when that would cross [top], as frame 16's note says. A window too short for either, such as a phone in
 * landscape, puts it beside the finger. [reach] is the magnifier's radius with its ring and [readout] the room needed under
 * it, and both stay inside the canvas.
 */
fun magnifierCentre(
    touch: Offset,
    offset: Float,
    reach: Float,
    top: Float,
    canvas: Size,
    readout: Float = 0f,
): Offset {
    fun inside(x: Float) = x.coerceAtMost(canvas.width - reach).coerceAtLeast(reach)
    val lowest = canvas.height - readout - reach
    return when {
        touch.y - offset - reach >= top -> {
            Offset(inside(touch.x), touch.y - offset)
        }

        touch.y + offset <= lowest -> {
            Offset(inside(touch.x), touch.y + offset)
        }

        else -> {
            val side = if (touch.x < canvas.width / 2) offset else -offset
            Offset(inside(touch.x + side), touch.y.coerceAtMost(lowest).coerceAtLeast(top + reach))
        }
    }
}

/**
 * How much the brush magnifier enlarges: [ComponentSizes.MAGNIFIER_ZOOM], or less, so that a brush [brushScreenWidth] wide on
 * screen keeps its outline [inset] inside a magnifier of [radius] and the whole stroke stays in view.
 */
internal fun brushMagnifierZoom(
    brushScreenWidth: Float,
    radius: Float,
    inset: Float,
): Float {
    if (brushScreenWidth <= 0f) return ComponentSizes.MAGNIFIER_ZOOM
    return minOf(ComponentSizes.MAGNIFIER_ZOOM, (radius - inset) * 2 / brushScreenWidth)
}

/**
 * Whether the brush magnifier shows for a brush [brushScreenWidth] wide on screen. It hides when [brushMagnifierZoom] would show
 * the brush no larger than the screen already does.
 */
internal fun Density.brushMagnifierShows(brushScreenWidth: Float): Boolean =
    brushMagnifierZoom(brushScreenWidth, ComponentSizes.magnifierDiameter.toPx() / 2, brushMagnifierInset.toPx()) > 1f

/** How far inside the brush magnifier's edge the brush's edge stays: its paper and ink outline and the margin beyond them. */
internal val brushMagnifierInset: Dp get() = Strokes.overlayKeyline + Strokes.hairline + OneOffSizes.magnifierBrushMargin

/** The magnifier's radius with the white and ink rings [drawMagnifierFrame] puts round it. */
private fun Density.magnifierReach(): Float = (ComponentSizes.magnifierDiameter / 2 + Strokes.thick + Strokes.regular).toPx()

/**
 * Frame 16. The view at [focus] at 2.5 times, or less for a brush too wide to fit at that, and the brush outline.
 * [focus] is the finger, or the point on the ruler's edge while the finger is over the band, and the magnifier sits above it.
 */
@Composable
fun BrushMagnifier(
    focus: Offset,
    top: Float,
    brushScreenWidth: Float,
    squareDegrees: Float?,
    drawScene: DrawScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = CensorkaTheme.colors.canvas
    Canvas(modifier.zIndex(MAGNIFIER_Z).fillMaxSize()) {
        val radius = ComponentSizes.magnifierDiameter.toPx() / 2
        val centre = magnifierCentre(focus, ComponentSizes.magnifierOffset.toPx(), magnifierReach(), top, size)
        val zoom = brushMagnifierZoom(brushScreenWidth, radius, brushMagnifierInset.toPx())
        drawMagnifierFrame(centre, radius, background) { magnified(focus, centre, zoom, drawScene) }
        drawBrushOutline(centre, brushScreenWidth * zoom / 2, squareDegrees)
    }
}

/**
 * Frame 12d. The view round the held corner of the page's [outline] at 2.5 times, with the outline over it, so the corner
 * shows clear of the finger. [outline] is on screen and [corner] its place in there.
 */
@Composable
internal fun CornerMagnifier(
    outline: () -> List<Offset>,
    corner: Int,
    top: Float,
    drawScene: DrawScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = CensorkaTheme.colors.canvas
    Canvas(modifier.zIndex(MAGNIFIER_Z).fillMaxSize()) {
        val points = outline()
        val focus = points[corner]
        val centre = magnifierCentre(focus, ComponentSizes.magnifierOffset.toPx(), magnifierReach(), top, size)
        drawMagnifierFrame(centre, ComponentSizes.magnifierDiameter.toPx() / 2, background) {
            magnified(focus, centre, ComponentSizes.MAGNIFIER_ZOOM, drawScene)
            val path = outlinePath(points.map { centre + (it - focus) * ComponentSizes.MAGNIFIER_ZOOM })
            val line = Strokes.regular.toPx()
            drawPath(path, OverlayPalette.ink, style = Stroke(line + 2 * Strokes.hairline.toPx(), join = StrokeJoin.Round))
            drawPath(path, OverlayPalette.paper, style = Stroke(line, join = StrokeJoin.Round))
        }
    }
}

/** [drawScene] at [zoom] times its size, with what is at [focus] moved to [centre]. */
private fun DrawScope.magnified(
    focus: Offset,
    centre: Offset,
    zoom: Float,
    drawScene: DrawScope.() -> Unit,
) = withTransform({
    translate(centre.x, centre.y)
    scale(zoom, zoom, pivot = Offset.Zero)
    translate(-focus.x, -focus.y)
}) { drawScene() }

/**
 * The brush's outline at its size on screen, round [focus], which is the same point [BrushMagnifier] shows. It is a circle,
 * or for flat caps the square of the mark, turned [squareDegrees] on screen.
 */
@Composable
fun BrushOutline(
    focus: Offset,
    brushScreenWidth: Float,
    squareDegrees: Float?,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxSize()) { drawBrushOutline(focus, brushScreenWidth / 2, squareDegrees) }
}

private fun DrawScope.drawBrushOutline(
    centre: Offset,
    reach: Float,
    squareDegrees: Float?,
) {
    val caps = if (squareDegrees == null) EndCaps.Round else EndCaps.Flat
    rotate(squareDegrees ?: 0f, centre) {
        drawStampOutline(centre, caps, reach + Strokes.overlayKeyline.toPx(), Strokes.hairline.toPx(), OverlayPalette.ink)
        drawStampOutline(centre, caps, reach, Strokes.overlayKeyline.toPx(), OverlayPalette.paper)
    }
}

/** A line [line] wide round the dot of round [caps] or the square of flat ones, [reach] from [centre] to each side. */
internal fun DrawScope.drawStampOutline(
    centre: Offset,
    caps: EndCaps,
    reach: Float,
    line: Float,
    color: Color,
) {
    when (caps) {
        EndCaps.Round -> drawCircle(color, reach, centre, style = Stroke(line))
        EndCaps.Flat -> drawRect(color, centre - Offset(reach, reach), Size(reach * 2, reach * 2), style = Stroke(line))
    }
}

/** The angle on screen of a square turned [degrees] in source pixels. A mirrored image mirrors it. */
internal fun Matrix.squareDegreesOnScreen(degrees: Float): Float {
    val radians = Math.toRadians(degrees.toDouble())
    val side = map(Offset(cos(radians).toFloat(), sin(radians).toFloat())) - map(Offset.Zero)
    return Math.toDegrees(atan2(side.y, side.x).toDouble()).toFloat()
}

/**
 * Frame 34. Full resolution source pixels at 8 dp each on a grid, turned as the canvas shows them, with the picked
 * pixel boxed and its colour in a readout below.
 */
@Composable
fun EyedropperMagnifier(
    touch: Offset,
    top: Float,
    patch: ColourPatch?,
    pixel: IntOffset?,
    sourceToScreen: Matrix,
    screenScale: Float,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    val background = CensorkaTheme.colors.canvas
    val density = LocalDensity.current
    val radius = with(density) { ComponentSizes.magnifierDiameter.toPx() / 2 }
    BoxWithConstraints(modifier.zIndex(MAGNIFIER_Z).fillMaxSize()) {
        val canvas = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val centre =
            with(density) {
                val readout = (Spacing.s10 + Sizes.pill).toPx()
                magnifierCentre(touch, ComponentSizes.magnifierOffsetWithReadout.toPx(), magnifierReach(), top, canvas, readout)
            }
        Canvas(Modifier.fillMaxSize()) {
            drawMagnifierFrame(centre, radius, background) {
                if (patch == null || pixel == null) return@drawMagnifierFrame
                val cell = ComponentSizes.eyedropperCell.toPx()
                val zoom = cell / screenScale
                val middle = sourceToScreen.map(Offset(pixel.x + 0.5f, pixel.y + 0.5f))
                withTransform({
                    translate(centre.x, centre.y)
                    scale(zoom, zoom, pivot = Offset.Zero)
                    translate(-middle.x, -middle.y)
                    transform(sourceToScreen)
                }) {
                    val rect = patch.rect
                    drawImage(
                        image = patch.bitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(patch.bitmap.width, patch.bitmap.height),
                        dstOffset = IntOffset(rect.left, rect.top),
                        dstSize = IntSize(rect.width, rect.height),
                        filterQuality = FilterQuality.None,
                    )
                    val line = Strokes.hairline.toPx() / cell
                    for (x in rect.left..rect.right) {
                        drawLine(
                            overlay.inkFaint,
                            Offset(x.toFloat(), rect.top.toFloat()),
                            Offset(x.toFloat(), rect.bottom.toFloat()),
                            line,
                        )
                    }
                    for (y in rect.top..rect.bottom) {
                        drawLine(
                            overlay.inkFaint,
                            Offset(rect.left.toFloat(), y.toFloat()),
                            Offset(rect.right.toFloat(), y.toFloat()),
                            line,
                        )
                    }
                    // The box sits on the picked pixel, its 2 dp border outside the 8 dp cell as frame 34 draws it
                    val border = Strokes.regular.toPx() / cell
                    val keyline = Strokes.hairline.toPx() / cell
                    val inset = border / 2
                    drawRect(
                        overlay.ink,
                        Offset(pixel.x - border - keyline / 2, pixel.y - border - keyline / 2),
                        Size(1 + 2 * border + keyline, 1 + 2 * border + keyline),
                        style = Stroke(keyline),
                    )
                    drawRect(overlay.paper, Offset(pixel.x - inset, pixel.y - inset), Size(1 + border, 1 + border), style = Stroke(border))
                }
            }
        }
        val rgb = if (patch != null && pixel != null) patch.rgbAt(pixel) else null
        if (rgb != null) {
            val gap = with(density) { Spacing.s10.toPx() }
            Readout(
                rgb = rgb,
                modifier =
                    Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place((centre.x - placeable.width / 2f).roundToInt(), (centre.y + radius + gap).roundToInt())
                        }
                    },
            )
        }
    }
}

/** The swatch and hex under the eyedropper magnifier. */
@Composable
private fun Readout(
    rgb: Int,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    val hex = stringResource(R.string.colour_hex, rgb)
    Row(
        modifier =
            modifier
                .height(Sizes.pill)
                .background(overlay.pill, CircleShape)
                .padding(start = Spacing.s6, end = Spacing.s12)
                .clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
    ) {
        Box(
            Modifier
                .size(ComponentSizes.readoutSwatch)
                .background(overlay.paper, CircleShape)
                .padding(Strokes.hairline)
                .background(Color(OPAQUE or rgb), CircleShape),
        )
        Text(text = hex, style = CensorkaTheme.extras.monoSmall, color = overlay.paper)
    }
}

/** The `elevation.overlay` ring and shadow around a magnifier, with [content] clipped to it over the editor's [background]. */
private fun DrawScope.drawMagnifierFrame(
    centre: Offset,
    radius: Float,
    background: Color,
    content: DrawScope.() -> Unit,
) {
    val overlay = OverlayPalette
    val white = Strokes.thick.toPx()
    val ink = Strokes.regular.toPx()
    drawIntoCanvas { canvas ->
        val paint =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = overlay.ink.toArgb()
                setShadowLayer(
                    ComponentSizes.magnifierShadowBlur.toPx() / 2,
                    0f,
                    ComponentSizes.magnifierShadowY.toPx(),
                    ComponentSizes.magnifierShadow.toArgb(),
                )
            }
        canvas.nativeCanvas.drawCircle(centre.x, centre.y, radius + white + ink, paint)
    }
    drawCircle(overlay.ink, radius + white + ink, centre)
    drawCircle(overlay.paper, radius + white, centre)
    val clip = Path().apply { addOval(Rect(centre, radius)) }
    clipPath(clip) {
        drawRect(background, centre - Offset(radius, radius), Size(radius * 2, radius * 2))
        content()
    }
}

private val OverlayPalette = OverlayColors

/** Over the editor's chrome, since near the top of the image the magnifier reaches the top bar, whose buttons would cover it. */
private const val MAGNIFIER_Z = 1f
private const val OPAQUE = 0xFF000000.toInt()
