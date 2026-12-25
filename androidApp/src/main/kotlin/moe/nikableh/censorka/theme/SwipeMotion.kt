package moe.nikableh.censorka.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** `motion.swipeToDelete` and `components.swipeBin` from docs/theme-tokens.json. */
object SwipeMotion {
    /** How far the finger goes before the row comes loose, and how much of that it goes back before the row catches again. */
    val breakAt = 76.dp
    const val CATCH_SHARE = 0.6f

    /** The share of the finger's way a row that still holds on goes. */
    const val HELD_SHARE = 0.6f

    /** The share of a held row's way the rows beside it go, the nearest first. */
    val neighbourShares = listOf(0.22f, 0.07f)

    /** Between the red and the row. */
    val gap = 6.dp

    /** The row starts to fade at this share of its width and is gone at the full width. */
    const val FADE_FROM = 0.3f

    /** The speed the bin starts to grow at when the row comes loose, in sizes a second. */
    const val POP_VELOCITY = 9f

    /** The least speed of a row that leaves. */
    val leaveVelocity = 500.dp

    /** A row that comes loose or catches again closes up on the finger. */
    val catchUp: AnimationSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 1200f)
    val back: AnimationSpec<Float> = spring(dampingRatio = 0.55f, stiffness = 420f)
    val pop: AnimationSpec<Float> = spring(dampingRatio = 0.35f, stiffness = 700f)
    val leave: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 190f, visibilityThreshold = 8f)

    /** The rows below close the gap, or make room again after Undo. */
    val closeUp: FiniteAnimationSpec<IntOffset> =
        spring(dampingRatio = 0.6f, stiffness = 330f, visibilityThreshold = IntOffset.VisibilityThreshold)
}
