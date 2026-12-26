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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntOffset
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.domain.geometry.outputSize
import kotlin.math.floor
import kotlin.math.pow

/** What one finger does on the canvas. Two fingers move the view, the ruler or, with the transform menu open, a layer. */
enum class CanvasTool {
    None,
    Brush,
    Eyedropper,

    /** Draws an area, which becomes a region layer on lift, through [CanvasEdits]. */
    Select,

    /**
     * Selects a layer on a tap and moves or resizes the selected ones through [CanvasEdits]. A drag anywhere else pans
     * the view once it passes the touch slop, and a held finger does nothing more.
     */
    Pointer,

    /** Frame 38: the finger goes down on one point of a text line and lifts on another. */
    MatchAngle,

    /** A tap does what the tool says with the point under it. A drag pans the view once it passes the touch slop. */
    Tap,

    /** A finger pans the view once it passes the touch slop: the Hand, or a brush the current layer refuses. */
    View,
}

/**
 * The image under the editor chrome. Two fingers pan, zoom and turn the view, turn the ruler when the gesture
 * started on it, or change a layer that [edits] takes them for. One finger draws with the brush, aims the eyedropper, measures match angle, drags the ruler's grip
 * or handle, draws an area or edits a layer through [edits], or with [CanvasTool.View] pans. A second finger landing
 * drops a stroke, aim or measure. [liveLook] is what the finger has changed so far. [area] is the rectangle, in this composable's pixels, the image fits into when the
 * view is reset.
 */
