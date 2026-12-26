package moe.nikableh.censorka.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset

/** Material's standard curve, as the prototype turns the image. The form slide of two form chips runs on it too. */
internal val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** `motion.formSlide` from docs/theme-tokens.json. */
internal const val FORM_SLIDE_MILLIS = 200

/**
 * The icon and name move with the lit dot: down and out, the new form in from above, for the second form, and up for
 * the first. The chip's width follows over the same 200 ms. A count that goes up in a message comes in from above too.
 */
internal fun formChange(down: Boolean): ContentTransform {
    val spec = tween<IntOffset>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    val fade = tween<Float>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    val sign = if (down) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInVertically(spec) { -sign * it / 2 } + fadeIn(fade),
        initialContentExit = slideOutVertically(spec) { sign * it / 2 } + fadeOut(fade),
        sizeTransform = SizeTransform(clip = false) { _, _ -> tween(FORM_SLIDE_MILLIS, easing = StandardEasing) },
    )
}
