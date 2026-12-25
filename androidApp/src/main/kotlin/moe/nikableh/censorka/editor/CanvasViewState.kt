package moe.nikableh.censorka.editor

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Matrix
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.DetentTurn
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.theme.ViewerMotion
import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where the output image sits when the view is reset: centred in the canvas area and scaled to fit it.
 * [fitScale] is screen pixels per output pixel.
 */
data class CanvasFit(
    val centre: Offset,
    val fitScale: Float,
    val outputSize: ImageSize,
) {
    val outputCentre: Offset get() = Offset(outputSize.width / 2f, outputSize.height / 2f)

    companion object {
        fun of(
            area: Rect,
            outputSize: ImageSize,
        ): CanvasFit =
            CanvasFit(
                centre = area.center,
                fitScale = min(area.width / outputSize.width, area.height / outputSize.height),
                outputSize = outputSize,
            )
    }
}

/**
 * The two-finger view: zoom relative to the fit, rotation in degrees clockwise and pan in screen pixels from the fit
 * centre. View state only, never saved and never exported.
 *
 * A screen point s shows the output point p where s = fit centre + [pan] + R([rotationDegrees]) * ([zoom] * fit scale *
 * (p - output centre)).
 *
 * [minZoom] is the smallest zoom, which crop raises to the fit.
 */
