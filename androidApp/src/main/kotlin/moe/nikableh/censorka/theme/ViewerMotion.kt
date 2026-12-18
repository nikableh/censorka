package moe.nikableh.censorka.theme

import androidx.compose.animation.core.Easing
import androidx.compose.ui.unit.dp

/**
 * Gestures in Export's full screen preview, with the numbers of Sift's photo viewer. The glide, the 3x double tap and
 * the drag past an edge copy Telegram's photo viewer, as Sift does. The fling does not: each axis runs on its own.
 */
object ViewerMotion {
    /** Telegram's time for a double tap zoom, used for the return from a drag that fell short too. */
    const val GLIDE_MILLIS = 250

    /** `DecelerateInterpolator(1.5f)`, which Sift's glide runs on. */
    val glide: Easing = Easing { 1f - (1f - it) * (1f - it) * (1f - it) }

    const val DOUBLE_TAP_ZOOM = 3f
    const val MAX_ZOOM = 12f

    /** A zoom this close to 1 counts as 1, so a pinch that ends there leaves the image fitted and centred. */
    const val ZOOMED = 1.01f

    /** A zoomed image moves at this part of the finger's speed once past an edge. */
    const val PAST_EDGE_SPEED = 1f / 3f

    /** How far past an edge a fling may carry the image before it comes back. */
    val bounce = 24.dp

    /** Telegram's distance before a move up or down takes hold of the image. */
    val closeStart = 30.dp

    /** A drag up or down closes when it is this many times as long as it is wide. */
    const val CLOSE_STEEPNESS = 2f

    /**
     * The part of the view's height a drag has to cover to close the image. Telegram asks for a sixth, which is a long
     * way for a thumb, and a twelfth closed it by accident.
     */
    const val CLOSE_PART = 1f / 8f

    /** The speed, in dp a second, from which a flick up or down closes short of [CLOSE_PART]. */
    const val CLOSE_FLICK_DP = 1500f

    /** What shows through the black while the image is dragged away, at most. */
    const val CLOSE_BACKDROP_MIN = 0.5f

    /** The drag that takes the black to [CLOSE_BACKDROP_MIN], as a part of the view's width. */
    const val CLOSE_BACKDROP_REACH = 1f / 4f

    /** How long the view has to rest before the part in view is decoded sharper. */
    const val SHARPEN_DELAY_MILLIS = 150L
}
