package moe.nikableh.censorka.start

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.SwipeMotion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** How a row takes part in a swipe. Only a finger lifted while it is [Loose] deletes. */
internal enum class SwipeStage { Rest, Held, Loose, Leaving }

/**
 * Where one row is while a finger swipes it. It is heavy until the finger has gone [breakAt], then comes loose and slides
 * with it. It goes on from where it is and does not catch up with the finger, since the red would jump in size with it.
 * Once loose, the rows beside it stay behind until it is home again, even if it goes back to being only [SwipeStage.Held].
 * Everything that moves is read while drawing, so a swipe composes a row only when its [stage] changes.
 */
@Stable
internal class RowSwipe(
    private val scope: CoroutineScope,
    private val breakAt: Float,
    private val motion: MotionScheme,
) {
    var stage by mutableStateOf(SwipeStage.Rest)
        private set

    private var finger = 0f
    private var target by mutableFloatStateOf(0f)

    // How far the row is from its target. It runs out to 0, so the row never jumps when the target does
    private var lag by mutableFloatStateOf(0f)
    private var lagAtLeaving = 0f
    private var lagJob: Job? = null
    private var onLeft: (() -> Unit)? = null

    var binScale by mutableFloatStateOf(1f)
        private set

    // How much the rows beside this one still stick to it
    private var grip by mutableFloatStateOf(1f)
    private var gripJob: Job? = null
    private var binJob: Job? = null

    /** It came loose and has not been home since. */
    private var torn by mutableStateOf(false)

    val offset: Float get() = target + lag

    /** The finger's way as the rows beside this one feel it, before their share. */
    val pull: Float get() = offset / SwipeMotion.HELD_SHARE * grip

    /** The least its corners are rounded, and those of the rows beside it that face it. */
    val corner: Dp
        get() =
            when {
                stage == SwipeStage.Rest -> Radii.extraSmall
                stage == SwipeStage.Held && !torn -> Radii.medium
                else -> Radii.largeIncreased
            }

    /** 0 until the row leaves, then up to 1. */
    val left: Float get() = if (stage == SwipeStage.Leaving) 1f - (lag / lagAtLeaving).coerceIn(0f, 1f) else 0f

    fun start() {
        if (stage != SwipeStage.Rest) return
        stage = SwipeStage.Held
        finger = 0f
    }

    /** Moves the finger. [onTurn] is called as the row comes loose, with true, and as it goes back to held. */
    fun drag(
        by: Float,
        onTurn: (loose: Boolean) -> Unit,
    ) {
        if (stage != SwipeStage.Held && stage != SwipeStage.Loose) return
        val from = offset
        finger += by
        target = wayOf(finger)
        if (torn && from * offset <= 0f) settle()
        val limit = if (stage == SwipeStage.Loose) breakAt * SwipeMotion.KEEP_SHARE else breakAt
        val loose = abs(finger) >= limit
        if (loose == (stage == SwipeStage.Loose)) return
        stage = if (loose) SwipeStage.Loose else SwipeStage.Held
        turn(loose)
        onTurn(loose)
    }

    private fun wayOf(finger: Float): Float {
        val held = finger.coerceIn(-breakAt, breakAt)
        return held * SwipeMotion.HELD_SHARE + (finger - held)
    }

    fun back(velocity: Float = 0f) {
        if (stage == SwipeStage.Rest) return
        val from = offset
        onLeft = null
        if (stage != SwipeStage.Held) turn(false)
        stage = SwipeStage.Rest
        target = 0f
        closeUp(from, motion.fastSpatialSpec(), velocity)
    }

    /** The bin grows and the rows beside this one let go. Back to held only the bin goes back, since what is torn stays torn. */
    private fun turn(loose: Boolean) {
        if (loose) {
            torn = true
            gripJob?.cancel()
            gripJob =
                scope.launch {
                    animate(grip, 0f, animationSpec = motion.fastSpatialSpec()) { value, _ -> grip = value }
                }
        }
        binJob?.cancel()
        binJob =
            scope.launch {
                val size = if (loose) SwipeMotion.LOOSE_BIN_SCALE else 1f
                val speed = if (loose) SwipeMotion.POP_VELOCITY else 0f
                animate(binScale, size, speed, motion.fastSpatialSpec()) { value, _ -> binScale = value }
            }
    }

    /** The row is home, so the rows beside it stick to it again. */
    private fun settle() {
        gripJob?.cancel()
        grip = 1f
        torn = false
    }

    /** Moves on by [distance] the way it was swiped, at [velocity] or [leastVelocity], then calls [onLeft]. */
    fun leave(
        distance: Float,
        velocity: Float,
        leastVelocity: Float,
        onLeft: () -> Unit,
    ) {
        val from = offset
        val side = sign(finger)
        target = side * max(distance, abs(from) + 1f)
        lagAtLeaving = from - target
        stage = SwipeStage.Leaving
        this.onLeft = onLeft
        closeUp(from, motion.defaultSpatialSpec(), side * max(velocity * side, leastVelocity)) {
            // Gone already, and the spring would only swing about out there
            if (lag * side >= 0f) finishLeaving()
        }
    }

    /** Ends the way out now. The finger has already decided, and no frame runs once the screen has stopped. */
    fun finishLeaving() {
        val left = onLeft ?: return
        onLeft = null
        lagJob?.cancel()
        lag = 0f
        left()
    }

    private fun closeUp(
        from: Float,
        spec: AnimationSpec<Float>,
        velocity: Float = 0f,
        onStep: () -> Unit = {},
    ) {
        lagJob?.cancel()
        lag = from - target
        lagJob =
            scope.launch {
                animate(lag, 0f, velocity, spec) { value, _ ->
                    lag = value
                    onStep()
                }
                if (stage == SwipeStage.Rest) settle()
            }
    }
}

