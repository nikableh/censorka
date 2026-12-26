package moe.nikableh.censorka.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.normalizeRulerAngle
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.domain.geometry.snapRulerAngle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What a touch on the ruler lands on. A touch on the band itself still draws, and a twist starting there turns the ruler. */
enum class RulerHit {
    None,
    Band,
    Grip,
    Handle,
}

/**
 * What the ruler gestures need from the current composition. [angle] is the ruler angle in `UiState`, [step] the active
 * snap step. Sizes are in canvas pixels. The grip sits halfway along the ruler and the rotate handle [handleAlong] from it, both
 * on the ruler's middle line. The ruler turns about its own middle.
 */
class RulerFrame(
    val fit: CanvasFit,
    val view: CanvasViewState,
    val angle: Float,
    val step: Int?,
    val halfHeight: Float,
    val controlReach: Float,
    val handleAlong: Float,
    val onRotated: (Float) -> Unit,
)

/**
 * A twist or a handle drag in progress. [shown] is the angle the ruler draws at from 0 until 360, snapped while snap
 * is on once the gesture has [turned] past [TWIST_SLOP_DEGREES] from [from], the angle it started at. [raw] runs past
 * 360 and below 0.
 */
data class RulerTwist(
    val raw: Float,
    val shown: Float,
    val step: Int?,
    val from: Float = raw,
    val turned: Boolean = true,
)

// A touch that never turns this far keeps a typed or matched angle exact instead of snapping it
const val TWIST_SLOP_DEGREES: Float = 1f

/** Match angle's drag, frame 38: where the finger went down and where it is, in source pixels and on screen. */
data class MatchDrag(
    val from: Point,
    val fromScreen: Offset,
    val to: Point,
    val toScreen: Offset,
)

/**
 * The ruler's place and any ruler gesture in progress. Compose state in the app, as the spec keeps the ruler position
 * out of `UiState`. The centre is in output pixels, so the ruler stays on the same text while the view pans, zooms and
 * turns. The angle lives in `UiState`, and a twist reports it once on gesture end.
 */
