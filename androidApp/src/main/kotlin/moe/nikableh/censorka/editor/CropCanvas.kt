package moe.nikableh.censorka.editor

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.cropGrab
import moe.nikableh.censorka.domain.geometry.cropSideHandle
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.OverlayColors
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.CropState
import kotlin.math.min
import androidx.compose.ui.geometry.Rect as ScreenRect
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** [rect] of the oriented image, which [fit] is for, on screen. Crop's view never turns, so it stays a rectangle. */
internal fun CanvasViewState.cropToScreen(
    rect: CropRect,
    fit: CanvasFit,
): ScreenRect = ScreenRect(outputToScreen(Offset(rect.left, rect.top), fit), outputToScreen(Offset(rect.right, rect.bottom), fit))

/**
 * How far crop's view may pan at [zoom] from the fit, either way on each axis: nowhere at the fit, and from 200% until
 * the image's edge is in the middle of the canvas, so the frame's sides there come clear of the screen's edge.
 */
internal fun cropPanLimit(
    zoom: Float,
    fit: CanvasFit,
): Offset = Offset(fit.outputSize.width.toFloat(), fit.outputSize.height.toFloat()) * (fit.fitScale * min(zoom - 1f, zoom / 2f))

/**
 * The image as the crop session shows it and the frame over it. Two fingers or the wheel zoom and pan [view]. One finger
 * on the frame drags it: every move gives [onLive] the edit a lift would leave, [live] draws it, and how far it went is
 * reported once on lift, when [onLive] gets null. One finger outside the frame pans. A cancelled stream or a session that
 * changes under the drag reports nothing, and neither does a second finger, which drops the drag and moves the view
 * until every finger is up.
 */
@Composable
internal fun CropCanvas(
    crop: CropState,
    imageSize: ImageSize,
    source: ImageBitmap?,
    view: CanvasViewState,
    live: () -> CropEdit?,
    onLive: (CropEdit?) -> Unit,
    onDrag: (CropGrab, Point) -> Unit,
    modifier: Modifier = Modifier,
) {
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val motion = remember { CropMotion() }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    motion.follow(crop.edit, animate = motionScale > 0f, view)
    val progress = motion.progress
    LaunchedEffect(progress) { progress.animateTo(1f, tween(TURN_MILLIS, easing = LinearEasing)) }
    val currentCrop by rememberUpdatedState(crop)
    val currentOnLive by rememberUpdatedState(onLive)
    val currentOnDrag by rememberUpdatedState(onDrag)
    // A new frame from the ViewModel ends any drawn drag, such as one that a turn arrived in the middle of
    LaunchedEffect(crop) { currentOnLive(null) }
    val density = LocalDensity.current
    val inset = with(density) { Layout.screenMargin.toPx() }
    val reach = with(density) { Sizes.touchTarget.toPx() / 2 }
    val maxExcluded = with(density) { MaxExcludedHeight.toPx() }

    fun area(canvas: Size) = ScreenRect(Offset.Zero, canvas).deflate(inset)

    fun fit() = CanvasFit.of(area(canvasSize), currentCrop.orientedSize)

    fun moveView(
        at: Offset,
        panChange: Offset,
        zoomChange: Float,
    ) {
        val fit = fit()
        view.transformBy(at - fit.centre, panChange, zoomChange, rotationChange = 0f)
        view.limitPan(cropPanLimit(view.zoom, fit))
    }
    BackGestureExclusions { canvas ->
        val frame = view.cropToScreen(crop.rect, CanvasFit.of(area(canvas), crop.orientedSize))
        cropExclusions(frame, ScreenRect(Offset.Zero, canvas), reach, maxExcluded)
    }
    Canvas(
        modifier =
            modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { canvasSize = it.toSize() }
                .wheelZoom(view) { at, zoomChange -> moveView(at, Offset.Zero, zoomChange) }
                .pointerInput(view) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val session = currentCrop
                        val grab = cropGrab(view.cropToScreen(session.rect, fit()).toShared(), down.position.toPoint(), reach)
                        val start = view.screenToOutput(down.position, fit())
                        var dragged: Point? = null
                        var dropped = false
                        var panning = false
                        var last = down
                        if (grab != null) down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.id == down.id }?.let { last = it }
                            val fingers = event.changes.count { it.pressed }
                            if (fingers == 0) break
                            if (fingers > 1 || (grab != null && currentCrop != session)) {
                                dropped = true
                                currentOnLive(null)
                            }
                            if (fingers > 1) {
                                moveView(event.calculateCentroid(useCurrent = false), event.calculatePan(), event.calculateZoom())
                                event.changes.forEach { it.consume() }
                            } else if (!dropped && last.positionChanged()) {
                                if (grab != null) {
                                    val moved = view.screenToOutput(last.position, fit()) - start
                                    dragged = moved.toPoint().also { currentOnLive(session.edit.dragged(grab, it)) }
                                    last.consume()
                                } else {
                                    panning = panning || (last.position - down.position).getDistance() > viewConfiguration.touchSlop
                                    if (panning) {
                                        moveView(last.position, last.positionChange(), zoomChange = 1f)
                                        last.consume()
                                    }
                                }
                            }
                        }
                        currentOnLive(null)
                        // A cancelled stream ends with a consumed up, which is no real lift
                        if (grab != null && !dropped && !last.isConsumed) dragged?.let { currentOnDrag(grab, it) }
                    }
                },
    ) {
        val area = area(size)
        motion.area = area
        val fit = CanvasFit.of(area, crop.orientedSize)
        val shown = live()?.crop ?: crop.rect
        val frame = motion.frame(view.cropToScreen(shown, fit))
        // A squeezed or turning image leaves parts of the frame bare, which must read as the surround, not the canvas
        if (motion.moving) clipRect(frame.left, frame.top, frame.right, frame.bottom) { drawRect(OverlayColors.mask) }
        if (source != null) {
            val matrix = sourceToCropScreen(imageSize, crop, view, fit, motion.current())
            // The frame moves by whole pixels, so their edges show. A shrunk preview's pixels are not the image's
            val pixelsShow = source.width == imageSize.width && source.height == imageSize.height && view.screenScale(fit) > 1f
            drawOutputImage(source, imageSize, matrix, if (pixelsShow) FilterQuality.None else FilterQuality.Medium)
        }
        drawCropFrame(frame, reach)
    }
}

