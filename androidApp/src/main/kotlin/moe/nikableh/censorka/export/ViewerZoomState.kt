package moe.nikableh.censorka.export

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.nikableh.censorka.theme.ViewerMotion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * Zoom and pan of Export's preview, ported from Sift's `ZoomImageView` without its paging and the slot it opens from.
 * Zoom 1 fits the image to the view, and [pan] is the offset of the image's centre from the view's centre in pixels.
 * Result and Original share one, so the view stays put when the side changes.
 *
 * [bounce] and [closeFlick] are in pixels and pixels a second. [decay] runs a fling.
 */
@Stable
class ViewerZoomState(
    private val scope: CoroutineScope,
    private val decay: DecayAnimationSpec<Float>,
    private val bounce: Float,
    private val closeFlick: Float,
) {
    var zoom by mutableFloatStateOf(1f)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set

    /** True while a glide runs. Gestures wait for it to end, as in Sift. */
    var gliding by mutableStateOf(false)
        private set

    var viewSize by mutableStateOf(Size.Zero)
        private set
    var imageSize by mutableStateOf(IntSize.Zero)
        private set

    private var motion: Job? = null
    private var glides = 0

    val isZoomed: Boolean get() = zoom > ViewerMotion.ZOOMED

    /** Screen pixels per image pixel at zoom 1. */
    val fitScale: Float
        get() =
            if (imageSize.width == 0 || imageSize.height == 0) {
                0f
            } else {
                min(viewSize.width / imageSize.width, viewSize.height / imageSize.height)
            }

    /** Screen pixels per image pixel. */
    val scale: Float get() = fitScale * zoom

    /** Where the image is drawn, in the view's pixels. */
    val imageRect: Rect
        get() {
            val width = imageSize.width * scale
            val height = imageSize.height * scale
            val left = (viewSize.width - width) / 2f + pan.x
            val top = (viewSize.height - height) / 2f + pan.y
            return Rect(left, top, left + width, top + height)
        }

    /**
     * How much of the black shows. A drag to close lets what is under the preview show through, up to half, as in
     * Telegram.
     */
    val backdropAlpha: Float
        get() {
            if (zoom != 1f) return 1f
            val reach = viewSize.width * ViewerMotion.CLOSE_BACKDROP_REACH
            if (reach <= 0f) return 1f
            return max(ViewerMotion.CLOSE_BACKDROP_MIN, 1f - min(abs(pan.y), reach) / reach)
        }

    /** Whether the drag to close would close the preview if let go now. */
    val pastClose: Boolean get() = abs(pan.y) > viewSize.height * ViewerMotion.CLOSE_PART

    /** The view or the image changed shape, and the image may now rest where it no longer can. */
    fun layout(
        view: Size,
        image: IntSize,
    ) {
        if (view == viewSize && image == imageSize) return
        motion?.cancel()
        gliding = false
        viewSize = view
        imageSize = image
        pan = clamp(pan, panLimit(zoom))
    }

    /**
     * How far the pan may go either way at [at]. The image covers the view where it can and sits in the middle where
     * it can't.
     */
    fun panLimit(at: Float = zoom): Offset =
        Offset(
            max(0f, (imageSize.width * fitScale * at - viewSize.width) / 2f),
            max(0f, (imageSize.height * fitScale * at - viewSize.height) / 2f),
        )

    /** A finger came down. It stops a fling or a return from past an edge, but not a glide. */
    fun stop() {
        if (!gliding) motion?.cancel()
    }

    /**
     * One step of a pinch by [factor] around [focus], in view pixels, with the fingers moved by [move] together. The
     * point under the fingers stays under them, and the image never leaves its bounds.
     */
    fun zoomBy(
        factor: Float,
        focus: Offset,
        move: Offset,
    ) {
        if (gliding) return
        val next = (zoom * factor).coerceIn(1f, ViewerMotion.MAX_ZOOM)
        val centred = focus - viewCentre
        var moved = centred - (centred - pan) * (next / zoom) + move
        zoom = next
        if (!isZoomed) {
            zoom = 1f
            moved = Offset.Zero
        }
        pan = clamp(moved, panLimit(zoom))
    }

    /**
     * Moves a zoomed image with the finger, at a third of the speed once past an edge, Telegram's rule. An image with no
     * room to move along an axis stays where it is on it.
     */
    fun drag(move: Offset) {
        val limit = panLimit()
        pan =
            Offset(
                dragAxis(pan.x, move.x, limit.x),
                dragAxis(pan.y, move.y, limit.y),
            )
    }

    /** The image at zoom 1 follows a drag up or down to close by [offset]. */
    fun dragToClose(offset: Float) {
        pan = Offset(0f, offset)
    }

    /** Whether a drag to close let go with [velocity] closes the preview. A hard flick the way it went closes short of the distance. */
    fun closesOnRelease(velocity: Velocity): Boolean {
        val flicked =
            abs(velocity.y) > closeFlick &&
                abs(velocity.y) > abs(velocity.x) * ViewerMotion.CLOSE_STEEPNESS &&
                velocity.y * pan.y > 0f
        return pastClose || flicked
    }

    /** Back to the middle at zoom 1, after a drag to close that fell short. */
    fun settle() = glideTo(1f, Offset.Zero)

    /** Zooms to 3x around [at], or back to 1x when zoomed. */
    fun doubleTap(at: Offset) {
        if (gliding) return
        if (isZoomed) {
            glideTo(1f, Offset.Zero)
            return
        }
        val target = ViewerMotion.DOUBLE_TAP_ZOOM
        val centred = at - viewCentre
        glideTo(target, clamp(centred - (centred - pan) * (target / zoom), panLimit(target)))
    }

    /**
     * A zoomed image let go at [velocity]. Telegram stops a fling dead at an edge, and drops it when the image is let go
     * even a pixel past one, which a flick along an edge nearly always is. Here, as in Sift, each axis runs on its own:
     * one past its edge comes back while the other carries on, and one that reaches its edge at speed runs up to
     * [bounce] past it and returns.
     */
    fun fling(velocity: Velocity) {
        motion?.cancel()
        val limit = panLimit()
        motion =
            scope.launch {
                launch { flingAxis(pan.x, velocity.x, limit.x) { x -> pan = Offset(x, pan.y) } }
                launch { flingAxis(pan.y, velocity.y, limit.y) { y -> pan = Offset(pan.x, y) } }
            }
    }

    /** A zoomed image let go past an edge returns to it. */
    fun springBack() = fling(Velocity.Zero)

    private suspend fun flingAxis(
        start: Float,
        velocity: Float,
        limit: Float,
        set: (Float) -> Unit,
    ) {
        if (limit == 0f) {
            if (start != 0f) animate(start, 0f, animationSpec = edgeSpring) { value, _ -> set(value) }
            return
        }
        var position = start
        if (abs(start) <= limit && velocity != 0f) {
            val reach = limit + bounce
            AnimationState(start, velocity).animateDecay(decay) {
                position = value.coerceIn(-reach, reach)
                set(position)
                if (abs(value) >= reach) cancelAnimation()
            }
        }
        if (abs(position) > limit) {
            animate(position, sign(position) * limit, animationSpec = edgeSpring) { value, _ -> set(value) }
        }
    }

    private fun glideTo(
        toZoom: Float,
        toPan: Offset,
    ) {
        if (zoom == toZoom && pan == toPan) return
        motion?.cancel()
        val fromZoom = zoom
        val fromPan = pan
        val glide = ++glides
        gliding = true
        motion =
            scope.launch {
                try {
                    animate(0f, 1f, animationSpec = tween(ViewerMotion.GLIDE_MILLIS, easing = ViewerMotion.glide)) { f, _ ->
                        zoom = fromZoom + (toZoom - fromZoom) * f
                        pan = fromPan + (toPan - fromPan) * f
                    }
                } finally {
                    // A glide that replaced this one is still running
                    if (glide == glides) gliding = false
                }
            }
    }

    private val viewCentre: Offset get() = Offset(viewSize.width / 2f, viewSize.height / 2f)

    private fun dragAxis(
        position: Float,
        move: Float,
        limit: Float,
    ): Float =
        when {
            limit == 0f -> 0f
            abs(position) > limit -> position + move * ViewerMotion.PAST_EDGE_SPEED
            else -> position + move
        }

    private fun clamp(
        offset: Offset,
        limit: Offset,
    ): Offset = Offset(offset.x.coerceIn(-limit.x, limit.x), offset.y.coerceIn(-limit.y, limit.y))

    private companion object {
        val edgeSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    }
}
