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
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Strokes

internal const val BRUSH_SIZE_PREVIEW = "brushSizePreview"

/**
 * The mark a tap would leave at [centre], in source pixels, shown on the image while the Redaction style sheet is open. The
 * outline keeps it visible on an image of its own colour, and lies outside the mark so it takes nothing off its size.
 */
@Composable
fun BrushSizePreview(
    centre: Point,
    look: StrokeLook,
    sourceToScreen: Matrix,
    screenScale: Float,
    outputSize: ImageSize,
    outputToScreen: Matrix,
    modifier: Modifier = Modifier,
) {
    val overlay = CensorkaTheme.colors.overlay
    Canvas(modifier.fillMaxSize().testTag(BRUSH_SIZE_PREVIEW)) {
        drawStroke(listOf(centre), look, sourceToScreen, outputSize, outputToScreen)
        val paper = Strokes.overlayKeyline.toPx() / screenScale
        val ink = Strokes.hairline.toPx() / screenScale
        withTransform({ transform(sourceToScreen) }) {
            drawOutline(centre, look, look.width / 2 + paper + ink / 2, ink, overlay.ink)
            drawOutline(centre, look, (look.width + paper) / 2, paper, overlay.paper)
        }
    }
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
 * Where the preview goes, on screen: the middle of the part of the [image] that shows inside [free], the space the
 * chrome and the sheet leave. Null when a mark [markSize] wide and [margin] more does not fit there, since a mark cut
 * off by the sheet would show a size the brush does not have.
 */
internal fun brushPreviewCentre(
    free: Rect,
    image: Rect,
    markSize: Float,
    margin: Float,
): Offset? {
    if (!free.overlaps(image)) return null
    val room = free.intersect(image)
    val needed = markSize + margin
    return if (room.width > needed && room.height > needed) room.center else null
}
