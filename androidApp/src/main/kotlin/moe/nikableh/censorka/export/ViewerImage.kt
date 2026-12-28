package moe.nikableh.censorka.export

import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.nikableh.censorka.render.PicturePatch
import moe.nikableh.censorka.render.ViewerPicture
import moe.nikableh.censorka.theme.ViewerMotion
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The preview's zoom and pan, kept across both sides and reset each time the preview opens. */
@Composable
fun rememberViewerZoomState(): ViewerZoomState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    return remember(density) {
        with(density) {
            ViewerZoomState(
                scope = scope,
                decay = splineBasedDecay(density),
                bounce = ViewerMotion.bounce.toPx(),
                closeFlick = ViewerMotion.CLOSE_FLICK_DP * density.density,
            )
        }
    }
}

/**
 * [picture] fitted on the view, with Sift's gestures: double tap zooms to 3x and back, a pinch zooms up to 12x and pans
 * with the fingers, a zoomed image pans and flings, and a drag up or down at 1x closes the preview through [onClose].
 * A tap calls [onTap] once it can no longer become a double tap. The part in view is decoded sharper once the view
 * rests zoomed past what the base decode holds. It is laid out at [frame], which for Original is Result's size, so the
 * two line up when Resize stretches the image.
 */
@Composable
fun ViewerImage(
    picture: ViewerPicture,
    zoom: ViewerZoomState,
    label: String,
    tapLabel: String,
    onTap: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    frame: IntSize = picture.size,
) {
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnClose by rememberUpdatedState(onClose)
    val haptics = LocalHapticFeedback.current
    var patch by remember(picture) { mutableStateOf<PicturePatch?>(null) }
    LaunchedEffect(frame) { zoom.layout(zoom.viewSize, frame) }
    LaunchedEffect(picture) {
        val patches = picture.patches ?: return@LaunchedEffect
        snapshotFlow { wantedPatch(zoom, picture) }
            .distinctUntilChanged()
            .collectLatest { wanted ->
                val shown = patch
                when {
                    wanted == null -> {
                        patch = null
                    }

                    shown != null && shown.sample <= wanted.sample && shown.rect.covers(wanted.rect) -> {
                        Unit
                    }

                    else -> {
                        delay(ViewerMotion.SHARPEN_DELAY_MILLIS)
                        patches.decode(wanted.rect, wanted.sample)?.let { patch = it }
                    }
                }
            }
    }
    Canvas(
        modifier =
            modifier
                .fillMaxSize()
                .onSizeChanged { zoom.layout(it.toSize(), frame) }
                .semantics {
                    contentDescription = label
                    onClick(label = tapLabel) {
                        currentOnTap()
                        true
                    }
                }.pointerInput(zoom) {
                    detectTapGestures(onTap = { currentOnTap() }, onDoubleTap = { zoom.doubleTap(it) })
                }.pointerInput(zoom) {
                    viewerDrags(
                        zoom = zoom,
                        onClose = {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            currentOnClose()
                        },
                        onPastClose = { past ->
                            // Compose has no tick for the way back below the distance, which Sift plays on API 34
                            if (past) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        },
                    )
                },
    ) {
        drawPicture(picture, patch, zoom)
    }
}

