package moe.nikableh.censorka.shell

import android.view.RoundedCorner
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationEventState
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.ScreenMotion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** The new screen comes in from the end side and fades in, the old one moves the same way and stays opaque. */
internal fun AnimatedContentTransitionScope<*>.openScreen(density: Density): ContentTransform {
    val shift = with(density) { ScreenMotion.shift.roundToPx() }
    val move = tween<IntOffset>(ScreenMotion.MOVE_MILLIS, easing = ScreenMotion.emphasized)
    val fade = tween<Float>(ScreenMotion.OPEN_FADE_MILLIS, ScreenMotion.OPEN_FADE_DELAY_MILLIS, LinearEasing)
    // The offset passed in is a full slide, signed for the layout direction
    val enter = slideIntoContainer(SlideDirection.Start, move) { it.sign * shift } + fadeIn(fade)
    val exit = slideOutOfContainer(SlideDirection.Start, move) { it.sign * shift }
    return enter togetherWith exit
}

/** The back button: the screen under comes back from the start side, the old one moves to the end and fades out. */
internal fun AnimatedContentTransitionScope<*>.closeScreen(density: Density): ContentTransform {
    val shift = with(density) { ScreenMotion.shift.roundToPx() }
    val move = tween<IntOffset>(ScreenMotion.MOVE_MILLIS, easing = ScreenMotion.emphasized)
    val fade = tween<Float>(ScreenMotion.CLOSE_FADE_MILLIS, ScreenMotion.CLOSE_FADE_DELAY_MILLIS, LinearEasing)
    val enter = slideIntoContainer(SlideDirection.End, move) { it.sign * shift }
    val exit = slideOutOfContainer(SlideDirection.End, move) { it.sign * shift } + fadeOut(fade)
    return enter togetherWith exit
}

/**
 * The back gesture. [ScreenFrame] draws it, because the system moves both screens with the finger and then, on
 * release, along a path of its own, while Navigation 3 can only seek one transition and play out its rest.
 */
internal fun followBackGesture(): ContentTransform = EnterTransition.None togetherWith ExitTransition.None

/** A screen's place during a back gesture: scaled about its centre, then moved, in pixels. */
internal data class BackPose(
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val alpha: Float = 1f,
)

/**
 * The screen being left, shrinking to [ScreenMotion.BACK_SCALE]. A swipe from the right edge keeps it centred, any
 * other ends with its right side [margin] from the display's. [dragY] moves it up or down with the finger.
 */
internal fun leavingPose(
    progress: Float,
    edge: Int,
    dragY: Float,
    size: Size,
    margin: Float,
): BackPose {
    val scale = backScale(progress)
    val eased = ScreenMotion.backGesture.transform(progress)
    val x = if (edge == NavigationEvent.EDGE_RIGHT) 0f else eased * ((1 - ScreenMotion.BACK_SCALE) / 2 * size.width - margin)
    return BackPose(scale, x, dragShift(dragY, size.height, scale, margin))
}

/** The screen under, [shift] toward the start side, shrinking in step with the one above it. */
internal fun arrivingPose(
    progress: Float,
    dragY: Float,
    size: Size,
    shift: Float,
    margin: Float,
): BackPose {
    val scale = backScale(progress)
    return BackPose(scale, -shift, dragShift(dragY, size.height, scale, margin))
}

/** After release the leaving screen grows back to full size while it moves [shift] on and fades out. */
internal fun leavingAfterRelease(
    from: BackPose,
    release: Float,
    size: Size,
    shift: Float,
): BackPose {
    val eased = ScreenMotion.emphasized.transform(release)
    val left = from.x + size.width * (1 - from.scale) / 2
    return BackPose(
        scale = lerp(from.scale, 1f, eased),
        x = lerp(from.x, left + shift, eased),
        y = lerp(from.y, 0f, eased),
        alpha = max(0f, 1 - release / ScreenMotion.BACK_RELEASE_FADE_SHARE),
    )
}

internal fun arrivingAfterRelease(
    from: BackPose,
    release: Float,
): BackPose {
    val eased = ScreenMotion.emphasized.transform(release)
    return BackPose(lerp(from.scale, 1f, eased), lerp(from.x, 0f, eased), lerp(from.y, 0f, eased))
}

private fun backScale(progress: Float) = 1 - (1 - ScreenMotion.BACK_SCALE) * ScreenMotion.backGesture.transform(progress)

