package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.SelectionShape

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

    /** A brush stroke added to the open stroke layer as one more path. */
    data class AddToStroke(
        val layer: LayerRef,
    ) : HistoryLabel

    /** Something erased from a stroke layer. */
    data class Erase(
        val layer: LayerRef,
    ) : HistoryLabel

    /** [square] names a rectangle Square and an ellipse Circle. */
    data class AddRegion(
        val layer: LayerRef,
        val shape: SelectionShape,
        val square: Boolean = false,
    ) : HistoryLabel

    /** Another image added as a layer. */
    data class AddImage(
        val layer: LayerRef,
    ) : HistoryLabel

    data class AddText(
        val layer: LayerRef,
    ) : HistoryLabel

    /** The words of a text changed, all of one visit to the keyboard. */
    data class EditText(
        val layer: LayerRef,
    ) : HistoryLabel

    data class DeleteLayers(
        val layers: List<LayerRef>,
    ) : HistoryLabel

    data class Duplicate(
        val source: LayerRef,
        val copy: LayerRef,
    ) : HistoryLabel

    /** [upper] merged into the layer below it, which is now the stroke layer [layer]. */
    data class MergeDown(
        val upper: LayerRef,
        val layer: LayerRef,
    ) : HistoryLabel

    data class Rename(
        val layer: LayerRef,
        val newName: String?,
    ) : HistoryLabel

    data class SetHidden(
        val layers: List<LayerRef>,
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
        val layers: List<LayerRef>,
    ) : HistoryLabel

    /** A handle drag, a width change or grow and shrink. */
    data class Resize(
        val layer: LayerRef,
    ) : HistoryLabel

    /** A turn alone, by [degrees] clockwise in source pixels. */
    data class Rotate(
        val layer: LayerRef,
        val degrees: Float,
    ) : HistoryLabel

    /** More than one of place, size and angle at once: two fingers on the layer, or Reset in the transform menu. */
    data class Transform(
        val layer: LayerRef,
        val degrees: Float,
    ) : HistoryLabel

    /** A polygon corner moved, added or removed. */
    data class Reshape(
        val layer: LayerRef,
    ) : HistoryLabel

    /** Everything one visit to a shape's Change style sheet or a text's Text sheet changed. */
    data class ChangeStyle(
        val layer: LayerRef,
    ) : HistoryLabel

    data class PreviewOpacity(
        val layer: LayerRef,
        val opacity: Float,
    ) : HistoryLabel

    /** One crop session: crop, straighten, turns and flips applied together. */
    data object Crop : HistoryLabel

    /** Show on Export's hidden layer warning, frame 13. Every hidden layer becomes visible in one step. */
    data class ShowHiddenLayers(
        val layerCount: Int,
    ) : HistoryLabel
}
