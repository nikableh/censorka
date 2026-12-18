package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.Rect

/**
 * The live selection of the Select tool, frames 8 and 9, and the layer selected on the image, frames 10 and 19.
 * A live selection is not a layer until Fill. The two never exist at once: selecting a layer drops the live selection
 * and drawing a selection drops the layer.
 */
data class SelectionState(
    /** The shape the next drag draws. */
    val shape: SelectionShape = SelectionShape.Rectangle,
    /** The shapes switched to their second form, Square for Rectangle and Circle for Ellipse. Each keeps its own. */
    val squareForms: Set<SelectionShape> = emptySet(),
    /** How the next shape joins. Always [SelectionCombine.New] while nothing is selected. */
    val combine: SelectionCombine = SelectionCombine.New,
    /** The live selection in source image pixels. Empty when none is drawn. */
    val parts: List<RegionPart> = emptyList(),
    val fill: Availability = Availability.Unavailable(UnavailableReason.NoSelection),
    /** Subtract needs something to cut from. */
    val subtract: Availability = Availability.Unavailable(UnavailableReason.NoSelection),
    val layer: LayerSelection? = null,
) {
    /** The next drag draws a square or a circle. */
    val drawsSquare: Boolean get() = shape in squareForms
}

/** How the next shape joins the live selection. New starts over. */
enum class SelectionCombine {
    New,
    Add,
    Subtract,
}

/** One layer selected by a tap with Select or a long press with any tool. */
data class LayerSelection(
    val id: LayerId,
    /** Move, resize, nudge and Change style. */
    val edit: Availability,
    val delete: Availability,
    val grow: Availability,
    val shrink: Availability,
    /** Image pixels [grow] and [shrink] move each side by. Typed in the grow step dialog for the open image only. */
    val growStep: Int = DEFAULT_GROW_STEP,
    /** The adjust panel of frame 19 is open above the options row. */
    val adjustOpen: Boolean = false,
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
