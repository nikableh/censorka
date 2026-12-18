package moe.nikableh.censorka.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.PathEasing
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

/**
 * Screen changes, with the numbers Android uses between activities. Opening and the back button take
 * `activity_open_*.xml` and `activity_close_*.xml` from frameworks/base. The back gesture takes WM Shell's
 * `CrossActivityBackAnimation` and `DefaultCrossActivityBackAnimation`.
 */
object ScreenMotion {
    const val MOVE_MILLIS = 450

    /** How far both screens move when one opens or closes, and where the screen under a back gesture starts. */
    val shift = 96.dp

    const val OPEN_FADE_DELAY_MILLIS = 50
    const val OPEN_FADE_MILLIS = 83
    const val CLOSE_FADE_DELAY_MILLIS = 35
    const val CLOSE_FADE_MILLIS = 83

    /** The size both screens shrink to at the end of a back gesture. */
    const val BACK_SCALE = 0.9f

    /** The least gap a back gesture leaves between the screen and the display's edge. */
    val backMargin = 8.dp

    const val BACK_RELEASE_MILLIS = 450

    /** The share of the release in which the leaving screen fades out, 90 ms. */
    const val BACK_RELEASE_FADE_SHARE = 0.2f

    const val BACK_SCRIM_ALPHA_LIGHT = 0.2f
    const val BACK_SCRIM_ALPHA_DARK = 0.8f

    /**
     * The length of the timeline Navigation 3 seeks with the back progress. It sets nothing on screen. Once the finger
     * lets go the timeline plays out its rest, so it has to outlast the 90 ms fade after a release at up to 0.9, and a
     * cancel runs back over progress times this.
     */
    const val BACK_SEEK_MILLIS = 1000

    /** `fast_out_extra_slow_in`, the emphasized curve. Compose has no public easing for it. */
    val emphasized: Easing =
        PathEasing(
            Path().apply {
                moveTo(0f, 0f)
                cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
                cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
            },
        )

    /** `BackGestureInterpolator`, which turns the back progress into motion. */
    val backGesture: Easing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
}
