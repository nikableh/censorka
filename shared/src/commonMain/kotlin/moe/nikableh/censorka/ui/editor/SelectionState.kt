package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.SelectionShape

/**
 * The live selection of the Select tool, frames 8 and 9, and the layer selected on the image, frames 10 and 19.
 * A live selection is not a layer until Fill.
 */
data class SelectionState(
    /** The shape the next drag draws. */
    val shape: SelectionShape = SelectionShape.Rectangle,
    val combine: SelectionCombine = SelectionCombine.New,
    /** The live selection in source image pixels. Empty when none is drawn. */
    val parts: List<RegionPart> = emptyList(),
    val fill: Availability = Availability.Unavailable(UnavailableReason.NoSelection),
    val layer: LayerSelection? = null,
)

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
    /** The adjust panel of frame 19 is open above the options row. */
    val adjustOpen: Boolean = false,
) {
    companion object {
        /** Frame 19's stepper grows or shrinks by this many image pixels. */
        const val GROW_STEP: Float = 2f

        /** A nudge moves by 1 image pixel per tap and by this many on long press. */
        const val LONG_NUDGE: Float = 10f
    }
}
