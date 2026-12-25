package moe.nikableh.censorka.start

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
 * Where one row is while a finger swipes it. It holds on to its place at first, then comes loose and follows the finger.
 * Everything that moves is read while drawing, so a swipe composes a row only when its [stage] changes.
 */
@Stable
internal class RowSwipe(
    private val scope: CoroutineScope,
    private val breakAt: Float,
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

    // How much of this row's pull the rows beside it feel
    private var grip by mutableFloatStateOf(1f)
    private var gripJob: Job? = null

    var binScale by mutableFloatStateOf(1f)
        private set
    private var binJob: Job? = null

    val offset: Float get() = target + lag

    /** What the rows beside this one move by, before their share. */
    val pull: Float get() = (breakAt * SwipeMotion.HELD_SHARE).let { offset.coerceIn(-it, it) } * grip

    /** 0 until the row leaves, then up to 1. */
    val left: Float get() = if (stage == SwipeStage.Leaving) 1f - (lag / lagAtLeaving).coerceIn(0f, 1f) else 0f

    fun start() {
        if (stage != SwipeStage.Rest) return
        stage = SwipeStage.Held
        finger = 0f
        gripJob?.cancel()
        grip = 1f
    }

    /** Moves the finger. [onTurn] is called as the row comes loose, with true, and as it catches again. */
    fun drag(
        by: Float,
        onTurn: (loose: Boolean) -> Unit,
    ) {
        if (stage != SwipeStage.Held && stage != SwipeStage.Loose) return
        finger += by
        val limit = if (stage == SwipeStage.Loose) breakAt * SwipeMotion.CATCH_SHARE else breakAt
        val loose = abs(finger) >= limit
        val turned = loose != (stage == SwipeStage.Loose)
        val from = offset
        target = if (loose) finger else finger * SwipeMotion.HELD_SHARE
        if (!turned) return
        stage = if (loose) SwipeStage.Loose else SwipeStage.Held
        closeUp(from, SwipeMotion.catchUp)
        gripJob?.cancel()
        gripJob = scope.launch { animate(grip, if (loose) 0f else 1f, animationSpec = SwipeMotion.back) { value, _ -> grip = value } }
        if (loose) {
            binJob?.cancel()
            binJob =
                scope.launch {
                    animate(1f, 1f, SwipeMotion.POP_VELOCITY, SwipeMotion.pop) { value, _ -> binScale = value }
                }
        }
        onTurn(loose)
    }

    fun back(velocity: Float = 0f) {
        if (stage == SwipeStage.Rest) return
        val from = offset
        onLeft = null
        stage = SwipeStage.Rest
        target = 0f
        closeUp(from, SwipeMotion.back, velocity)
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
        target = side * max(distance, abs(from) + breakAt)
        lagAtLeaving = from - target
        stage = SwipeStage.Leaving
        this.onLeft = onLeft
        closeUp(from, SwipeMotion.leave, side * max(velocity * side, leastVelocity), ::finishLeaving)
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
        onEnd: () -> Unit = {},
    ) {
        lagJob?.cancel()
        lag = from - target
        lagJob =
            scope.launch {
                animate(lag, 0f, velocity, spec) { value, _ -> lag = value }
                onEnd()
            }
    }
}

/** The swipes of the listed rows, which move the rows beside them. */
@Stable
internal class RowSwipes(
    private val scope: CoroutineScope,
    private val breakAt: Float,
) {
    private val byId = mutableMapOf<DraftId, RowSwipe>()

    fun of(id: DraftId): RowSwipe = byId.getOrPut(id) { RowSwipe(scope, breakAt) }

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
    val swipes = remember(scope, breakAt) { RowSwipes(scope, breakAt) }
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
                                swipe.back(speed)
                            }
                        },
                        onDragCancel = { if (swipe.stage != SwipeStage.Leaving) swipe.back() },
                    ) { change, amount ->
                        velocity.addPointerInputChange(change)
                        swipe.drag(amount) { loose ->
                            haptics.performHapticFeedback(
                                if (loose) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentFrequentTick,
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
                above = ids.getOrNull(index - 1)?.let { swipes.of(it).stage },
                own = swipe.stage,
                below = ids.getOrNull(index + 1)?.let { swipes.of(it).stage },
            ),
        )
    }
}

/** The corners of a row in the group. They round where a row beside it, or the row itself, is being swiped. */
@Composable
private fun rowShape(
    above: SwipeStage?,
    own: SwipeStage,
    below: SwipeStage?,
): Shape {
    val top by animateDpAsState(edgeRadius(own, above), label = "top corners")
    val bottom by animateDpAsState(edgeRadius(own, below), label = "bottom corners")
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

private fun edgeRadius(
    own: SwipeStage,
    beside: SwipeStage?,
) = when {
    beside == null -> Radii.largeIncreased
    own >= SwipeStage.Loose || beside >= SwipeStage.Loose -> Radii.largeIncreased
    own == SwipeStage.Held || beside == SwipeStage.Held -> Radii.medium
    else -> Radii.extraSmall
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
    val red = animateColorAsState(if (loose) strong else pale, label = "red")
    val ink = animateColorAsState(if (loose && !dark) colors.onError else colors.onErrorContainer, label = "bin")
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
