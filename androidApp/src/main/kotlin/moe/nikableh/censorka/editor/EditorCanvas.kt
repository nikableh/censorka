package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * The image under the editor chrome. Two fingers pan, zoom and turn the view, and one finger is left for the tools.
 * [area] is the rectangle, in this composable's pixels, the image fits into when the view is reset.
 */
@Composable
fun EditorCanvas(
    image: ImageBitmap?,
    outputSize: ImageSize,
    area: Rect,
    viewState: CanvasViewState,
    modifier: Modifier = Modifier,
) {
    val fit = CanvasFit.of(area, outputSize)
    val currentFit by rememberUpdatedState(fit)
    Canvas(
        modifier =
            modifier.pointerInput(viewState) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            viewState.transformBy(
                                centroid = event.calculateCentroid(useCurrent = false) - currentFit.centre,
                                panChange = event.calculatePan(),
                                zoomChange = event.calculateZoom(),
                                rotationChange = event.calculateRotation(),
                            )
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        if (image == null) return@Canvas
        val scale = viewState.zoom * fit.fitScale
        withTransform({
            translate(fit.centre.x + viewState.pan.x, fit.centre.y + viewState.pan.y)
            rotate(viewState.rotationDegrees, pivot = Offset.Zero)
            scale(scale, scale, pivot = Offset.Zero)
            translate(-fit.outputCentre.x, -fit.outputCentre.y)
        }) {
            drawImage(
                image = image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(image.width, image.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(outputSize.width, outputSize.height),
                filterQuality = if (scale < 1f) FilterQuality.Medium else FilterQuality.Low,
            )
        }
    }
}
