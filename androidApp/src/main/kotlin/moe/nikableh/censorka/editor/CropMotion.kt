package moe.nikableh.censorka.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.util.lerp
import moe.nikableh.censorka.domain.geometry.CropEdit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.geometry.Rect as ScreenRect

/**
 * How far the crop image still is from where the session puts it while a turn or flip animates: a turn clockwise in
 * degrees and a scale on each axis, both about the middle of the canvas and applied in that order after the scale, and
 * then [shift] in screen pixels. [Rest] draws the session as it is.
 */
internal data class ImageMotion(
    val degrees: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val shift: Offset = Offset.Zero,
) {
    /** [point] on screen moved by this motion about [centre]. Rest returns it untouched, so the end draws exactly. */
    fun apply(
        point: Offset,
        centre: Offset,
    ): Offset {
        if (this == Rest) return point
        return centre + turnedAndScaled(point - centre) + shift
    }

    private fun turnedAndScaled(offset: Offset): Offset {
        val radians = degrees * PI / 180.0
        val c = cos(radians).toFloat()
        val s = sin(radians).toFloat()
        val x = offset.x * scaleX
        val y = offset.y * scaleY
        return Offset(x * c - y * s, x * s + y * c)
    }

    /** What is left of this motion [fraction] of the way to rest. */
    fun remaining(fraction: Float): ImageMotion =
        if (fraction >= 1f) {
            Rest
        } else {
            ImageMotion(
                degrees = lerp(degrees, 0f, fraction),
                scaleX = lerp(scaleX, 1f, fraction),
                scaleY = lerp(scaleY, 1f, fraction),
                shift = lerp(shift, Offset.Zero, fraction),
            )
        }

    /** This motion of an image drawn at the fit, so it shows where a view at [zoom] and [pan] had it. */
    fun overView(
        zoom: Float,
        pan: Offset,
    ): ImageMotion = copy(scaleX = scaleX * zoom, scaleY = scaleY * zoom, shift = shift + turnedAndScaled(pan))

    /**
     * This motion with a quarter turn of the image under it, so the image still shows where it was. [scale] is the
     * old fit over the new one, since the turned image fits the canvas at another size.
     */
    fun thenTurn(
        clockwise: Boolean,
        scale: Float,
    ): ImageMotion = ImageMotion(degrees + if (clockwise) -QUARTER else QUARTER, scaleY * scale, scaleX * scale, shift)

    /** This motion with a mirror of the image under it, left to right when [horizontal]. */
    fun thenFlip(horizontal: Boolean): ImageMotion = if (horizontal) copy(scaleX = -scaleX) else copy(scaleY = -scaleY)

    companion object {
        val Rest = ImageMotion()
    }
}

/**
 * The motion that shows [after] where [before] stood, on top of [current], when [after] is one quarter turn or one flip
 * of [before]. Null for any other change. [area] is where the canvas fits the oriented image.
 */
internal fun turnOrFlipMotion(
    current: ImageMotion,
    before: CropEdit,
    after: CropEdit,
    area: ScreenRect,
): ImageMotion? {
    fun scale() = CanvasFit.of(area, before.orientedSize).fitScale / CanvasFit.of(area, after.orientedSize).fitScale
    return when (after) {
        before.turnedRight() -> current.thenTurn(clockwise = true, scale())
        before.turnedLeft() -> current.thenTurn(clockwise = false, scale())
        before.flippedHorizontally() -> current.thenFlip(horizontal = true)
        before.flippedVertically() -> current.thenFlip(horizontal = false)
        else -> null
    }
}

/**
 * Animates quarter turns and flips of a crop session for [TURN_MILLIS]. Each new session state goes through [follow]
 * during composition, the canvas reads [current] and [frame] while it draws and sets [area] there. Only the image and
 * the frame's place move, so the mask and the frame's lines stay at full strength. A turn or flip in the middle of
 * another one starts from where the image and the frame are, and one in a zoomed view zooms out to the fit on its way, so
 * the whole new frame shows. Other changes keep a running motion, except a jump in
 * turns or flips such as Reset, which ends it. [progress] runs linearly and each motion eases it with its own curve.
 */
@Stable
internal class CropMotion {
    /** Where the canvas last fitted the oriented image. Nothing animates before the first draw. */
    var area: ScreenRect? = null

    private var shown: CropEdit? = null
    private var from = ImageMotion.Rest
    private var fromFrame: ScreenRect? = null
    private var easing: Easing = StandardEasing

    /** 0 at the start of the motion and 1 at rest, linear in time. A new turn or flip gets a new one. */
    var progress: Animatable<Float, AnimationVector1D> = Animatable(1f)
        private set

    /** True while a turn or flip moves the image, so parts of the frame may have no image under them. */
    val moving: Boolean get() = from != ImageMotion.Rest && progress.value < 1f

    /**
     * [animate] is false while the system's animator duration scale is 0, so a turn does not move at all. Any change of
     * turns or flips resets [view].
     */
    fun follow(
        edit: CropEdit,
        animate: Boolean,
        view: CanvasViewState,
    ) {
        val before = shown
        shown = edit
        if (before == null || before == edit) return
        val area = area?.takeIf { animate }
        val now = Snapshot.withoutReadObservation { current().overView(view.zoom, view.pan) }
        val turned = !edit.sameTurnsAndFlips(before)
        val next = area?.let { turnOrFlipMotion(now, before, edit, it) }
        if (area != null && next != null) {
            fromFrame = Snapshot.withoutReadObservation { frame(view.cropToScreen(before.crop, CanvasFit.of(area, before.orientedSize))) }
            from = next
            easing = if (edit.quarterTurns == before.quarterTurns) FlipEasing else StandardEasing
            progress = Animatable(0f)
        } else if (!animate || turned) {
            from = ImageMotion.Rest
            fromFrame = null
            progress = Animatable(1f)
        }
        if (turned) view.reset()
    }

    fun current(): ImageMotion = from.remaining(eased())

    /** Where to draw the crop frame whose resting place is [target]: on its way there from where it stood. */
    fun frame(target: ScreenRect): ScreenRect {
        val start = fromFrame ?: return target
        val fraction = eased()
        return if (fraction >= 1f) target else lerp(start, target, fraction)
    }

    private fun eased(): Float = if (progress.value >= 1f) 1f else easing.transform(progress.value)
}

private fun CropEdit.sameTurnsAndFlips(other: CropEdit) =
    quarterTurns == other.quarterTurns && flipHorizontal == other.flipHorizontal && flipVertical == other.flipVertical

internal const val TURN_MILLIS = 240

/** Material's standard curve, as the prototype turns the image. The form slide of two form chips runs on it too. */
internal val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * A flip squeezes the image through zero width halfway, so it needs a curve that is symmetric about the middle. On
 * [StandardEasing] the zero came after about 30 ms and the rest read as a small image growing back.
 */
internal val FlipEasing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)

private const val QUARTER = 90f