// Follows the finger's vertical travel with a decelerating curve, and never past the margin
private fun dragShift(
    dragY: Float,
    height: Float,
    scale: Float,
    margin: Float,
): Float {
    if (height <= 0f) return 0f
    val travel = min(height / 2, abs(dragY)) / (height / 2)
    val decelerated = 1 - (1 - travel) * (1 - travel)
    val direction = if (dragY < 0) -1f else 1f
    return max(0f, (height - height * scale) / 2 - margin) * decelerated * direction
}

/** The back gesture in progress, read from the activity's navigation events, with where the finger started. */
@Stable
internal class BackGesture {
    var event: NavigationEvent? by mutableStateOf(null)
        private set
    var startY by mutableFloatStateOf(0f)
        private set

    fun update(state: NavigationEventTransitionState) {
        val latest = (state as? NavigationEventTransitionState.InProgress)?.latestEvent
        if (latest != null && event == null) startY = latest.touchY
        event = latest
    }
}

@Composable
internal fun rememberBackGesture(): BackGesture {
    val gesture = remember { BackGesture() }
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    LaunchedEffect(dispatcher) { dispatcher?.transitionState?.collect(gesture::update) }
    return gesture
}

// Per screen: whether its transition follows a back gesture, and the poses it needs once the finger lets go
private class FrameMotion {
    var following by mutableStateOf(false)
    var edge = NavigationEvent.EDGE_NONE
    var dragY = 0f
    var lastPose = BackPose()
    var releasedFrom: BackPose? = null
    var lastProgress = 0f
}

/**
 * Draws a screen through the back gesture the way the system draws one activity over another. While the finger moves,
 * the screen on top shrinks and the screen under it, shifted and dimmed, shrinks with it, both with the display's
 * corners. On release they finish on the system's path, and on cancel they follow the transition back. [key]'s place
 * in [backStack] tells this screen's part, since the back stack changes the moment the gesture commits.
 */
@Composable
internal fun ScreenFrame(
    gesture: BackGesture,
    backStack: List<NavKey>,
    key: NavKey,
    content: @Composable () -> Unit,
) {
    val onTop = backStack.lastOrNull() == key
    val inBackStack = key in backStack
    val transition = LocalNavAnimatedContentScope.current.transition
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    // Taken when the transition starts, so only a gesture's transition gets the seek timeline
    val seek =
        transition.animateFloat(
            transitionSpec = {
                if (dispatcher.inBackGesture()) {
                    tween(ScreenMotion.BACK_SEEK_MILLIS, easing = LinearEasing)
                } else {
                    snap()
                }
            },
            label = "back seek",
        ) { state ->
            when (state) {
                EnterExitState.PreEnter -> 0f
                EnterExitState.Visible -> 1f
                EnterExitState.PostExit -> 2f
            }
        }
    val leaving = transition.targetState == EnterExitState.PostExit
    val running = transition.currentState != transition.targetState
    val motion = remember { FrameMotion() }
    val inGesture by remember(gesture) { derivedStateOf { gesture.event != null } }
    if (running && inGesture && leaving == onTop) motion.following = true
    val released = motion.following && if (leaving) !inBackStack else onTop
    val release = remember { Animatable(0f) }
    LaunchedEffect(released) {
        if (released) {
            release.snapTo(0f)
            release.animateTo(1f, tween(ScreenMotion.BACK_RELEASE_MILLIS, easing = LinearEasing))
            // The leaving screen can outlast its release, and has to stay faded out until it goes
            if (!leaving) {
                motion.following = false
                motion.releasedFrom = null
            }
        } else {
            motion.releasedFrom = null
        }
    }
    // A release early in the swipe leaves most of the seek timeline to run, with this screen on top of the one under it
    val fadedOut by remember { derivedStateOf { release.value >= ScreenMotion.BACK_RELEASE_FADE_SHARE } }
    LaunchedEffect(running, released) { if (!running && !released) motion.following = false }

    val density = LocalDensity.current
    val shift = with(density) { ScreenMotion.shift.toPx() }
    val margin = with(density) { ScreenMotion.backMargin.toPx() }
    val corners = RoundedCornerShape(displayCornerRadius())
    val scrim = if (CensorkaTheme.colors.isDark) ScreenMotion.BACK_SCRIM_ALPHA_DARK else ScreenMotion.BACK_SCRIM_ALPHA_LIGHT

    fun pose(size: Size): BackPose? {
        if (!motion.following) return null
        if (released) {
            val from = motion.releasedFrom ?: motion.lastPose.also { motion.releasedFrom = it }
            return if (leaving) leavingAfterRelease(from, release.value, size, shift) else arrivingAfterRelease(from, release.value)
        }
        val event = gesture.event
        if (event != null) {
            motion.edge = event.swipeEdge
            motion.dragY = event.touchY - gesture.startY
        }
        // During a cancel the transition runs back, and its fraction is the progress
        val progress = event?.progress ?: if (leaving) seek.value - 1 else seek.value
        val pose =
            if (leaving) {
                leavingPose(progress, motion.edge, motion.dragY, size, margin)
            } else {
                arrivingPose(progress, motion.dragY, size, shift, margin)
            }
        motion.lastPose = pose
        return pose
    }

    Box(
        Modifier.fillMaxSize().drawWithContent {
            drawContent()
            if (motion.following && !leaving) {
                val alpha = if (released) scrim * (1 - release.value) else scrim
                drawRect(Color.Black.copy(alpha = alpha))
            }
        },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val pose = pose(size)
                scaleX = pose?.scale ?: 1f
                scaleY = pose?.scale ?: 1f
                translationX = pose?.x ?: 0f
                translationY = pose?.y ?: 0f
                alpha = pose?.alpha ?: 1f
                clip = pose != null
                shape = corners
            },
        ) { if (!(leaving && released && fadedOut)) content() }
    }
}

