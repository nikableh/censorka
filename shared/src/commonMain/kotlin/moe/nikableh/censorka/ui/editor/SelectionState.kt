package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.Rect

/**
 * What the Select tool draws next, frame 8, and what Pointer edits: the current layer, frames 10 and 19, or a group.
 * Select draws areas that become region layers on lift.
 */
data class SelectionState(
    /** The shape the next drag draws. */
    val shape: SelectionShape = SelectionShape.Rectangle,
    /** The shapes switched to their second form, Square for Rectangle and Circle for Ellipse. Each keeps its own. */
    val squareForms: Set<SelectionShape> = emptySet(),
    /**
     * The current layer while Pointer is picked and crop is closed, or null after a tap on nothing deselected it and
     * while there is a [group].
     */
    val layer: LayerSelection? = null,
    /**
     * The checked rows of [LayersPanelState.checked] that are not locked, bottom first, while Pointer is picked and at
     * least two are. They move, hide, show and go together, which nothing refuses.
     */
    val group: List<LayerId> = emptyList(),
    /** Every layer of the [group] is hidden, so its eye is closed and shows them. */
    val groupHidden: Boolean = false,
) {
    /** The next drag draws a square or a circle. */
    val drawsSquare: Boolean get() = shape in squareForms
}

/** The current layer as Pointer edits it. */
data class LayerSelection(
    val id: LayerId,
    /** Move, resize, turn and nudge. */
    val edit: Availability,
    val delete: Availability,
    val grow: Availability,
    val shrink: Availability,
    /** Image pixels [grow] and [shrink] move each side by. Typed in the grow step dialog for the open image only. */
    val growStep: Int = DEFAULT_GROW_STEP,
    /** The adjust panel of frame 19 is open above the options row. */
    val adjustOpen: Boolean = false,
    /**
     * A second tap switched an unlocked polygon to its corners, which move, add and remove one by one in place of the
     * box handles. Another tap switches back.
     */
    val corners: Boolean = false,
    /** The corner a tap or a drag marked last, which Remove corner takes. Only while [corners] is on. */
    val markedCorner: Int? = null,
    /** Remove corner, which shows only while [corners] is on. */
    val removeCorner: Availability = Availability.Unavailable(UnavailableReason.NoCornerMarked),
    /** Change style, which only a shape has. Null for a stroke layer, whose strokes keep the style they were drawn in. */
    val restyle: Availability? = null,
    /** The layer as it is now, for the name, style and preview opacity frames 10 and 19 draw. */
    val layer: Layer? = null,
    /**
     * Frame 19's X, Y, W and H: the layer's box in the image as shown, after flips, turns, straighten and crop, in
     * pixels from the crop's top left. Null for a shape with no extent.
     */
    val box: Rect? = null,
) {
    companion object {
        /** Frame 19's stepper grows or shrinks by this many image pixels until the grow step dialog sets another. */
        const val DEFAULT_GROW_STEP: Int = 2

        /** The steps the grow step dialog takes, in whole image pixels. */
        val GROW_STEPS: IntRange = 1..999

        /** A nudge moves by 1 image pixel per tap and by this many on long press. */
        const val LONG_NUDGE: Float = 10f
    }
}