@Composable
fun EditorCanvas(
    image: ImageBitmap?,
    imageSize: ImageSize,
    transform: ImageTransform,
    area: Rect,
    viewState: CanvasViewState,
    toolState: CanvasToolState,
    modifier: Modifier = Modifier,
    tool: CanvasTool = CanvasTool.None,
    liveLook: LiveLook? = null,
    onStrokeDraw: (points: List<Point>) -> Unit = {},
    onAimLift: (IntOffset) -> Unit = {},
    rulerState: RulerViewState = RulerViewState(),
    ruler: RulerFrame? = null,
    onMatchFinish: (from: Point, to: Point, viewScale: Float) -> Unit = { _, _, _ -> },
    onTap: (at: Point, viewScale: Float) -> Unit = { _, _ -> },
    edits: CanvasEdits? = null,
    editState: CanvasEditState = CanvasEditState(),
) {
    val outputSize = outputSize(imageSize, transform)
    val fit = CanvasFit.of(area, outputSize)
    val currentFit by rememberUpdatedState(fit)
    val currentTool by rememberUpdatedState(tool)
    val currentImageSize by rememberUpdatedState(imageSize)
    val currentTransform by rememberUpdatedState(transform)
    val currentOnStrokeDrawn by rememberUpdatedState(onStrokeDraw)
    val currentOnAimLifted by rememberUpdatedState(onAimLift)
    val currentRuler by rememberUpdatedState(ruler)
    val currentOnMatchFinish by rememberUpdatedState(onMatchFinish)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentEdits by rememberUpdatedState(edits)

    val onWheelZoom = { at: Offset, zoomChange: Float ->
        viewState.transformBy(at - currentFit.centre, Offset.Zero, zoomChange, rotationChange = 0f)
    }
    Canvas(
        modifier =
            modifier.wheelZoom(viewState, onWheelZoom).pointerInput(viewState, toolState, rulerState, editState) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val gestureFit = currentFit
                    val hit = currentRuler?.let { rulerState.hit(down.position, it) } ?: RulerHit.None
                    // The grip and the handle take the finger, so it neither draws nor aims
                    val baseTool = if (hit == RulerHit.Grip || hit == RulerHit.Handle) CanvasTool.None else currentTool
                    val toSource = { at: Offset -> viewState.screenToSource(at, gestureFit, currentImageSize, currentTransform) }
                    val edits = currentEdits.takeIf { baseTool == CanvasTool.Select || baseTool == CanvasTool.Pointer }
                    var drag = edits?.grab(down.position, toSource(down.position))
                    val gestureTool = if (drag != null || baseTool == CanvasTool.Select) CanvasTool.None else baseTool
                    var oneFinger = true
                    var pinch: CanvasPinch? = null
                    var pinching: Pair<PointerId, PointerId>? = null
                    var pinchedFrom = down.position to down.position
                    var twisting = false
                    var wandered = false
                    var last = down.position
                    var lastChange = down
                    when (gestureTool) {
                        CanvasTool.Brush -> toolState.startStroke(down.position, toSource(down.position))
                        CanvasTool.Eyedropper -> toolState.aim(down.position, toSource(down.position).pixel())
                        CanvasTool.MatchAngle -> rulerState.startMatch(toSource(down.position), down.position)
                        CanvasTool.Select, CanvasTool.Pointer, CanvasTool.Tap, CanvasTool.None, CanvasTool.View -> Unit
                    }
                    if (hit == RulerHit.Handle) currentRuler?.let { rulerState.startRotate(down.position, it) }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.id == down.id }?.let { lastChange = it }
                            val pressed = event.changes.filter { it.pressed }
                            if (oneFinger && pressed.size >= 2 && hit == RulerHit.None) {
                                val (first, second) = pressed
                                pinch = edits?.pinch(Segment(toSource(first.position), toSource(second.position)))
                                if (pinch != null) {
                                    oneFinger = false
                                    drag?.cancel()
                                    drag = null
                                    pinching = first.id to second.id
                                    pinchedFrom = first.position to second.position
                                    editState.carried = wandered
                                }
                            }
                            val fingers = pinching
                            if (fingers != null) {
                                // The first lift ends the pinch, and what is left on the screen does nothing more
                                val first = pressed.firstOrNull { it.id == fingers.first }
                                val second = pressed.firstOrNull { it.id == fingers.second }
                                if (first != null && second != null) {
                                    val gone =
                                        maxOf(
                                            (first.position - pinchedFrom.first).getDistance(),
                                            (second.position - pinchedFrom.second).getDistance(),
                                        )
                                    if (gone > viewConfiguration.touchSlop) editState.carried = true
                                    pinch?.moveTo(Segment(toSource(first.position), toSource(second.position)))
                                } else {
                                    if (event.changes.any { !it.pressed && it.isConsumed }) pinch?.cancel() else pinch?.end()
                                    pinch = null
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pressed.size >= 2) {
                                if (oneFinger) {
                                    oneFinger = false
                                    toolState.cancelStroke()
                                    toolState.cancelAim()
                                    rulerState.cancelMatch()
                                    drag?.cancel()
                                    drag = null
                                    val frame = currentRuler
                                    // A twist that starts on the ruler turns the ruler and leaves the view alone
                                    if (hit != RulerHit.None && frame != null) {
                                        twisting = true
                                        rulerState.startTwist(frame)
                                    } else {
                                        viewState.startTwist()
                                    }
                                }
                                val frame = currentRuler
                                if (twisting && frame != null) {
                                    rulerState.twistBy(
                                        centroid = event.calculateCentroid(useCurrent = false),
                                        pan = event.calculatePan(),
                                        rotation = event.calculateRotation(),
                                        frame = frame,
                                    )
                                } else {
                                    viewState.twistBy(
                                        centroid = event.calculateCentroid(useCurrent = false) - currentFit.centre,
                                        panChange = event.calculatePan(),
                                        zoomChange = event.calculateZoom(),
                                        rotationChange = event.calculateRotation(),
                                    )
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (oneFinger) {
                                val change = event.changes.firstOrNull { it.id == down.id && it.pressed && it.positionChanged() }
                                if (change != null) {
                                    val at = change.position
                                    if ((at - down.position).getDistance() > viewConfiguration.touchSlop) wandered = true
                                    when {
                                        hit == RulerHit.Grip -> {
                                            currentRuler?.let { rulerState.moveBy(at - last, it) }
                                            last = at
                                        }

                                        hit == RulerHit.Handle -> {
                                            rulerState.rotateTo(at)
                                        }

                                        drag != null -> {
                                            editState.carried = wandered
                                            drag.moveTo(toSource(at))
                                        }

                                        gestureTool == CanvasTool.Brush -> {
                                            if ((at - last).getDistance() >= MIN_STEP_PX) {
                                                toolState.extendStroke(at, toSource(at))
                                                last = at
                                            }
                                        }

                                        gestureTool == CanvasTool.Eyedropper -> {
                                            toolState.aim(at, toSource(at).pixel())
                                        }

                                        gestureTool == CanvasTool.MatchAngle -> {
                                            rulerState.matchTo(toSource(at), at)
                                        }

                                        gestureTool == CanvasTool.View ||
                                            gestureTool == CanvasTool.Pointer ||
                                            gestureTool == CanvasTool.Tap -> {
                                            if (wandered) {
                                                viewState.transformBy(Offset.Zero, at - last, 1f, 0f)
                                                last = at
                                            }
                                        }
                                    }
                                    if (hit != RulerHit.None || gestureTool != CanvasTool.None || drag != null) change.consume()
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        toolState.cancelStroke()
                        toolState.cancelAim()
                        rulerState.cancelMatch()
                        rulerState.cancelTwist()
                        drag?.cancel()
                        pinch?.cancel()
                        throw e
                    }
                    // A cancelled stream (system gesture, palm rejection) ends with a consumed up, which is no real lift
                    val cancelled = lastChange.isConsumed
                    if (twisting || hit == RulerHit.Handle) {
                        val frame = currentRuler
                        if (frame != null && !cancelled) rulerState.finishTwist(frame) else rulerState.cancelTwist()
                        return@awaitEachGesture
                    }
                    if (!oneFinger) return@awaitEachGesture
                    if (cancelled) {
                        toolState.cancelStroke()
                        toolState.cancelAim()
                        rulerState.cancelMatch()
                        drag?.cancel()
                        return@awaitEachGesture
                    }
                    val moved = wandered || (lastChange.position - down.position).getDistance() > viewConfiguration.touchSlop
                    drag?.let { finished ->
                        if (moved) {
                            finished.end()
                        } else if (!finished.tap()) {
                            finished.cancel()
                            edits?.tap(toSource(down.position))
                        }
                        return@awaitEachGesture
                    }
                    when (gestureTool) {
                        CanvasTool.Brush -> {
                            currentOnStrokeDrawn(toolState.endStroke())
                        }

                        CanvasTool.Eyedropper -> {
                            val pixel = toolState.endAim()
                            if (pixel != null && pixel.inside(currentImageSize)) currentOnAimLifted(pixel) else toolState.cancelAim()
                        }

                        CanvasTool.MatchAngle -> {
                            val measure = rulerState.endMatch()
                            if (measure != null) currentOnMatchFinish(measure.from, measure.to, viewState.screenScale(gestureFit) / density)
                        }

                        CanvasTool.Pointer -> {
                            if (!moved) edits?.tap(toSource(down.position))
                        }

                        CanvasTool.Tap -> {
                            if (!moved) currentOnTap(toSource(down.position), viewState.screenScale(gestureFit) / density)
                        }

                        CanvasTool.Select, CanvasTool.None, CanvasTool.View -> {
                            Unit
                        }
                    }
                }
            },
    ) {
        drawScene(
            image = image,
            outputSize = outputSize,
            imageSize = imageSize,
            transform = transform,
            fit = fit,
            viewState = viewState,
            liveLook = liveLook,
        )
    }
}

/**
 * A mouse wheel notch zooms about the pointer: [onZoom] gets where it is and the zoom's factor. A stroke or a drag in
 * progress keeps the view still.
 */
internal fun Modifier.wheelZoom(
    key: Any,
    onZoom: (at: Offset, zoomChange: Float) -> Unit,
): Modifier =
    pointerInput(key) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: continue
                if (event.type != PointerEventType.Scroll || change.pressed) continue
                onZoom(change.position, WHEEL_ZOOM.pow(-change.scrollDelta.y))
                change.consume()
            }
        }
    }

