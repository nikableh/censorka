package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntOffset
import androidx.core.graphics.get
import kotlinx.coroutines.delay
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.theme.Spacing
import kotlin.math.floor
import kotlin.math.pow

/** What one finger does on the canvas. Two fingers always move the view. */
enum class CanvasTool {
    None,
    Brush,
    Eyedropper,

    /** Draws, moves and resizes the live selection, through [CanvasEdits]. */
    Select,

    /** Frame 38: the finger goes down on one point of a text line and lifts on another. */
    MatchAngle,

    /**
     * No tool picked: a finger held still for the long press timeout holds to compare until it moves [HOLD_SLOP], and
     * then it pans the view. A finger that moves past the touch slop first pans at once.
     */
    View,
}

/** The paint for a stroke in progress, before the view scale turns the brush into a width. */
sealed interface LivePaint {
    data class Fixed(
        val paint: StrokePaint,
    ) : LivePaint

    /** Smart fill, shown as the median of the preview pixels under the stroke so far. */
    data class SmartFill(
        val original: ImageBitmap?,
        val fallback: Color,
    ) : LivePaint
}

/**
 * The image under the editor chrome. Two fingers pan, zoom and turn the view, or turn the ruler when the gesture
 * started on it. One finger draws with the brush, aims the eyedropper, measures match angle, drags the ruler's grip
 * or handle, or with [CanvasTool.View] pans and, once held still for the long press timeout, holds to compare through
 * [onHold]. A second finger landing drops a stroke, aim, measure or hold. [area] is the rectangle,
 * in this composable's pixels, the image fits into when the view is reset.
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
    brush: Brush = Brush(),
    livePaint: LivePaint = LivePaint.Fixed(StrokePaint.Solid(Color.Black)),
    onStrokeDraw: (points: List<Point>, viewScale: Float) -> Unit = { _, _ -> },
    onAimLift: (IntOffset) -> Unit = {},
    onHold: (Boolean) -> Unit = {},
    rulerState: RulerViewState = RulerViewState(),
    ruler: RulerFrame? = null,
    lock: (List<Point>) -> List<Point> = { it },
    onMatchFinish: (from: Point, to: Point, viewScale: Float) -> Unit = { _, _, _ -> },
    edits: CanvasEdits? = null,
    editState: CanvasEditState = CanvasEditState(),
) {
    val outputSize = outputSize(imageSize, transform)
    val fit = CanvasFit.of(area, outputSize)
    val currentFit by rememberUpdatedState(fit)
    val currentTool by rememberUpdatedState(tool)
    val currentImage by rememberUpdatedState(image)
    val currentImageSize by rememberUpdatedState(imageSize)
    val currentTransform by rememberUpdatedState(transform)
    val currentLook by rememberUpdatedState { points: List<Point> ->
        StrokeLook(brush.imageWidth(imageSize), brush.caps, livePaint.resolve(points, imageSize, transform), ruler = ruler != null)
    }
    val currentOnStrokeDrawn by rememberUpdatedState(onStrokeDraw)
    val currentOnAimLifted by rememberUpdatedState(onAimLift)
    val currentOnHold by rememberUpdatedState(onHold)
    val currentRuler by rememberUpdatedState(ruler)
    val currentLock by rememberUpdatedState(lock)
    val currentOnMatchFinish by rememberUpdatedState(onMatchFinish)
    val currentEdits by rememberUpdatedState(edits)

    // The committed stroke gives way to the preview that has it. A refused stroke leaves no new preview, so it times out
    val committed = toolState.committed
    LaunchedEffect(committed, image) {
        if (committed == null) return@LaunchedEffect
        if (committed.over !== image) {
            toolState.committed = null
        } else {
            delay(COMMITTED_TIMEOUT_MS)
            toolState.committed = null
        }
    }

    Canvas(
        modifier =
            modifier.wheelZoom(viewState) { currentFit }.pointerInput(viewState, toolState, rulerState, editState) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val gestureFit = currentFit
                    val hit = currentRuler?.let { rulerState.hit(down.position, it) } ?: RulerHit.None
                    // The grip and the handle take the finger, so it neither draws nor aims
                    val baseTool = if (hit == RulerHit.Grip || hit == RulerHit.Handle) CanvasTool.None else currentTool
                    val toSource = { at: Offset -> viewState.screenToSource(at, gestureFit, currentImageSize, currentTransform) }
                    val edits = currentEdits.takeIf { baseTool == CanvasTool.Brush || baseTool == CanvasTool.Select }
                    var drag = edits?.grab(down.position, toSource(down.position))
                    val gestureTool = if (drag != null || baseTool == CanvasTool.Select) CanvasTool.None else baseTool
                    var oneFinger = true
                    var twisting = false
                    var longPressed = false
                    var waitingForLongPress = edits != null && drag?.yieldsToLongPress != false
                    var wandered = false
                    var last = down.position
                    var lastChange = down
                    var waitingForHold = gestureTool == CanvasTool.View
                    var holding = false
                    val release = {
                        if (holding) {
                            holding = false
                            currentOnHold(false)
                        }
                    }
                    if (drag != null) editState.touch = down.position
                    when (gestureTool) {
                        CanvasTool.Brush -> toolState.startStroke(down.position, toSource(down.position))
                        CanvasTool.Eyedropper -> toolState.aim(down.position, toSource(down.position).pixel())
                        CanvasTool.MatchAngle -> rulerState.startMatch(toSource(down.position), down.position)
                        CanvasTool.Select, CanvasTool.None, CanvasTool.View -> Unit
                    }
                    if (hit == RulerHit.Handle) currentRuler?.let { rulerState.startRotate(down.position, it) }
                    try {
                        while (true) {
                            // A finger held still past the long press timeout selects the layer under it, with any tool, or
                            // with no tool starts compare
                            val waited =
                                down.uptimeMillis + viewConfiguration.longPressTimeoutMillis - currentEvent.changes.first().uptimeMillis
                            val event =
                                if ((waitingForLongPress || waitingForHold) && oneFinger && !longPressed) {
                                    withTimeoutOrNull(waited.coerceAtLeast(0L)) { awaitPointerEvent() }
                                } else {
                                    awaitPointerEvent()
                                }
                            if (event == null) {
                                if (waitingForHold) {
                                    waitingForHold = false
                                    holding = true
                                    currentOnHold(true)
                                    continue
                                }
                                waitingForLongPress = false
                                if (edits?.longPress(toSource(down.position)) == true) {
                                    longPressed = true
                                    toolState.cancelStroke()
                                    drag?.cancel()
                                    drag = null
                                    editState.clearDrag()
                                }
                                continue
                            }
                            event.changes.firstOrNull { it.id == down.id }?.let { lastChange = it }
                            val pressed = event.changes.filter { it.pressed }
                            if (longPressed) {
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pressed.size >= 2) {
                                if (oneFinger) {
                                    oneFinger = false
                                    waitingForHold = false
                                    release()
                                    toolState.cancelStroke()
                                    toolState.cancelAim()
                                    rulerState.cancelMatch()
                                    drag?.cancel()
                                    drag = null
                                    val frame = currentRuler
                                    // A twist that starts on the ruler turns the ruler and leaves the view alone
                                    if (hit != RulerHit.None && frame != null) {
                                        twisting = true
                                        rulerState.startTwist(pressed.map { it.position }, frame)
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
                                        fingers = pressed.map { it.position },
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
                                    if ((at - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        wandered = true
                                        waitingForLongPress = false
                                        waitingForHold = false
                                    }
                                    when {
                                        hit == RulerHit.Grip -> {
                                            currentRuler?.let { rulerState.moveBy(at - last, it) }
                                            last = at
                                        }

                                        hit == RulerHit.Handle -> {
                                            rulerState.rotateTo(at)
                                        }

                                        drag != null -> {
                                            drag?.moveTo(toSource(at))
                                            editState.touch = at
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

                                        gestureTool == CanvasTool.View -> {
                                            if (holding && (at - down.position).getDistance() >= HOLD_SLOP.toPx()) release()
                                            if (!holding && !waitingForHold) {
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
                        throw e
                    } finally {
                        release()
                    }
                    // A cancelled stream (system gesture, palm rejection) ends with a consumed up, which is no real lift
                    val cancelled = lastChange.isConsumed
                    if (twisting || hit == RulerHit.Handle) {
                        val frame = currentRuler
                        if (frame != null && !cancelled) rulerState.finishTwist(frame) else rulerState.cancelTwist()
                        return@awaitEachGesture
                    }
                    if (!oneFinger || longPressed) return@awaitEachGesture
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
                            val viewScale = viewState.screenScale(gestureFit) / density
                            val points = toolState.endStroke()
                            val shown = currentLock(points)
                            toolState.committed = CommittedStroke(shown, currentLook(shown), currentImage)
                            currentOnStrokeDrawn(points, viewScale)
                        }

                        CanvasTool.Eyedropper -> {
                            val pixel = toolState.endAim()
                            if (pixel != null && pixel.inside(currentImageSize)) currentOnAimLifted(pixel) else toolState.cancelAim()
                        }

                        CanvasTool.MatchAngle -> {
                            val measure = rulerState.endMatch()
                            if (measure != null) currentOnMatchFinish(measure.from, measure.to, viewState.screenScale(gestureFit) / density)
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
            toolState = toolState,
            look = { points -> currentLook(points) },
            lock = lock,
        )
    }
}

/** A mouse wheel notch zooms about the pointer. A stroke or a drag in progress keeps the view still. */
private fun Modifier.wheelZoom(
    viewState: CanvasViewState,
    fit: () -> CanvasFit,
): Modifier =
    pointerInput(viewState) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: continue
                if (event.type != PointerEventType.Scroll || change.pressed) continue
                viewState.transformBy(
                    centroid = change.position - fit().centre,
                    panChange = Offset.Zero,
                    zoomChange = WHEEL_ZOOM.pow(-change.scrollDelta.y),
                    rotationChange = 0f,
                )
                change.consume()
            }
        }
    }