private fun DrawScope.drawPicture(
    picture: ViewerPicture,
    patch: PicturePatch?,
    zoom: ViewerZoomState,
) {
    val rect = zoom.imageRect
    val scale = pictureScale(rect, picture)
    translate(rect.left, rect.top) {
        scale(scale.x, scale.y, pivot = Offset.Zero) {
            drawImage(picture.base, dstSize = picture.size, filterQuality = FilterQuality.Medium)
            if (patch != null && patch.sample < picture.baseSample) {
                drawImage(
                    patch.bitmap,
                    dstOffset = IntOffset(patch.rect.left, patch.rect.top),
                    dstSize = patch.rect.size,
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
    }
}

/**
 * The part of [picture] in view, in its own pixels, and the sample that keeps it at least as sharp as the screen. Null
 * when the base decode is already that sharp.
 */
private fun wantedPatch(
    zoom: ViewerZoomState,
    picture: ViewerPicture,
): WantedPatch? {
    val rect = zoom.imageRect
    val scale = pictureScale(rect, picture)
    if (scale.x <= 0f || scale.y <= 0f) return null
    var sample = 1
    while (sample * 2 <= 1f / max(scale.x, scale.y)) sample *= 2
    if (sample >= picture.baseSample) return null
    val left = max(0f, -rect.left / scale.x)
    val top = max(0f, -rect.top / scale.y)
    val right = min(picture.size.width.toFloat(), (zoom.viewSize.width - rect.left) / scale.x)
    val bottom = min(picture.size.height.toFloat(), (zoom.viewSize.height - rect.top) / scale.y)
    if (right <= left || bottom <= top) return null
    // Whole blocks of the sample, so a pan by less than one image pixel asks for the same part
    val visible =
        IntRect(
            (floor(left / sample) * sample).toInt(),
            (floor(top / sample) * sample).toInt(),
            min(picture.size.width, (ceil(right / sample) * sample).toInt()),
            min(picture.size.height, (ceil(bottom / sample) * sample).toInt()),
        )
    return WantedPatch(visible, sample)
}

/** Screen pixels per pixel of [picture] each way, when it fills [rect]. */
private fun pictureScale(
    rect: Rect,
    picture: ViewerPicture,
): Offset = Offset(rect.width / picture.size.width, rect.height / picture.size.height)

private data class WantedPatch(
    val rect: IntRect,
    val sample: Int,
)

private fun IntRect.covers(other: IntRect): Boolean =
    other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

/**
 * Pinch, pan and the drag to close. A drag at 1x takes hold once it is [ViewerMotion.closeStart] along and more than
 * twice as far up or down as sideways. A second finger makes the touch a pinch, and what is left of it afterwards is not
 * a drag to close.
 */
private suspend fun PointerInputScope.viewerDrags(
    zoom: ViewerZoomState,
    onClose: () -> Unit,
    onPastClose: (Boolean) -> Unit,
) {
    val closeStart = ViewerMotion.closeStart.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        zoom.stop()
        val velocity = VelocityTracker()
        velocity.addPosition(down.uptimeMillis, down.position)
        val canClose = !zoom.isZoomed && !zoom.gliding
        var pinched = false
        var moved = false
        var closing = false
        var closeFrom = 0f
        var pastClose = false
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size > 1) {
                if (!closing) {
                    pinched = true
                    zoom.zoomBy(event.calculateZoom(), event.calculateCentroid(), event.calculatePan())
                    event.changes.forEach { it.consume() }
                }
                continue
            }
            val change = pressed.first()
            velocity.addPosition(change.uptimeMillis, change.position)
            val total = change.position - down.position
            if (!moved && total.getDistance() > viewConfiguration.touchSlop) moved = true
            if (!moved) continue
            if (!closing && canClose && !pinched && abs(total.y) >= closeStart &&
                abs(total.y) > abs(total.x) * ViewerMotion.CLOSE_STEEPNESS
            ) {
                closing = true
                // Counted from here, so the image doesn't jump by the distance it took to tell
                closeFrom = change.position.y
            }
            when {
                closing -> {
                    zoom.dragToClose(change.position.y - closeFrom)
                    change.consume()
                    if (zoom.pastClose != pastClose) {
                        pastClose = zoom.pastClose
                        onPastClose(pastClose)
                    }
                }

                zoom.isZoomed && !zoom.gliding -> {
                    zoom.drag(change.positionChange())
                    change.consume()
                }
            }
        }
        val released = velocity.calculateVelocity()
        when {
            closing -> if (zoom.closesOnRelease(released)) onClose() else zoom.settle()
            zoom.isZoomed && !zoom.gliding -> if (moved && !pinched) zoom.fling(released) else zoom.springBack()
        }
    }
}
