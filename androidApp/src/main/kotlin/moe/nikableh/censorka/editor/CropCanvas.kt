package moe.nikableh.censorka.editor

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.PageGrab
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.cropGrab
import moe.nikableh.censorka.domain.geometry.cropSideHandle
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.domain.geometry.pageGrab
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.theme.CensorkaTheme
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
 * The image as the crop session shows it and the frame over it, or in the Corners step the photo and the page's corners.
 * Two fingers or the wheel zoom and pan [view]. One finger on the frame, a corner or a side drags it: every move gives
 * [onLive] the session a lift would leave, [live] draws it, and how far it went is reported once on lift, when [onLive]
 * gets null. One finger anywhere else pans. A cancelled stream or a session that changes under the drag reports nothing,
 * and neither does a second finger, which drops the drag and moves the view until every finger is up.
 */
@Composable
internal fun CropCanvas(
    crop: CropState,
    source: CropSource?,
    view: CanvasViewState,
    live: () -> CropState?,
    onLive: (CropState?) -> Unit,
    onDrag: (CropGrab, Point) -> Unit,
    onCornersDrag: (PageGrab, Point) -> Unit,
    modifier: Modifier = Modifier,
) {
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val motion = remember { CropMotion() }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    motion.follow(crop, animate = motionScale > 0f, view)
    val progress = motion.progress
    LaunchedEffect(progress) { progress.animateTo(1f, tween(motion.millis, easing = LinearEasing)) }
    val currentCrop by rememberUpdatedState(crop)
    val currentOnLive by rememberUpdatedState(onLive)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnCornersDrag by rememberUpdatedState(onCornersDrag)
    // The corner under the finger, which the magnifier follows
    var held by remember { mutableStateOf<Int?>(null) }
    var top by remember { mutableFloatStateOf(0f) }
    val background = CensorkaTheme.colors.canvas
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

    fun imageToScreen(
        edit: CropEdit,
        canvas: Size,
    ) = imageToCropScreen(edit, view, CanvasFit.of(area(canvas), edit.orientedSize), motion.current())

    /** The page's outline on screen in the Corners step, with a drag in progress. */
    fun outline(
        shown: CropState,
        canvas: Size,
    ): List<Offset> {
        val matrix = imageToScreen(shown.shown, canvas)
        return shown.placing
            ?.points
            .orEmpty()
            .map { matrix.map(it.toOffset()) }
    }

    fun holdAt(finger: Offset): Hold? {
        val session = currentCrop
        val placing = session.placing
        if (placing == null) {
            val grab = cropGrab(view.cropToScreen(session.rect, fit()).toShared(), finger.toPoint(), reach) ?: return null
            return Hold(
                toDelta = { from, to -> to - from },
                after = { session.copy(edit = session.edit.dragged(grab, it)) },
                report = { currentOnDrag(grab, it) },
            )
        }
        val grab = pageGrab(outline(session, canvasSize).map(Offset::toPoint), finger.toPoint(), reach) ?: return null
        val photo = session.shown
        val transform = photo.transform.copy(crop = null)
        return Hold(
            corner = grab.corner,
            toDelta = { from, to -> outputToSource(to, photo.imageSize, transform) - outputToSource(from, photo.imageSize, transform) },
            after = { session.copy(placing = placing.dragged(grab, it, photo.photoSize)) },
            report = { currentOnCornersDrag(grab, it) },
        )
    }
    BackGestureExclusions { canvas ->
        if (crop.placing != null) return@BackGestureExclusions pageExclusions(outline(crop, canvas), reach)
        val frame = view.cropToScreen(crop.rect, CanvasFit.of(area(canvas), crop.orientedSize))
        cropExclusions(frame, ScreenRect(Offset.Zero, canvas), reach, maxExcluded)
    }
    Canvas(
        modifier =
            modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { canvasSize = it.toSize() }
                .onGloballyPositioned { top = it.positionInRoot().y }
                .wheelZoom(view) { at, zoomChange -> moveView(at, Offset.Zero, zoomChange) }
                .pointerInput(view) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val session = currentCrop
                        val gliding = motion.glide != null
                        val hold = if (gliding) null else holdAt(down.position)
                        held = hold?.corner
                        val start = view.screenToOutput(down.position, fit())
                        var dragged: Point? = null
                        // Where the picture will be when a glide ends is not under the finger yet
                        var dropped = gliding
                        var panning = false
                        var last = down
                        if (hold != null) down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.id == down.id }?.let { last = it }
                            val fingers = event.changes.count { it.pressed }
                            if (fingers == 0) break
                            if (fingers > 1 || (hold != null && currentCrop != session)) {
                                dropped = true
                                held = null
                                currentOnLive(null)
                            }
                            if (fingers > 1) {
                                moveView(event.calculateCentroid(useCurrent = false), event.calculatePan(), event.calculateZoom())
                                event.changes.forEach { it.consume() }
                            } else if (!dropped && last.positionChanged()) {
                                if (hold != null) {
                                    val now = view.screenToOutput(last.position, fit())
                                    dragged = hold.toDelta(start.toPoint(), now.toPoint()).also { currentOnLive(hold.after(it)) }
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
                        held = null
                        currentOnLive(null)
                        // A cancelled stream ends with a consumed up, which is no real lift
                        if (hold != null && !dropped && !last.isConsumed) {
                            dragged?.let {
                                motion.landed = hold.after(it)
                                hold.report(it)
                            }
                        }
                    }
                },
    ) {
        val area = area(size)
        motion.area = area
        val shown = live() ?: crop
        val edit = shown.shown
        val fit = CanvasFit.of(area, edit.orientedSize)
        val matrix = imageToScreen(edit, size)
        val frame = motion.frame(view.cropToScreen(shown.rect, fit))
        val toFlat = edit.corners?.toFlat(edit.photoSize)
        val pose =
            CropPose(
                photo = { matrix.map((toFlat?.map(it) ?: it).toOffset()) },
                hole = if (shown.placing == null) frame.corners() else outline(shown, size),
                picture = PageCorners.whole(edit.imageSize).points.map { matrix.map(it.toOffset()) },
                cover = if (toFlat == null) 0f else 1f,
            )

        fun lines(hole: List<Offset>) = if (shown.placing == null) drawCropFrame(frame, reach) else drawPageOutline(hole, held, reach)
        val glide = motion.glide
        if (glide != null) {
            val now = glide.from.towards(pose, glide.by, motion.eased())
            motion.drawn = now
            if (source != null) drawPhoto(source, edit.photoSize, now, glide.by)
            drawPath(outlinePath(now.picture, outside = size.toRect()), background, alpha = now.cover)
            drawPath(outlinePath(now.hole, outside = size.toRect()), OverlayColors.mask)
            fadedIn(motion.eased()) { lines(now.hole) }
            return@Canvas
        }
        motion.drawn = pose
        // A squeezed or turning image leaves parts of the frame bare, which must read as the surround, not the canvas
        if (motion.moving) clipRect(frame.left, frame.top, frame.right, frame.bottom) { drawRect(OverlayColors.mask) }
        val corners = edit.corners
        val image = source?.imageFor(corners)
        if (image != null) {
            // The frame moves by whole pixels, so their edges show. A shrunk preview's pixels are not the image's
            val fullSize = image.width == edit.imageSize.width && image.height == edit.imageSize.height
            val pixelsShow = fullSize && view.screenScale(fit) > 1f
            drawOutputImage(image, edit.imageSize, matrix, if (pixelsShow) FilterQuality.None else FilterQuality.Medium)
        } else if (source != null && corners != null) {
            // The page's own render takes a moment, and until then the photo stands in for it
            clipPath(outlinePath(pose.picture)) { drawPhoto(source, edit.photoSize, pose, corners) }
        }
        if (shown.placing == null) {
            clipRect(frame.left, frame.top, frame.right, frame.bottom, clipOp = ClipOp.Difference) { drawRect(OverlayColors.mask) }
        } else {
            drawPath(outlinePath(pose.hole, outside = size.toRect()), OverlayColors.mask)
        }
        lines(pose.hole)
    }
    val corner = held ?: return
    CornerMagnifier(
        outline = { outline(live() ?: crop, canvasSize) },
        corner = corner,
        top = WindowInsets.statusBars.getTop(density) - top,
        drawScene = {
            source?.let { drawOutputImage(it.photo, crop.edit.photoSize, imageToScreen(crop.shown, canvasSize), FilterQuality.Medium) }
        },
    )
}

