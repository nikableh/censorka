package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind

/**
 * A typed label for one history step, so the history list reads in any language. Layers are named as they were at
 * that step. Details the frames show under a label, like "Solid, black, 24 px" or "4:3, straightened 2°", come from
 * the step's document.
 */
sealed interface HistoryLabel {
    /** The image as opened. Not a row in the history list. */
    data object Opened : HistoryLabel

    data class AddStroke(
        val layer: LayerRef,
    ) : HistoryLabel

    /** [square] names a rectangle Square and an ellipse Circle. */
    data class AddRegion(
        val layer: LayerRef,
        val shape: SelectionShape,
        val square: Boolean = false,
    ) : HistoryLabel

    data class DeleteLayers(
        val layers: List<LayerRef>,
    ) : HistoryLabel

    data class Duplicate(
        val source: LayerRef,
        val copy: LayerRef,
    ) : HistoryLabel

    /** One Change style sheet, however many fields it changed. */
    data class ChangeStyle(
        val layer: LayerRef,
        val from: StyleKind,
        val to: StyleKind,
    ) : HistoryLabel

    data class Rename(
        val layer: LayerRef,
        val newName: String?,
    ) : HistoryLabel

    data class SetHidden(
        val layer: LayerRef,
        val hidden: Boolean,
    ) : HistoryLabel

    data class SetLocked(
        val layer: LayerRef,
        val locked: Boolean,
    ) : HistoryLabel

    data class Reorder(
        val layer: LayerRef,
    ) : HistoryLabel

    /** A drag or a nudge. */
    data class Move(
        val layer: LayerRef,
    ) : HistoryLabel

    /** A handle drag, a width change or grow and shrink. */
    data class Resize(
        val layer: LayerRef,
    ) : HistoryLabel

    data class PreviewOpacity(
        val layer: LayerRef,
        val opacity: Float,
    ) : HistoryLabel

    /** One crop session: crop, straighten, turns and flips applied together. */
    data object Crop : HistoryLabel

    data class ApplyTemplate(
        val templateName: String,
        val layerCount: Int,
    ) : HistoryLabel

    /** Done on the template chip. */
    data class ReviewTemplateLayers(
        val layerCount: Int,
    ) : HistoryLabel

    /** Show on Export's hidden layer warning, frame 13. Every hidden layer becomes visible in one step. */
    data class ShowHiddenLayers(
        val layerCount: Int,
    ) : HistoryLabel

    /** A part drawn on the live selection. [op] is null when the part started a new selection. */
    data class Select(
        val shape: SelectionShape,
        val square: Boolean = false,
        val op: CombineOp? = null,
    ) : HistoryLabel

    /** A drag of the live selection. */
    data object MoveSelection : HistoryLabel

    /** A handle drag on the live selection. */
    data object ResizeSelection : HistoryLabel

    /** The live selection went away without becoming a layer. */
    data object Deselect : HistoryLabel
}
