package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document

data class HistoryStep(
    val label: HistoryLabel,
    val document: Document,
)

/** One undo or redo, named by the step it took back or brought back. [index] tells apart steps with the same label. */
data class HistoryMove(
    val index: Int,
    val label: HistoryLabel,
    val direction: HistoryDirection,
)

enum class HistoryDirection {
    Undo,
    Redo,
}

/**
 * Undo history as whole document values. Step 0 is the image as opened. Steps above [current] stay available to redo
 * until the next edit, which drops them.
 */
data class History(
    val steps: List<HistoryStep>,
    val current: Int,
) {
    init {
        require(steps.isNotEmpty()) { "History needs the opening step" }
        require(current in steps.indices) { "Current step $current is outside ${steps.size} steps" }
    }

    val document: Document get() = steps[current].document

    val undo: Availability
        get() = if (current > 0) Availability.Available else Availability.Unavailable(UnavailableReason.NothingToUndo)

    val redo: Availability
        get() =
            if (current < steps.lastIndex) {
                Availability.Available
            } else {
                Availability.Unavailable(UnavailableReason.NothingToRedo)
            }

    /** Records one user action. A change that leaves the document as it was records nothing. */
    fun record(
        label: HistoryLabel,
        document: Document,
    ): History {
        if (document == this.document) return this
        return History(steps.subList(0, current + 1) + HistoryStep(label, document), current + 1)
    }

    fun undo(): History = if (current > 0) copy(current = current - 1) else this

    fun redo(): History = if (current < steps.lastIndex) copy(current = current + 1) else this

    /** The step [undo] takes back, or null with nothing to undo. */
    val undoMove: HistoryMove? get() = moveAt(current, HistoryDirection.Undo).takeIf { current > 0 }

    /** The step [redo] brings back, or null with nothing to redo. */
    val redoMove: HistoryMove? get() = if (current < steps.lastIndex) moveAt(current + 1, HistoryDirection.Redo) else null

    private fun moveAt(
        index: Int,
        direction: HistoryDirection,
    ) = HistoryMove(index, steps[index].label, direction)

    /** Moves to any step. The steps above it stay available to redo. */
    fun jumpTo(index: Int): History = if (index in steps.indices) copy(current = index) else this

    companion object {
        fun start(document: Document): History = History(listOf(HistoryStep(HistoryLabel.Opened, document)), 0)
    }
}
