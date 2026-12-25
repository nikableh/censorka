package moe.nikableh.censorka.theme

import androidx.compose.ui.unit.dp

/** `motion.swipeToDelete` and `components.swipeBin` from docs/theme-tokens.json. The springs are the theme's motion scheme. */
object SwipeMotion {
    /** How far the row goes before it comes loose, and how much of that it goes back to before it catches again. */
    val breakAt = 160.dp
    const val CATCH_SHARE = 0.8f

    /** The share of a held row's way that the rows beside it are dragged along, the nearest first. Android's notifications use the same. */
    val neighbourShares = listOf(0.12f, 0.04f)

    /** Past [breakAt] the row strains. It first goes this share of the finger's way, then less and less, and never [strainMost]. */
    const val STRAIN_SHARE = 0.3f
    val strainMost = 40.dp

    /** Between the red and the row. */
    val gap = 6.dp

    /** The row starts to fade at this share of its width and is gone at the full width. */
    const val FADE_FROM = 0.5f

    /** The size of the bin while the row is loose, and the speed it starts to grow at, in sizes a second. */
    const val LOOSE_BIN_SCALE = 1.25f
    const val POP_VELOCITY = 9f

    /** The least speed of a row that leaves. */
    val leaveVelocity = 500.dp
}
