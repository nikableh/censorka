package moe.nikableh.censorka.theme

import androidx.compose.ui.unit.dp

/** `motion.swipeToDelete` and `components.swipeBin` from docs/theme-tokens.json. The springs are the theme's motion scheme. */
object SwipeMotion {
    /** How far the finger goes before the row comes loose, and how much of that it goes back to before the row catches again. */
    val breakAt = 160.dp
    const val CATCH_SHARE = 0.8f

    /** The share of the finger's way that a held row goes. Android's notifications go 0.5, which was too heavy over this distance. */
    const val HELD_SHARE = 0.75f

    /** The share of the finger's way that the rows beside a held one are dragged along, the nearest first, as Android's notifications are. */
    val neighbourShares = listOf(0.12f, 0.04f)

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