private fun ScreenRect.toShared() = CropRect(left, top, right, bottom)

private fun Offset.toPoint() = Point(x, y)

/**
 * Source pixels to the crop canvas: flips, turns and straighten of the session, without its crop, then [view], then [motion]
 * while a turn or flip animates.
 */
private fun sourceToCropScreen(
    imageSize: ImageSize,
    crop: CropState,
    view: CanvasViewState,
    fit: CanvasFit,
    motion: ImageMotion,
): Matrix {
    val transform = crop.transform.copy(crop = null)

    fun map(
        x: Float,
        y: Float,
    ): Offset {
        val oriented = sourceToOutput(Point(x, y), imageSize, transform)
        return motion.apply(view.outputToScreen(Offset(oriented.x, oriented.y), fit), fit.centre)
    }
    val origin = map(0f, 0f)
    val unitX = map(1f, 0f) - origin
    val unitY = map(0f, 1f) - origin
    return Matrix().apply {
        values[Matrix.ScaleX] = unitX.x
        values[Matrix.SkewY] = unitX.y
        values[Matrix.SkewX] = unitY.x
        values[Matrix.ScaleY] = unitY.y
        values[Matrix.TranslateX] = origin.x
        values[Matrix.TranslateY] = origin.y
    }
}

/**
 * Frame 12's frame: the mask outside it, thirds, a white edge, and white handles just outside the corners and
 * where [cropSideHandle] puts the one of each side, with corners that take a finger within [reach].
 */
private fun DrawScope.drawCropFrame(
    frame: ScreenRect,
    reach: Float,
) {
    val overlay = OverlayColors
    clipRect(frame.left, frame.top, frame.right, frame.bottom, clipOp = ClipOp.Difference) {
        drawRect(overlay.mask)
    }
    val hairline = Strokes.hairline.toPx()
    for (i in 1..2) {
        val x = frame.left + frame.width * i / THIRDS
        val y = frame.top + frame.height * i / THIRDS
        drawRect(overlay.paperSoft, Offset(x, frame.top), Size(hairline, frame.height))
        drawRect(overlay.paperSoft, Offset(frame.left, y), Size(frame.width, hairline))
    }
    val edge = Strokes.overlayKeyline.toPx()
    drawRect(
        overlay.paper,
        Offset(frame.left + edge / 2, frame.top + edge / 2),
        Size(frame.width - edge, frame.height - edge),
        style = Stroke(edge),
    )
    val thick = ComponentSizes.cropHandleThickness.toPx()
    // A small frame gets shorter handles, so the corners and the sides stay apart
    val length = ComponentSizes.cropCornerLength.toPx()
    val armX = min(length, frame.width / THIRDS)
    val armY = min(length, frame.height / THIRDS)
    val (l, t, r, b) = listOf(frame.left - thick, frame.top - thick, frame.right + thick, frame.bottom + thick)
    listOf(
        Offset(l, t) to Offset(1f, 1f),
        Offset(r, t) to Offset(-1f, 1f),
        Offset(l, b) to Offset(1f, -1f),
        Offset(r, b) to Offset(-1f, -1f),
    ).forEach { (corner, inward) ->
        listOf(Offset(inward.x * armX, inward.y * thick), Offset(inward.x * thick, inward.y * armY)).forEach { arm ->
            val bar = rectFrom(corner, corner + arm)
            drawRect(overlay.paper, bar.topLeft, bar.size)
        }
    }
    val side = ComponentSizes.cropSideLength.toPx()
    val radius = CornerRadius(thick / 2)

    fun handle(bar: ScreenRect) = drawRoundRect(overlay.paper, bar.topLeft, bar.size, radius)
    cropSideHandle(frame.left, frame.right, 0f, size.width, reach, side)?.let { along ->
        handle(ScreenRect(along.start, t, along.endInclusive, frame.top))
        handle(ScreenRect(along.start, frame.bottom, along.endInclusive, b))
    }
    cropSideHandle(frame.top, frame.bottom, 0f, size.height, reach, side)?.let { along ->
        handle(ScreenRect(l, along.start, frame.left, along.endInclusive))
        handle(ScreenRect(frame.right, along.start, r, along.endInclusive))
    }
}

private fun rectFrom(
    a: Offset,
    b: Offset,
): ScreenRect = ScreenRect(min(a.x, b.x), min(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))

private const val THIRDS = 3