@Stable
class RulerViewState(
    centre: Offset? = null,
) {
    /** The ruler centre in output pixels. Null until the ruler first opens, and it draws in the middle of the view until then. */
    var centre by mutableStateOf(centre)
        private set

    // The output size the ruler was put in view on, or null once a finger has moved it
    private var laidOn: ImageSize? = null

    var twist by mutableStateOf<RulerTwist?>(null)
        private set

    var match by mutableStateOf<MatchDrag?>(null)
        private set

    // A finished twist keeps showing its angle until UiState catches up, so the ruler does not flick back for a frame
    private var settled by mutableStateOf<Pair<Float, Float>?>(null)
    private var rotateFrom: Pair<Float, Float>? = null
    private var rotateCentre: Offset = Offset.Zero

    /** The angle the ruler draws at, from 0 until 360. */
    fun shownAngle(stateAngle: Float): Float {
        twist?.let { return it.shown }
        settled?.let { (from, angle) -> if (from == stateAngle) return angle }
        return stateAngle
    }

    /** Drops a settled angle once `UiState` holds another one. */
    fun onStateAngle(stateAngle: Float) {
        if (settled?.first != stateAngle) settled = null
    }

    /** Puts the ruler in the middle of the view, wherever the view is on the image. */
    fun centreInView(
        fit: CanvasFit,
        view: CanvasViewState,
    ) {
        centre = view.middle(fit)
        laidOn = fit.outputSize
    }

    /**
     * The ruler came on screen. It opens in the middle of the view the first time and stays on its place on the image
     * after that. The ViewModel gives it the angle that lies level there. A crop moves the output pixels under it, so a
     * ruler no finger has moved goes back to the middle.
     */
    fun onShown(
        fit: CanvasFit,
        view: CanvasViewState,
    ) {
        val laid = laidOn
        if (centre == null || (laid != null && laid != fit.outputSize)) centreInView(fit, view)
    }

    fun screenCentre(frame: RulerFrame): Offset = frame.view.outputToScreen(outputCentre(frame), frame.fit)

    /** Where the ruler lies on the image, for a stroke to run along. */
    fun place(
        frame: RulerFrame,
        imageSize: ImageSize,
        transform: ImageTransform,
    ): RulerPlace {
        val (x, y) = outputCentre(frame)
        return RulerPlace(outputToSource(Point(x, y), imageSize, transform), frame.halfHeight / frame.view.screenScale(frame.fit))
    }

    fun hit(
        at: Offset,
        frame: RulerFrame,
    ): RulerHit {
        val (along, across) = local(at - screenCentre(frame), screenDegrees(shownAngle(frame.angle), frame.view))
        // The controls come first, since they lie on the band
        return when {
            Offset(along, across).getDistance() <= frame.controlReach -> RulerHit.Grip
            Offset(along - frame.handleAlong, across).getDistance() <= frame.controlReach -> RulerHit.Handle
            abs(across) <= frame.halfHeight -> RulerHit.Band
            else -> RulerHit.None
        }
    }

    fun moveBy(
        delta: Offset,
        frame: RulerFrame,
    ) {
        moveTo(screenCentre(frame) + delta, frame)
    }

    /** The round handle went down at [at]. Turning it about the centre turns the ruler as much. */
    fun startRotate(
        at: Offset,
        frame: RulerFrame,
    ) {
        rotateCentre = screenCentre(frame)
        val angle = shownAngle(frame.angle)
        rotateFrom = angle to screenAtan(at - rotateCentre)
        twist = startAt(angle, frame.step)
    }

    fun rotateTo(at: Offset) {
        val (angle, finger) = rotateFrom ?: return
        val current = twist ?: return
        // Screen angles grow clockwise and ruler angles counterclockwise
        twist = twistAt(angle - (screenAtan(at - rotateCentre) - finger), current.step, current)
    }

    /** A second finger landed on a gesture that started on the ruler. A handle drag in progress carries on as the twist. */
    fun startTwist(frame: RulerFrame) {
        rotateFrom = null
        val current = twist
        twist = if (current != null) twistAt(current.raw, frame.step, current) else startAt(shownAngle(frame.angle), frame.step)
    }

    /** One step of a twist. [centroid] is in canvas pixels and the ruler turns and moves about it with the fingers. */
    fun twistBy(
        centroid: Offset,
        pan: Offset,
        rotation: Float,
        frame: RulerFrame,
    ) {
        val current = twist ?: return
        val moved = centroid + pan + rotate(screenCentre(frame) - centroid, rotation)
        moveTo(moved, frame)
        twist = twistAt(current.raw - rotation, current.step, current)
    }

    /** The twist or handle drag ended. Reports the angle it shows, or nothing when it never turned. */
    fun finishTwist(frame: RulerFrame) {
        val done = twist ?: return
        if (!done.turned) return cancelTwist()
        twist = null
        rotateFrom = null
        settled = frame.angle to done.shown
        frame.onRotated(done.shown)
    }

    fun cancelTwist() {
        twist = null
        rotateFrom = null
    }

    fun startMatch(
        point: Point,
        at: Offset,
    ) {
        match = MatchDrag(point, at, point, at)
    }

    fun matchTo(
        point: Point,
        at: Offset,
    ) {
        match = match?.copy(to = point, toScreen = at)
    }

    fun endMatch(): MatchDrag? = match.also { match = null }

    fun cancelMatch() {
        match = null
    }

    /** Puts a match angle drag on screen without a gesture, for screenshot tests. */
    fun showMatch(drag: MatchDrag) {
        match = drag
    }

    private fun outputCentre(frame: RulerFrame): Offset = centre ?: frame.view.middle(frame.fit)

    private fun moveTo(
        at: Offset,
        frame: RulerFrame,
    ) {
        centre = frame.view.screenToOutput(at, frame.fit)
        laidOn = null
    }

    private fun startAt(
        angle: Float,
        step: Int?,
    ) = twistAt(angle, step, from = angle, turned = false)

    private fun twistAt(
        raw: Float,
        step: Int?,
        previous: RulerTwist,
    ) = twistAt(raw, step, previous.from, previous.turned)

    private fun twistAt(
        raw: Float,
        step: Int?,
        from: Float = raw,
        turned: Boolean = true,
    ): RulerTwist {
        val hasTurned = turned || abs(raw - from) >= TWIST_SLOP_DEGREES
        val shown = if (step != null && hasTurned) snapRulerAngle(raw, step) else normalizeRulerAngle(raw)
        return RulerTwist(raw, shown, step, from, hasTurned)
    }
}

/** The point of the image in the middle of the canvas area, in output pixels. */
private fun CanvasViewState.middle(fit: CanvasFit): Offset = screenToOutput(fit.centre, fit)

/** The ruler's turn on screen in degrees clockwise, as `graphicsLayer` takes it. The view rotation turns it with the image. */
fun screenDegrees(
    rulerDegrees: Float,
    view: CanvasViewState,
): Float = view.rotationDegrees - rulerDegrees

/** [offset] as distances along and across a line at [degrees] clockwise. */
fun local(
    offset: Offset,
    degrees: Float,
): Pair<Float, Float> {
    val radians = degrees * PI / 180.0
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()
    return (offset.x * c + offset.y * s) to (-offset.x * s + offset.y * c)
}

private fun screenAtan(offset: Offset): Float = (atan2(offset.y.toDouble(), offset.x.toDouble()) * 180.0 / PI).toFloat()

private fun rotate(
    offset: Offset,
    degrees: Float,
): Offset {
    if (degrees == 0f) return offset
    val radians = degrees * PI / 180.0
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()
    return Offset(offset.x * c - offset.y * s, offset.x * s + offset.y * c)
}
