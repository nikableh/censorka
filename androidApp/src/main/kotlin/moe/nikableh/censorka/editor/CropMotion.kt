package moe.nikableh.censorka.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.util.lerp
import moe.nikableh.censorka.domain.geometry.CropEdit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.geometry.Rect as ScreenRect

/**
 * How far the crop image still is from where the session puts it while a turn or flip animates: a turn clockwise in
 * degrees and a scale on each axis, both about the image's centre on screen and applied in that order after the scale.
 * [Rest] draws the session as it is.
 */
internal data class ImageMotion(
    val degrees: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
) {
    /** [point] on screen moved by this motion about [centre]. Rest returns it untouched, so the end draws exactly. */
    fun apply(
        point: Offset,
        centre: Offset,
    ): Offset {
        if (this == Rest) return point
        val radians = degrees * PI / 180.0
        val c = cos(radians).toFloat()
        val s = sin(radians).toFloat()
        val x = (point.x - centre.x) * scaleX
        val y = (point.y - centre.y) * scaleY
        return Offset(centre.x + x * c - y * s, centre.y + x * s + y * c)
    }

    /** What is left of this motion [fraction] of the way to rest. */
    fun remaining(fraction: Float): ImageMotion =
        if (fraction >= 1f) Rest else ImageMotion(lerp(degrees, 0f, fraction), lerp(scaleX, 1f, fraction), lerp(scaleY, 1f, fraction))

    /**
     * This motion with a quarter turn of the image under it, so the image still shows where it was. [scale] is the
     * old fit over the new one, since the turned image fits the canvas at another size.
     */
    fun thenTurn(
        clockwise: Boolean,
        scale: Float,
    ): ImageMotion = ImageMotion(degrees + if (clockwise) -QUARTER else QUARTER, scaleY * scale, scaleX * scale)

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
    fun scale() = CropFit.of(area, before.orientedSize).scale / CropFit.of(area, after.orientedSize).scale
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
 * during composition, the canvas reads [current] while it draws and sets [area] there. A turn or flip in the middle of
 * another one starts from where the image is. Other changes keep a running motion, except a jump in turns or flips such
 * as Reset, which ends it. [progress] runs on [TurnEasing], so its value is already eased.
 */
@Stable
internal class CropMotion {
    /** Where the canvas last fitted the oriented image. Nothing animates before the first draw. */
    var area: ScreenRect? = null

    private var shown: CropEdit? = null
    private var from = ImageMotion.Rest

    /** 0 at the start of the motion and 1 at rest. A new turn or flip gets a new one. */
    var progress: Animatable<Float, AnimationVector1D> = Animatable(1f)
        private set

    /** [animate] is false while the system's animator duration scale is 0, so a turn does not move at all. */
    fun follow(
        edit: CropEdit,
        animate: Boolean,
    ) {
        val before = shown
        shown = edit
        if (before == null || before == edit) return
        val now = Snapshot.withoutReadObservation { current() }
        val next = area?.takeIf { animate }?.let { turnOrFlipMotion(now, before, edit, it) }
        if (next != null) {
            from = next
            progress = Animatable(0f)
        } else if (!animate || !edit.sameTurnsAndFlips(before)) {
            from = ImageMotion.Rest
            progress = Animatable(1f)
        }
    }

    fun current(): ImageMotion = from.remaining(progress.value)

    /** The crop frame fades in while the image moves under it. */
    fun frameAlpha(): Float = if (from == ImageMotion.Rest) 1f else progress.value
}

private fun CropEdit.sameTurnsAndFlips(other: CropEdit) =
    quarterTurns == other.quarterTurns && flipHorizontal == other.flipHorizontal && flipVertical == other.flipVertical

internal const val TURN_MILLIS = 240

/** Material's standard curve, as the prototype turns the image. */
internal val TurnEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private const val QUARTER = 90f