/** The swipes of the listed rows. A row looks at its neighbours' for its corners and for how far they drag it along. */
@Stable
internal class RowSwipes(
    private val scope: CoroutineScope,
    private val breakAt: Float,
    private val motion: MotionScheme,
) {
    private val byId = mutableMapOf<DraftId, RowSwipe>()

    fun of(id: DraftId): RowSwipe = byId.getOrPut(id) { RowSwipe(scope, breakAt, motion) }

    fun finishLeaving() = byId.values.toList().forEach(RowSwipe::finishLeaving)

    /** A row that comes back after Undo starts at rest. */
    fun keepOnly(ids: Set<DraftId>) {
        byId.keys.retainAll(ids)
    }
}

@Composable
internal fun rememberRowSwipes(ids: List<DraftId>): RowSwipes {
    val scope = rememberCoroutineScope()
    val breakAt = with(LocalDensity.current) { SwipeMotion.breakAt.toPx() }
    val motion = MaterialTheme.motionScheme
    val swipes = remember(scope, breakAt, motion) { RowSwipes(scope, breakAt, motion) }
    SideEffect { swipes.keepOnly(ids.toSet()) }
    LifecycleStartEffect(swipes) { onStopOrDispose { swipes.finishLeaving() } }
    return swipes
}

/**
 * The row at [index] of [ids], which a swipe to either side deletes. A pale red with the bin shows from the start. Once
 * the row comes loose the red darkens and the bin fills, and a finger lifted then deletes. Lifted before that, or taken
 * over by another gesture, the row springs back. [row] gets the modifier that moves it and its corners.
 */
