package moe.nikableh.censorka.editor

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.cropGrab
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

/**
 * Where the oriented image sits in the crop canvas: fitted inside [area] and centred. [scale] is canvas pixels per
 * oriented image pixel.
 */
internal data class CropFit(
    val origin: Offset,
    val scale: Float,
) {
    fun toScreen(point: Offset): Offset = origin + point * scale

    fun toScreen(rect: CropRect): ScreenRect = ScreenRect(toScreen(Offset(rect.left, rect.top)), toScreen(Offset(rect.right, rect.bottom)))

    companion object {
        fun of(
            area: ScreenRect,
            oriented: ImageSize,
        ): CropFit {
            val scale = min(area.width / oriented.width, area.height / oriented.height)
            val origin = area.center - Offset(oriented.width * scale / 2f, oriented.height * scale / 2f)
            return CropFit(origin, scale)
        }
    }
}

/**
 * The image as the crop session shows it and the frame over it. A drag draws [CropState.edit]'s dragged frame
 * live and reports how far it went once on lift. A second finger, a cancelled stream or a session that changes under the
 * drag reports nothing.
 */
@Composable
internal fun CropCanvas(
    crop: CropState,
    imageSize: ImageSize,
    source: ImageBitmap?,
    onDrag: (CropGrab, Point) -> Unit,
    modifier: Modifier = Modifier,
) {
    var live by remember { mutableStateOf<CropRect?>(null) }
    // A new frame from the ViewModel ends any drawn drag, such as one that a turn arrived in the middle of
    LaunchedEffect(crop) { live = null }
    val motion = remember { CropMotion() }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    motion.follow(crop.edit, animate = motionScale > 0f)
    val progress = motion.progress
    LaunchedEffect(progress) { progress.animateTo(1f, tween(TURN_MILLIS, easing = LinearEasing)) }
    val currentCrop by rememberUpdatedState(crop)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val density = LocalDensity.current
    val inset = with(density) { Layout.screenMargin.toPx() }
    val reach = with(density) { Sizes.touchTarget.toPx() / 2 }
    val maxExcluded = with(density) { MaxExcludedHeight.toPx() }
    BackGestureExclusions { canvas ->
        val area = ScreenRect(inset, inset, canvas.width - inset, canvas.height - inset)
        cropExclusions(CropFit.of(area, crop.orientedSize).toScreen(crop.rect), reach, maxExcluded)
    }
    Canvas(
        modifier =
            modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val session = currentCrop
                    val area = ScreenRect(inset, inset, size.width - inset, size.height - inset)
                    val fit = CropFit.of(area, session.orientedSize)
                    val grab = cropGrab(fit.toScreen(session.rect).toShared(), down.position.toPoint(), reach) ?: return@awaitEachGesture
                    down.consume()
                    var dragged: Point? = null
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || currentCrop != session) {
                            cancelled = true
                            event.changes.forEach { it.consume() }
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            cancelled = change.isConsumed
                            break
                        }
                        val moved = (change.position - down.position) / fit.scale
                        val delta = Point(moved.x, moved.y)
                        dragged = delta
                        live = session.edit.dragged(grab, delta).crop
                        change.consume()
                    }
                    live = null
                    if (!cancelled) dragged?.let { currentOnDrag(grab, it) }
                    if (cancelled) awaitAllUp()
                }
            },
    ) {
        val area = ScreenRect(inset, inset, size.width - inset, size.height - inset)
        motion.area = area
        val fit = CropFit.of(area, crop.orientedSize)
        val shown = live ?: crop.rect
        val frame = motion.frame(fit.toScreen(shown))
        // A squeezed or turning image leaves parts of the frame bare, which must read as the surround, not the canvas
        if (motion.moving) clipRect(frame.left, frame.top, frame.right, frame.bottom) { drawRect(OverlayColors.mask) }
        if (source != null) {
            val matrix = sourceToCropScreen(imageSize, crop, fit, motion.current(), area.center)
            drawOutputImage(source, imageSize, matrix, FilterQuality.Medium)
        }
        drawCropFrame(frame)
    }
}

private fun ScreenRect.toShared() = CropRect(left, top, right, bottom)

private fun Offset.toPoint() = Point(x, y)

private suspend fun AwaitPointerEventScope.awaitAllUp() {
    while (awaitPointerEvent().changes.any { it.pressed }) Unit
}

/**
 * Source pixels to the crop canvas: flips, turns and straighten of the session, without its crop, then [motion] about
 * [centre] while a turn or flip animates.
 */
private fun sourceToCropScreen(
    imageSize: ImageSize,
    crop: CropState,
    fit: CropFit,
    motion: ImageMotion,
    centre: Offset,
): Matrix {
    val transform = crop.transform.copy(crop = null)

    fun map(
        x: Float,
        y: Float,
    ): Offset {
        val oriented = sourceToOutput(Point(x, y), imageSize, transform)
        return motion.apply(fit.toScreen(Offset(oriented.x, oriented.y)), centre)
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
 * Frame 12's frame: the mask outside it, thirds, a white edge, and white handles just outside the corners and the
 * middle of each side.
 */
private fun DrawScope.drawCropFrame(frame: ScreenRect) {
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
    val sideX = min(side, frame.width / THIRDS)
    val sideY = min(side, frame.height / THIRDS)
    val radius = CornerRadius(thick / 2)
    val centre = frame.center
    listOf(
        rectFrom(Offset(centre.x - sideX / 2, t), Offset(centre.x + sideX / 2, frame.top)),
        rectFrom(Offset(centre.x - sideX / 2, frame.bottom), Offset(centre.x + sideX / 2, b)),
        rectFrom(Offset(l, centre.y - sideY / 2), Offset(frame.left, centre.y + sideY / 2)),
        rectFrom(Offset(frame.right, centre.y - sideY / 2), Offset(r, centre.y + sideY / 2)),
    ).forEach { drawRoundRect(overlay.paper, it.topLeft, it.size, radius) }
}

private fun rectFrom(
    a: Offset,
    b: Offset,
): ScreenRect = ScreenRect(min(a.x, b.x), min(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))

private const val THIRDS = 3