/** The image with the stroke in progress, or the one waiting for its preview. The brush loupe draws this too. */
fun DrawScope.drawScene(
    image: ImageBitmap?,
    outputSize: ImageSize,
    imageSize: ImageSize,
    transform: ImageTransform,
    fit: CanvasFit,
    viewState: CanvasViewState,
    toolState: CanvasToolState,
    look: (List<Point>) -> StrokeLook,
    lock: (List<Point>) -> List<Point> = { it },
) {
    if (image == null) return
    val scale = viewState.screenScale(fit)
    val outputToScreen = viewState.outputToScreenMatrix(fit)
    drawOutputImage(image, outputSize, outputToScreen, if (scale < 1f) FilterQuality.Medium else FilterQuality.Low)
    val sourceToScreen = sourceToScreenMatrix(viewState, fit, imageSize, transform)
    toolState.committed?.takeIf { it.over === image }?.let { stroke ->
        drawStroke(stroke.points, stroke.look, sourceToScreen, outputSize, outputToScreen)
    }
    val points = lock(toolState.livePoints.toList())
    if (points.isNotEmpty()) drawStroke(points, look(points), sourceToScreen, outputSize, outputToScreen)
}

internal fun LivePaint.resolve(
    points: List<Point>,
    imageSize: ImageSize,
    transform: ImageTransform,
): StrokePaint =
    when (this) {
        is LivePaint.Fixed -> paint
        is LivePaint.SmartFill -> StrokePaint.Solid(medianUnder(points, imageSize, transform) ?: fallback)
    }

