package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Strokes

internal const val BRUSH_SIZE_PREVIEW = "brushSizePreview"

// Over the editor's chrome while the sheet is open, since above a tall sheet the mark rises over the top bar
private const val PREVIEW_Z = 1f

/**
 * The mark a tap would leave at [centre], in source pixels, shown on the image while the Redaction style sheet is open
 * or a finger holds the size slider,
 * [shift] screen pixels away from [centre]. A shift other than zero shows the mark off the image as a swatch of the image
 * at [centre], see [brushSwatch]. The outline keeps it visible on an image of its own colour, and lies outside the mark
 * so it takes nothing off its size. [overChrome] lets the mark rise over the top bar. [outlineOnly] is for the eraser,
 * which leaves nothing.
 */
@Composable
fun BrushSizePreview(
    centre: Point,
    shift: Offset,
    look: StrokeLook,
    sourceToScreen: Matrix,
    screenScale: Float,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    modifier: Modifier = Modifier,
    overChrome: Boolean = true,
    outlineOnly: Boolean = false,
) {
    val overlay = CensorkaTheme.colors.overlay
    Canvas(modifier.zIndex(if (overChrome) PREVIEW_Z else 0f).fillMaxSize().testTag(BRUSH_SIZE_PREVIEW)) {
        val sourceToScreen = sourceToScreen.shifted(shift)
        if (!outlineOnly) drawMark(centre, look, sourceToScreen, outputSize, outputToScreen.shifted(shift))
        val paper = Strokes.overlayKeyline.toPx() / screenScale
        val ink = Strokes.hairline.toPx() / screenScale
        withTransform({ transform(sourceToScreen) }) {
            drawOutline(centre, look, look.width / 2 + paper + ink / 2, ink, overlay.ink)
            drawOutline(centre, look, (look.width + paper) / 2, paper, overlay.paper)
        }
    }
}

// The layer the effect draws in covers the canvas, so the matrices move rather than the canvas
private fun Matrix.shifted(by: Offset): Matrix =
    Matrix(values.copyOf()).apply {
        values[Matrix.TranslateX] += by.x
        values[Matrix.TranslateY] += by.y
    }

private fun DrawScope.drawOutline(
    centre: Point,
    look: StrokeLook,
    reach: Float,
    line: Float,
    color: Color,
) {
    val at = Offset(centre.x, centre.y)
    when (look.caps) {
        EndCaps.Round -> drawCircle(color, reach, at, style = Stroke(line))
        EndCaps.Flat -> drawRect(color, at - Offset(reach, reach), Size(reach * 2, reach * 2), style = Stroke(line))
    }
}

/**
 * The preview shows with any tool picked, since the sheet sets the brush for whichever comes next. It hides while the
 * eyedropper aims, during match angle and crop, and while the canvas is [busy] with a finger or with compare, since
 * beside a wide window's panel it would cover what the finger does.
 */
internal fun brushPreviewShows(
    tool: CanvasTool,
    busy: Boolean,
): Boolean =
    !busy &&
        when (tool) {
            CanvasTool.Brush, CanvasTool.Select, CanvasTool.Pointer, CanvasTool.View -> true
            CanvasTool.Eyedropper, CanvasTool.StrengthPicker, CanvasTool.MatchAngle, CanvasTool.None -> false
        }

/**
 * Where the preview goes, on screen: the middle of the part of the [image] that shows below [chrome] in [free], the
 * space above the sheet, or the middle of that space when no part of the image shows there. A mark [markSize] wide and
 * [margin] more then moves as little as it takes to stay whole, over the image's edge if need be, since a mark cut off
 * by the sheet would show a size the brush does not have. When the sheet leaves less than that below [chrome], the mark
 * rises over the top bar as far as it needs, up to the top of [free]. A mark larger than [free] sits in its middle.
 */
internal fun brushPreviewCentre(
    free: Rect,
    image: Rect,
    markSize: Float,
    margin: Float,
    chrome: Float = free.top,
): Offset {
    val below = free.copy(top = minOf(chrome, free.bottom - markSize - margin).coerceIn(free.top, free.bottom))
    val target = if (below.overlaps(image)) below.intersect(image).center else below.center
    val reach = (markSize + margin) / 2
    return Offset(inside(target.x, below.left, below.right, reach), inside(target.y, below.top, below.bottom, reach))
}

/**
 * What the mark [box], in the output frame, shows of an [image] that it does not lie on whole: the box moved as little
 * as it takes to lie on the image, or centred on it along a side the image is shorter than. A tap leaves the effect on
 * the image alone, so a mark beyond the edge shows what that part of the image would get, at the same scale.
 */
internal fun brushSwatch(
    box: Rect,
    image: Rect,
): Rect {
    val (x, y) = box.center
    val centre = Offset(inside(x, image.left, image.right, box.width / 2), inside(y, image.top, image.bottom, box.height / 2))
    return box.translate(centre - box.center)
}

/** [at] moved as little as it takes to lie [reach] inside [start] to [end], or their middle when they are closer. */
private fun inside(
    at: Float,
    start: Float,
    end: Float,
    reach: Float,
) = if (start + reach > end - reach) (start + end) / 2 else at.coerceIn(start + reach, end - reach)
