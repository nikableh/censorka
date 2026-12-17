package moe.nikableh.censorka.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.normalizeRulerAngle
import moe.nikableh.censorka.domain.geometry.snapRulerAngle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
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
 * snap step. Sizes are in canvas pixels, and [handleAlong] is how far along the ruler the rotate handle sits from the
 * grip in its middle.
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
 * 360 and below 0. [notch] is the snap step the ruler sits on, which ticks when it changes, and null with snap off.
 */
data class RulerTwist(
    val raw: Float,
    val shown: Float,
    val step: Int?,
    val fingers: List<Offset>,
    val from: Float = raw,
    val turned: Boolean = true,
    val notch: Int? = null,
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
    /** The ruler centre in output pixels. Null puts it at the middle of the image. */
    var centre by mutableStateOf(centre)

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

    fun screenCentre(frame: RulerFrame): Offset = frame.view.outputToScreen(centre ?: frame.fit.outputCentre, frame.fit)

    fun hit(
        at: Offset,
        frame: RulerFrame,
    ): RulerHit {
        val (along, across) = local(at - screenCentre(frame), screenDegrees(shownAngle(frame.angle), frame.view))
        if (abs(across) > frame.halfHeight) return RulerHit.None
        return when {
            Offset(along, across).getDistance() <= frame.controlReach -> RulerHit.Grip
            Offset(along - frame.handleAlong, across).getDistance() <= frame.controlReach -> RulerHit.Handle
            else -> RulerHit.Band
        }
    }

    fun moveBy(
        delta: Offset,
        frame: RulerFrame,
    ) {
        centre = frame.view.screenToOutput(screenCentre(frame) + delta, frame.fit)
    }

    /** The round handle went down at [at]. Turning it about the centre turns the ruler as much. */
    fun startRotate(
        at: Offset,
        frame: RulerFrame,
    ) {
        rotateCentre = screenCentre(frame)
        val angle = shownAngle(frame.angle)
        rotateFrom = angle to screenAtan(at - rotateCentre)
        twist = startAt(angle, frame.step, listOf(at))
    }

    fun rotateTo(at: Offset) {
        val (angle, finger) = rotateFrom ?: return
        val current = twist ?: return
        // Screen angles grow clockwise and ruler angles counterclockwise
        twist = twistAt(angle - (screenAtan(at - rotateCentre) - finger), current.step, listOf(at), current)
    }

    /** A second finger landed on a gesture that started on the ruler. A handle drag in progress carries on as the twist. */
    fun startTwist(
        fingers: List<Offset>,
        frame: RulerFrame,
    ) {
        rotateFrom = null
        val current = twist
        twist =
            if (current !=
                null
            ) {
                twistAt(current.raw, frame.step, fingers, current)
            } else {
                startAt(shownAngle(frame.angle), frame.step, fingers)
            }
    }

    /** One step of a twist. [centroid] is in canvas pixels and the ruler turns and moves about it with the fingers. */
    fun twistBy(
        centroid: Offset,
        pan: Offset,
        rotation: Float,
        fingers: List<Offset>,
        frame: RulerFrame,
    ) {
        val current = twist ?: return
        val moved = centroid + pan + rotate(screenCentre(frame) - centroid, rotation)
        centre = frame.view.screenToOutput(moved, frame.fit)
        twist = twistAt(current.raw - rotation, current.step, fingers, current)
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

    /** Puts a twist on screen without a gesture, for screenshot tests. [fingers] are in output pixels. */
    fun showTwist(
        angle: Float,
        step: Int?,
        fingers: List<Offset>,
        frame: RulerFrame,
    ) {
        twist = twistAt(angle, step, fingers.map { frame.view.outputToScreen(it, frame.fit) })
    }

    /** Puts a match angle drag on screen without a gesture, for screenshot tests. */
    fun showMatch(drag: MatchDrag) {
        match = drag
    }

    private fun startAt(
        angle: Float,
        step: Int?,
        fingers: List<Offset>,
    ) = twistAt(angle, step, fingers, from = angle, turned = false)

    private fun twistAt(
        raw: Float,
        step: Int?,
        fingers: List<Offset>,
        previous: RulerTwist,
    ) = twistAt(raw, step, fingers, previous.from, previous.turned)

    private fun twistAt(
        raw: Float,
        step: Int?,
        fingers: List<Offset>,
        from: Float = raw,
        turned: Boolean = true,
    ): RulerTwist {
        val hasTurned = turned || abs(raw - from) >= TWIST_SLOP_DEGREES
        val shown = if (step != null && hasTurned) snapRulerAngle(raw, step) else normalizeRulerAngle(raw)
        // Before the slop the ruler keeps its unsnapped angle, which must not tick on every small move
        val notch = step?.let { (snapRulerAngle(if (hasTurned) raw else from, it) / it).roundToInt() }
        return RulerTwist(raw, shown, step, fingers, from, hasTurned, notch)
    }
}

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
