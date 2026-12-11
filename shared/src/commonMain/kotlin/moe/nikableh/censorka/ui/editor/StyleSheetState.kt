package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.RedactionStyle

/** What the open style sheet changes. */
sealed interface StyleTarget {
    /** Frames 3 and 32, the style new strokes and regions get. Changes are not history steps. */
    data object NewLayers : StyleTarget

    /** Frame 35, Change style on one layer. The sheet records as one undo step. */
    data class Layer(
        val id: LayerId,
        val layer: LayerRef,
    ) : StyleTarget
}

/**
 * The style sheet of frames 3, 32 and 35 while it is open, also while the custom colour dialog or the eyedropper sits
 * over it. [style] shows every change at once.
 */
data class StyleSheetState(
    val target: StyleTarget,
    val style: RedactionStyle,
    /** Frame 35's width row in image pixels. Null for regions and for the new layer style, which have no width row. */
    val strokeWidth: Float? = null,
    /** Every control in the sheet. Unavailable with the reason while the layer is locked. */
    val edit: Availability = Availability.Available,
)
