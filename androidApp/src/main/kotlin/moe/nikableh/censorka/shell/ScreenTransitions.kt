package moe.nikableh.censorka.shell

import android.view.RoundedCorner
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.ScreenMotion
import kotlin.math.roundToInt
import kotlin.math.sign

/** The new screen comes in from the end side and fades in, the old one moves the same way and stays opaque. */
internal fun AnimatedContentTransitionScope<*>.openScreen(density: Density): ContentTransform {
    val shift = with(density) { ScreenMotion.openShift.roundToPx() }
    val move = tween<IntOffset>(ScreenMotion.OPEN_MILLIS, easing = ScreenMotion.emphasized)
    val fade = tween<Float>(ScreenMotion.OPEN_FADE_MILLIS, ScreenMotion.OPEN_FADE_DELAY_MILLIS, LinearEasing)
    // The offset passed in is a full slide, signed for the layout direction
    val enter = slideIntoContainer(SlideDirection.Start, move) { it.sign * shift } + fadeIn(fade)
    val exit = slideOutOfContainer(SlideDirection.Start, move) { it.sign * shift }
    return enter togetherWith exit
}

/**
 * The leaving screen shrinks toward the side the finger moves to, [swipeEdge] being a [NavigationEvent] edge. The
 * screen under it stays still. A gesture seeks this by its progress, so it passes [LinearEasing] to keep pace with the
 * finger, and no fade, which would fade the screen while the finger still holds it. The back button [fades] it out at
 * the end. [ClosingCorners] rounds the corners on the same timing.
 */
internal fun AnimatedContentTransitionScope<*>.closeScreen(
    density: Density,
    swipeEdge: Int,
    easing: Easing,
    fades: Boolean,
): ContentTransform {
    val margin = with(density) { ScreenMotion.backMargin.roundToPx() }
    val towards =
        when (swipeEdge) {
            NavigationEvent.EDGE_LEFT -> 1
            NavigationEvent.EDGE_RIGHT -> -1
            else -> 0
        }
    val shrink = tween<Float>(ScreenMotion.BACK_SHRINK_MILLIS, easing = easing)
    val move = tween<IntOffset>(ScreenMotion.BACK_SHRINK_MILLIS, easing = easing)
    val fade = tween<Float>(ScreenMotion.BACK_FADE_MILLIS, ScreenMotion.BACK_SHRINK_MILLIS, LinearEasing)
    val exit =
        scaleOut(shrink, ScreenMotion.BACK_SCALE) +
            slideOutHorizontally(move) { width ->
                val gap = ((1 - ScreenMotion.BACK_SCALE) / 2 * width).roundToInt()
                towards * (gap - margin).coerceAtLeast(0)
            }
    return EnterTransition.None togetherWith if (fades) exit + fadeOut(fade) else exit
}

/**
 * Rounds a screen's corners to the display's own while it shrinks away. A screen leaving because a new one covers it
 * keeps square corners, so [covered] tells the two apart.
 */
@Composable
internal fun ClosingCorners(
    covered: Boolean,
    content: @Composable () -> Unit,
) {
    val transition = LocalNavAnimatedContentScope.current.transition
    val radius =
        transition.animateDp(
            transitionSpec = { tween(ScreenMotion.BACK_SHRINK_MILLIS, easing = LinearEasing) },
            label = "closing corners",
        ) { state -> if (state == EnterExitState.PostExit && !covered) displayCornerRadius() else 0.dp }
    Box(
        Modifier.graphicsLayer {
            val corner = radius.value
            clip = corner > 0.dp
            shape = RoundedCornerShape(corner)
        },
    ) { content() }
}

@Composable
private fun displayCornerRadius(): Dp {
    val corner = LocalView.current.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
    return if (corner != null && corner.radius > 0) with(LocalDensity.current) { corner.radius.toDp() } else Radii.extraLarge
}
