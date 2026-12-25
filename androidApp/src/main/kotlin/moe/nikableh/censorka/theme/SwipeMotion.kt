package moe.nikableh.censorka.theme

import androidx.compose.ui.unit.dp

/** `motion.swipeToDelete` and `components.swipeBin` from docs/theme-tokens.json. The springs are the theme's motion scheme. */
object SwipeMotion {
    /** How far the row goes before it comes loose, and how much of that it goes back to before it catches again. */
    val breakAt = 160.dp
    const val CATCH_SHARE = 0.8f

    /** The most a held row drags the rows beside it along, the nearest first, and how soon it gets there. */
    val neighbourDrags = listOf(6.dp, 2.dp)
    val dragBuildUp = 48.dp

    /** Between the red and the row, once the row is loose. */
    val gap = 6.dp

    /** The share of the room that the red fills while the row is held. It snaps up to the row as the row comes loose. */
    const val HELD_RED_SHARE = 0.75f

    /** The row starts to fade at this share of its width and is gone at the full width. */
    const val FADE_FROM = 0.5f

    /** The size of the bin while the row is loose, and the speed it starts to grow at, in sizes a second. */
    const val LOOSE_BIN_SCALE = 1.25f
    const val POP_VELOCITY = 9f

    /** The least speed of a row that leaves. */
    val leaveVelocity = 500.dp
}