// Read once, not observed: Navigation 3 starts the gesture's transition only after the dispatcher says it is in progress
private fun NavigationEventDispatcher?.inBackGesture() = this?.transitionState?.value is NavigationEventTransitionState.InProgress

@Composable
internal fun displayCornerRadius(): Dp {
    val corner = LocalView.current.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
    return if (corner != null && corner.radius > 0) with(LocalDensity.current) { corner.radius.toDp() } else Radii.extraLarge
}

/**
 * A full screen overlay through the back gesture its [state]'s handler takes, drawn like a screen being left: it
 * shrinks with the finger over a scrim on the screen under. Once [closed], it finishes on the release path from where
 * the finger left it, and on cancel it runs back with the progress. A close with no gesture leaves it as it is.
 */
@Composable
internal fun OverlayBackFrame(
    state: NavigationEventState<*>,
    closed: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val event = (state.transitionState as? NavigationEventTransitionState.InProgress)?.latestEvent
    val motion = remember { FrameMotion() }
    val startY = remember { mutableFloatStateOf(0f) }
    val cancel = remember { Animatable(0f) }
    val release = remember { Animatable(0f) }
    if (event != null && !motion.following) {
        motion.following = true
        motion.releasedFrom = null
        startY.floatValue = event.touchY
    }
    if (event != null) {
        motion.edge = event.swipeEdge
        motion.dragY = event.touchY - startY.floatValue
    }
    val following = motion.following
    val released = following && closed
    LaunchedEffect(event == null, released) {
        when {
            event != null -> {
                cancel.snapTo(0f)
            }

            released -> {
                release.snapTo(0f)
                release.animateTo(1f, tween(ScreenMotion.BACK_RELEASE_MILLIS, easing = LinearEasing))
            }

            following -> {
                // Cancelled: the progress runs back to 0 at the pace of the seek the screens use
                val from = motion.lastProgress
                cancel.snapTo(from)
                cancel.animateTo(0f, tween((ScreenMotion.BACK_SEEK_MILLIS * from).toInt(), easing = LinearEasing))
                motion.following = false
            }
        }
    }

    val margin = with(LocalDensity.current) { ScreenMotion.backMargin.toPx() }
    val shift = with(LocalDensity.current) { ScreenMotion.shift.toPx() }
    val corners = RoundedCornerShape(displayCornerRadius())
    val scrim = if (CensorkaTheme.colors.isDark) ScreenMotion.BACK_SCRIM_ALPHA_DARK else ScreenMotion.BACK_SCRIM_ALPHA_LIGHT

    fun pose(size: Size): BackPose? {
        if (!motion.following) return null
        if (released) {
            val from = motion.releasedFrom ?: motion.lastPose.also { motion.releasedFrom = it }
            return leavingAfterRelease(from, release.value, size, shift)
        }
        // Between the finger lifting and the cancel starting, it holds where the finger left it
        val progress = event?.progress ?: if (cancel.isRunning) cancel.value else motion.lastProgress
        motion.lastProgress = progress
        return leavingPose(progress, motion.edge, motion.dragY, size, margin).also { motion.lastPose = it }
    }

    Box(
        modifier.fillMaxSize().drawBehind {
            if (motion.following) drawRect(Color.Black.copy(alpha = if (released) scrim * (1 - release.value) else scrim))
        },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val pose = pose(size)
                scaleX = pose?.scale ?: 1f
                scaleY = pose?.scale ?: 1f
                translationX = pose?.x ?: 0f
                translationY = pose?.y ?: 0f
                alpha = pose?.alpha ?: 1f
                clip = pose != null
                shape = corners
            },
        ) { content() }
    }
}