@Stable
class CanvasViewState(
    private val minZoom: Float = MIN_ZOOM,
) {
    var zoom by mutableFloatStateOf(1f)
        private set
    var rotationDegrees by mutableFloatStateOf(0f)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set

    val isReset: Boolean get() = zoom == 1f && rotationDegrees == 0f && pan == Offset.Zero

    /** What the zoom chip shows: zoom in whole percent and the rotation in whole degrees from -179 to 180. */
    val zoomPercent: Int get() = (zoom * 100).roundToInt()
    val rotationShown: Int
        get() {
            val whole = rotationDegrees.roundToInt().mod(360)
            return if (whole > 180) whole - 360 else whole
        }

    fun reset() {
        moves++
        zoom = 1f
        rotationDegrees = 0f
        pan = Offset.Zero
    }

    /** Counts [reset] and [transformBy], so a glide gives way to a finger or the zoom chip. */
    var moves = 0
        private set

    val target: ViewTarget get() = ViewTarget(zoom, pan, rotationDegrees)

    /**
     * The zoom and pan that put [box], in output pixels, in the middle of [area] at [FOCUS_FILL] of the area's tighter
     * side, with the view turned to [rotation]. Zoom stays within [minZoom] and [MAX_ZOOM].
     */
    fun focusTarget(
        box: Rect,
        fit: CanvasFit,
        area: Rect,
        rotation: Float = rotationDegrees,
    ): ViewTarget {
        val radians = rotation * PI / 180.0
        val c = abs(cos(radians)).toFloat()
        val s = abs(sin(radians)).toFloat()
        val across = (box.width * c + box.height * s) * fit.fitScale
        val down = (box.width * s + box.height * c) * fit.fitScale
        val fill = min(area.width / across.coerceAtLeast(Float.MIN_VALUE), area.height / down.coerceAtLeast(Float.MIN_VALUE))
        val newZoom = (FOCUS_FILL * fill).coerceIn(minZoom, MAX_ZOOM)
        val offCentre = ((box.center - fit.outputCentre) * (newZoom * fit.fitScale)).rotate(rotation)
        return ViewTarget(newZoom, area.center - fit.centre - offCentre, rotation)
    }

    /**
     * The view that has [spot], a place on the screen, whole inside [area] after a zoom by [zoomChange], with the least
     * pan. A spot larger than the area sits in its middle.
     */
    fun revealTarget(
        spot: Rect,
        fit: CanvasFit,
        area: Rect,
        zoomChange: Float,
    ): ViewTarget {
        val newZoom = (zoom * zoomChange).coerceIn(minZoom, MAX_ZOOM)
        val applied = newZoom / zoom
        val at =
            Offset(
                within(spot.center.x, spot.width * applied, area.left, area.right),
                within(spot.center.y, spot.height * applied, area.top, area.bottom),
            )
        return ViewTarget(newZoom, at - fit.centre - (spot.center - fit.centre - pan) * applied, rotationDegrees)
    }

    private fun within(
        centre: Float,
        length: Float,
        from: Float,
        to: Float,
    ): Float = if (length >= to - from) (from + to) / 2 else centre.coerceIn(from + length / 2, to - length / 2)

    /** Moves to [target] over [ViewerMotion.GLIDE_MILLIS]. A [transformBy] or [reset] meanwhile ends it where it stands. */
    suspend fun glideTo(target: ViewTarget) {
        val start = moves
        val fromZoom = zoom
        val fromPan = pan
        val fromRotation = rotationDegrees
        // The shorter way round
        val turn = (target.rotationDegrees - fromRotation).IEEErem(360f)
        animate(0f, 1f, animationSpec = tween(ViewerMotion.GLIDE_MILLIS, easing = ViewerMotion.glide)) { f, _ ->
            if (moves != start) return@animate
            // Zoom is a ratio, so it moves at an even rate on a log scale
            zoom = fromZoom * (target.zoom / fromZoom).pow(f)
            pan = fromPan + (target.pan - fromPan) * f
            rotationDegrees = if (f == 1f) target.rotationDegrees else fromRotation + turn * f
        }
    }

    /**
     * Applies one step of a two-finger gesture. [centroid] is relative to the fit centre. The point under the
     * centroid stays under it while zoom and rotation turn about it, and [panChange] then moves everything.
     */
    fun transformBy(
        centroid: Offset,
        panChange: Offset,
        zoomChange: Float,
        rotationChange: Float,
    ) {
        moves++
        val newZoom = (zoom * zoomChange).coerceIn(minZoom, MAX_ZOOM)
        val appliedZoom = newZoom / zoom
        pan = centroid + panChange + (pan - centroid).rotate(rotationChange) * appliedZoom
        zoom = newZoom
        rotationDegrees += rotationChange
    }

    /** Keeps the pan within [limit] of the fit either way on each axis. */
    fun limitPan(limit: Offset) {
        pan = Offset(pan.x.coerceIn(-limit.x, limit.x), pan.y.coerceIn(-limit.y, limit.y))
    }

    /** The rotation of the two-finger gesture in progress, which knows how it stands with the detent at 0. */
    private var twist: DetentTurn? = null

    /**
     * How many times a two-finger gesture has brought the rotation onto 0 or a whole turn, which the app turns into a
     * haptic tick. [reset] and [transformBy] do not count.
     */
    var detentLandings by mutableIntStateOf(0)
        private set

    /** Starts a two-finger gesture, so how the last one stood with the detent does not carry over. */
    fun startTwist() {
        twist = null
    }

    /** [transformBy] for a two-finger gesture, with 0 and whole turns as sticky detents for the rotation. */
    fun twistBy(
        centroid: Offset,
        panChange: Offset,
        zoomChange: Float,
        rotationChange: Float,
    ) {
        val start = twist?.takeIf { it.shown == rotationDegrees } ?: DetentTurn(rotationDegrees)
        val turn = start.turnedBy(rotationChange)
        twist = turn
        if (turn.onDetent && turn.shown != rotationDegrees) detentLandings++
        transformBy(centroid, panChange, zoomChange, turn.shown - rotationDegrees)
        // Adding the applied change back can leave a rounding error, and the detent has to read as exactly 0
        rotationDegrees = turn.shown
    }

    fun outputToScreen(
        point: Offset,
        fit: CanvasFit,
    ): Offset = fit.centre + pan + ((point - fit.outputCentre) * (zoom * fit.fitScale)).rotate(rotationDegrees)

    fun screenToOutput(
        point: Offset,
        fit: CanvasFit,
    ): Offset = fit.outputCentre + (point - fit.centre - pan).rotate(-rotationDegrees) / (zoom * fit.fitScale)

    /** [outputToScreen] as a matrix, for drawing in the output frame. */
    fun outputToScreenMatrix(fit: CanvasFit): Matrix {
        val origin = outputToScreen(Offset.Zero, fit)
        val unitX = outputToScreen(Offset(1f, 0f), fit) - origin
        val unitY = outputToScreen(Offset(0f, 1f), fit) - origin
        return Matrix().apply {
            values[Matrix.ScaleX] = unitX.x
            values[Matrix.SkewY] = unitX.y
            values[Matrix.SkewX] = unitY.x
            values[Matrix.ScaleY] = unitY.y
            values[Matrix.TranslateX] = origin.x
            values[Matrix.TranslateY] = origin.y
        }
    }

    /** Canvas pixels per output pixel. Output pixels are source pixels, since crop and straighten do not scale. */
    fun screenScale(fit: CanvasFit): Float = zoom * fit.fitScale

    /** Maps a touch to source image pixels, where layer geometry lives. */
    fun screenToSource(
        point: Offset,
        fit: CanvasFit,
        imageSize: ImageSize,
        transform: ImageTransform,
    ): Point {
        val output = screenToOutput(point, fit)
        return outputToSource(Point(output.x, output.y), imageSize, transform)
    }

    companion object {
        const val MIN_ZOOM = 0.25f
        const val MAX_ZOOM = 40f

        /** A located layer takes this much of the canvas area, so its handles and what lies round it stay in view. */
        const val FOCUS_FILL = 2f / 3f
    }
}

/** A view to glide to, as [CanvasViewState] holds it. */
data class ViewTarget(
    val zoom: Float,
    val pan: Offset,
    val rotationDegrees: Float,
)

private fun Offset.rotate(degrees: Float): Offset {
    if (degrees == 0f) return this
    val radians = degrees * PI / 180.0
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()
    return Offset(x * c - y * s, x * s + y * c)
}