/**
 * The [image] under what [liveLook] has newer, neither past the image's edge. The brush magnifier draws this too.
 */
fun DrawScope.drawScene(
    image: ImageBitmap?,
    outputSize: ImageSize,
    imageSize: ImageSize,
    transform: ImageTransform,
    fit: CanvasFit,
    viewState: CanvasViewState,
    liveLook: LiveLook?,
) {
    if (image == null) return
    val outputToScreen = viewState.outputToScreenMatrix(fit)
    // A held look was made over one preview, and a newer one may have landed since
    val shown = if (liveLook is HeldFrame) liveLook.look.images.redacted else image
    drawOutputImage(shown, outputSize, outputToScreen)
    if (liveLook == null) return
    val sourceToScreen = sourceToScreenMatrix(viewState, fit, imageSize, transform)
    val previewPixel = outputSize.width / shown.width.toFloat()
    clipToImage(outputSize, outputToScreen) {
        when (liveLook) {
            is LivePatch -> drawLivePatch(liveLook, sourceToScreen, previewPixel)
            is HeldFrame -> drawHeldFrame(liveLook, sourceToScreen, outputSize, outputToScreen, previewPixel)
        }
    }
}

private fun Point.pixel(): IntOffset = IntOffset(floor(x).toInt(), floor(y).toInt())

private fun IntOffset.inside(size: ImageSize): Boolean = x in 0 until size.width && y in 0 until size.height

/** Moves smaller than this do not add a point, so a still finger does not pile up points. */
private const val MIN_STEP_PX = 1f

// Four notches double the zoom
private const val WHEEL_ZOOM = 1.19f
