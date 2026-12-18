package moe.nikableh.censorka.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/**
 * How the splash leaves once the icon animation has played. The numbers are the system's own splash exit
 * (`starting_window_app_reveal_icon_fade_out_duration` and `starting_window_app_reveal_anim_duration` in WM Shell),
 * except that the reveal waits for the icon to be gone, so the icon and the start screen's art never show together.
 */
object SplashMotion {
    const val ICON_FADE_MILLIS = 133
    const val REVEAL_MILLIS = 266
    const val TOTAL_MILLIS = ICON_FADE_MILLIS + REVEAL_MILLIS

    /** WM Shell's `ICON_INTERPOLATOR`. */
    val iconFade: Easing = CubicBezierEasing(0.15f, 0f, 1f, 1f)

    /** WM Shell's `Interpolators.ALPHA_OUT`. */
    val reveal: Easing = CubicBezierEasing(0f, 0f, 0.8f, 1f)

    fun iconAlpha(elapsedMillis: Long): Float = 1f - iconFade.transform(fraction(elapsedMillis, ICON_FADE_MILLIS))

    fun splashAlpha(elapsedMillis: Long): Float = 1f - reveal.transform(fraction(elapsedMillis - ICON_FADE_MILLIS, REVEAL_MILLIS))

    private fun fraction(
        elapsedMillis: Long,
        millis: Int,
    ) = (elapsedMillis.toFloat() / millis).coerceIn(0f, 1f)
}