/** The per channel median of the preview pixels at up to [MEDIAN_SAMPLES] of the stroke's points. */
private fun LivePaint.SmartFill.medianUnder(
    points: List<Point>,
    imageSize: ImageSize,
    transform: ImageTransform,
): Color? {
    val bitmap = original?.asAndroidBitmap() ?: return null
    if (points.isEmpty()) return null
    val output = outputSize(imageSize, transform)
    val scale = bitmap.width / output.width.toFloat()
    val step = maxOf(1, points.size / MEDIAN_SAMPLES)
    val samples =
        points.indices
            .step(step)
            .mapNotNull { i ->
                val at = sourceToOutput(points[i], imageSize, transform)
                val x = (at.x * scale).toInt()
                val y = (at.y * scale).toInt()
                if (x in 0 until bitmap.width && y in 0 until bitmap.height) bitmap[x, y] else null
            }
    if (samples.isEmpty()) return null
    val channels = (0 until 3).map { shift -> samples.map { (it ushr (shift * 8)) and 0xFF }.sorted()[samples.size / 2] }
    return Color(red = channels[2], green = channels[1], blue = channels[0])
}

private fun Point.pixel(): IntOffset = IntOffset(floor(x).toInt(), floor(y).toInt())

private fun IntOffset.inside(size: ImageSize): Boolean = x in 0 until size.width && y in 0 until size.height

/** Moves smaller than this do not add a point, so a still finger does not pile up points. */
private const val MIN_STEP_PX = 1f

// A press with no tool that moves this far is a pan, not a hold to compare
private val HOLD_SLOP = Spacing.s8
private const val MEDIAN_SAMPLES = 64
private const val COMMITTED_TIMEOUT_MS = 5_000L

// Four notches double the zoom
private const val WHEEL_ZOOM = 1.19f
