package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel

/** Undo, redo and the history list of frame 31. */
data class HistoryState(
    /** Newest first. Step 0, the image as opened, has no row. */
    val rows: List<HistoryRow>,
    val current: Int,
    val undo: Availability,
    val redo: Availability,
)

/**
 * One step of the history list. The app builds the detail line from typed data: [layer] gives "Solid, black, 24 px"
 * or "Rectangle, solid", [flattened] and [transform] give "Corners, 4:3, straightened 2°".
 */
data class HistoryRow(
    /** Pass to [EditorViewModel.onHistoryStepClicked]. */
    val index: Int,
    val label: HistoryLabel,
    val position: StepPosition,
    /** The layer the label names, as it was at this step. Null when the step removed it or names no single layer. */
    val layer: Layer?,
    val transform: ImageTransform,
    /** The image is a page flattened by its corners. */
    val flattened: Boolean,
)

enum class StepPosition {
    Done,

    /** "Now" in frame 31. */
    Current,

    /** Greyed out, still reachable by redo until the next edit. */
    Undone,
}

fun History.toHistoryState(): HistoryState =
    HistoryState(
        rows =
            (steps.lastIndex downTo 1).map { index ->
                val step = steps[index]
                HistoryRow(
                    index = index,
                    label = step.label,
                    position =
                        when {
                            index < current -> StepPosition.Done
                            index == current -> StepPosition.Current
                            else -> StepPosition.Undone
                        },
                    layer = step.label.namedLayer()?.let(step.document::layerNamed),
                    transform = step.document.transform,
                    flattened = step.document.corners != null,
                )
            },
        current = current,
        undo = undo,
        redo = redo,
    )

private fun HistoryLabel.namedLayer(): LayerRef? =
    when (this) {
        is HistoryLabel.AddStroke -> layer
        is HistoryLabel.AddToStroke -> layer
        is HistoryLabel.Erase -> layer
        is HistoryLabel.AddRegion -> layer
        is HistoryLabel.Duplicate -> copy
        is HistoryLabel.MergeDown -> layer
        is HistoryLabel.Rename -> layer
        is HistoryLabel.SetHidden -> layers.singleOrNull()
        is HistoryLabel.SetLocked -> layer
        is HistoryLabel.Reorder -> layer
        is HistoryLabel.Move -> layers.singleOrNull()
        is HistoryLabel.Resize -> layer
        is HistoryLabel.Rotate -> layer
        is HistoryLabel.Transform -> layer
        is HistoryLabel.Reshape -> layer
        is HistoryLabel.ChangeStyle -> layer
        is HistoryLabel.EditText -> layer
        is HistoryLabel.PreviewOpacity -> layer
        else -> null
    }

private fun Document.layerNamed(ref: LayerRef): Layer? = layers.firstOrNull { it.kind == ref.kind && it.number == ref.number }