/** What one finger holds of the frame or the page's outline. */
private class Hold(
    /** The held corner's place in the page's outline, for the magnifier. */
    val corner: Int? = null,
    /** How far a drag between two points of the oriented image goes, in the pixels [after] and [report] take. */
    val toDelta: (Point, Point) -> Point,
    /** The session a lift after this drag leaves. */
    val after: (Point) -> CropState,
    val report: (Point) -> Unit,
)

private fun DrawScope.drawPhoto(
    source: CropSource,
    photoSize: ImageSize,
    pose: CropPose,
    by: PageCorners,
) {
    pose.photoMatrix(by)?.let { drawOutputImage(source.photo, photoSize, it, FilterQuality.Medium) }
}

/** [draw] at [alpha] as one picture, so lines that cross do not show through each other. */
private fun DrawScope.fadedIn(
    alpha: Float,
    draw: DrawScope.() -> Unit,
) {
    drawContext.canvas.saveLayer(size.toRect(), Paint().also { it.alpha = alpha })
    draw()
    drawContext.canvas.restore()
}

private fun ScreenRect.corners(): List<Offset> = listOf(topLeft, topRight, bottomRight, bottomLeft)

private fun ScreenRect.toShared() = CropRect(left, top, right, bottom)

/**
 * Pixels of the image of [edit] to the crop canvas: its flips, turns and straighten, without its crop, then [view], then
 * [motion] while a turn or flip animates.
 */
private fun imageToCropScreen(
    edit: CropEdit,
    view: CanvasViewState,
    fit: CanvasFit,
    motion: ImageMotion,
): Matrix {
    val transform = edit.transform.copy(crop = null)

    fun map(
        x: Float,
        y: Float,
    ): Offset {
        val oriented = sourceToOutput(Point(x, y), edit.imageSize, transform)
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
 * Frame 12's frame: thirds, a white edge, and white handles just outside the corners and where [cropSideHandle] puts the
 * one of each side, with corners that take a finger within [reach].
 */
private fun DrawScope.drawCropFrame(
    frame: ScreenRect,
    reach: Float,
) {
    val overlay = OverlayColors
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