@Composable
internal fun SwipeToDelete(
    swipes: RowSwipes,
    ids: List<DraftId>,
    index: Int,
    enabled: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    row: @Composable (Modifier, Shape) -> Unit,
) {
    val swipe = swipes.of(ids[index])
    val haptics = LocalHapticFeedback.current
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnDelete by rememberUpdatedState(onDelete)
    LaunchedEffect(enabled) { if (!enabled) swipe.back() }
    val beside =
        SwipeMotion.neighbourShares.flatMapIndexed { step, share ->
            listOf(index - step - 1, index + step + 1).filter { it in ids.indices }.map { swipes.of(ids[it]) to share }
        }
    Box(
        modifier =
            modifier
                .pointerInput(swipe) {
                    val velocity = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocity.resetTracking()
                            if (currentEnabled) swipe.start()
                        },
                        onDragEnd = {
                            val speed = velocity.calculateVelocity().x
                            if (swipe.stage == SwipeStage.Loose) {
                                swipe.leave(size.width.toFloat(), speed, SwipeMotion.leaveVelocity.toPx()) { currentOnDelete() }
                            } else if (swipe.stage == SwipeStage.Held) {
                                swipe.back(speed * SwipeMotion.HELD_SHARE)
                            }
                        },
                        onDragCancel = { if (swipe.stage != SwipeStage.Leaving) swipe.back() },
                    ) { change, amount ->
                        velocity.addPointerInputChange(change)
                        swipe.drag(amount) { loose ->
                            // Android plays GestureThresholdActivate as a light tick, and a long press as its heaviest click
                            haptics.performHapticFeedback(
                                if (loose) HapticFeedbackType.LongPress else HapticFeedbackType.SegmentFrequentTick,
                            )
                        }
                    }
                }.swipeBin(swipe),
    ) {
        row(
            Modifier.graphicsLayer {
                translationX = swipe.offset + beside.fold(0f) { sum, (other, share) -> sum + other.pull * share }
                alpha = 1f - ((abs(swipe.offset) / size.width - SwipeMotion.FADE_FROM) / (1f - SwipeMotion.FADE_FROM)).coerceIn(0f, 1f)
            },
            rowShape(
                above = ids.getOrNull(index - 1)?.let { swipes.of(it).corner },
                own = swipe.corner,
                below = ids.getOrNull(index + 1)?.let { swipes.of(it).corner },
            ),
        )
    }
}

/** The corners of a row in the group. They round where a row beside it, or the row itself, is being swiped. */
@Composable
private fun rowShape(
    above: Dp?,
    own: Dp,
    below: Dp?,
): Shape {
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val top by animateDpAsState(above?.let { max(own, it) } ?: Radii.largeIncreased, spring, label = "top corners")
    val bottom by animateDpAsState(below?.let { max(own, it) } ?: Radii.largeIncreased, spring, label = "bottom corners")
    // The spring swings past its end, and a corner cannot be less than square
    val topRadius = top.coerceAtLeast(0.dp)
    val bottomRadius = bottom.coerceAtLeast(0.dp)
    return RoundedCornerShape(topStart = topRadius, topEnd = topRadius, bottomStart = bottomRadius, bottomEnd = bottomRadius)
}

/** The red and its bin in the room the row leaves, pale until the row is loose. */
@Composable
private fun Modifier.swipeBin(swipe: RowSwipe): Modifier {
    val colors = MaterialTheme.colorScheme
    val loose = swipe.stage >= SwipeStage.Loose
    // The dark theme's error is a pale red, so there its container is the darker, stronger one
    val dark = CensorkaTheme.colors.isDark
    val pale = if (dark) colors.errorContainer.copy(alpha = PALE_ALPHA).compositeOver(colors.background) else colors.errorContainer
    val strong = if (dark) colors.errorContainer else colors.error
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val red = animateColorAsState(if (loose) strong else pale, fade, label = "red")
    val ink = animateColorAsState(if (loose && !dark) colors.onError else colors.onErrorContainer, fade, label = "bin")
    val bin = painterResource(if (loose) R.drawable.ic_delete_filled else R.drawable.ic_delete)
    return drawBehind {
        val offset = swipe.offset
        val width = abs(offset) - SwipeMotion.gap.toPx()
        if (width <= 0f) return@drawBehind
        val start = if (offset > 0) 0f else size.width - width
        val alpha = 1f - swipe.left
        drawRoundRect(
            color = red.value,
            topLeft = Offset(start, 0f),
            size = Size(width, size.height),
            cornerRadius = CornerRadius(min(Radii.largeIncreased.toPx(), width / 2)),
            alpha = alpha,
        )
        val icon = IconSizes.large.toPx()
        // It grows with the room there is, up to its own size
        val scale = min(1f, width / (icon + 2 * SwipeMotion.gap.toPx())) * swipe.binScale
        translate(start + (width - icon) / 2, (size.height - icon) / 2) {
            scale(scale, pivot = Offset(icon / 2, icon / 2)) {
                with(bin) { draw(Size(icon, icon), alpha = alpha, colorFilter = ColorFilter.tint(ink.value)) }
            }
        }
    }
}

private const val PALE_ALPHA = 0.4f
