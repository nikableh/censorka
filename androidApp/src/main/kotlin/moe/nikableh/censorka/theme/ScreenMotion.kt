package moe.nikableh.censorka.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.PathEasing
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

/**
 * Screen changes. Opening has the numbers of Android's own `activity_open_enter.xml` and `activity_open_exit.xml`.
 * Going back has chosen numbers that copy the look of the system's back animation from memory, not from its source:
 * the leaving screen shrinks to 90% and ends [backMargin] from the side the finger moves to.
 */
object ScreenMotion {
    const val OPEN_MILLIS = 450
    const val OPEN_FADE_DELAY_MILLIS = 50
    const val OPEN_FADE_MILLIS = 83
    val openShift = 96.dp

    const val BACK_SCALE = 0.9f
    const val BACK_SHRINK_MILLIS = 360
    const val BACK_FADE_MILLIS = 90
    val backMargin = 8.dp

    /** `fast_out_extra_slow_in`, the emphasized curve. Compose has no public easing for it. */
    val emphasized: Easing =
        PathEasing(
            Path().apply {
                moveTo(0f, 0f)
                cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
                cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
            },
        )
}
