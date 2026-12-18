package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.RegionPart

/**
 * One step: the document, and the Select tool's live selection in source image pixels, empty when none is drawn. The
 * selection is the user's work but not part of the document, so render, export and templates never see it.
 */
data class HistoryStep(
    val label: HistoryLabel,
    val document: Document,
    val selection: List<RegionPart> = emptyList(),
)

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

    val selection: List<RegionPart> get() = steps[current].selection

    val undo: Availability
        get() = if (current > 0) Availability.Available else Availability.Unavailable(UnavailableReason.NothingToUndo)

    val redo: Availability
        get() =
            if (current < steps.lastIndex) {
                Availability.Available
            } else {
                Availability.Unavailable(UnavailableReason.NothingToRedo)
            }

    /**
     * Records one user action. The live selection stays as it is unless [selection] says otherwise. A change that leaves
     * the document and the selection as they were records nothing.
     */
    fun record(
        label: HistoryLabel,
        document: Document,
        selection: List<RegionPart> = this.selection,
    ): History {
        if (document == this.document && selection == this.selection) return this
        return History(steps.subList(0, current + 1) + HistoryStep(label, document, selection), current + 1)
    }

    fun undo(): History = if (current > 0) copy(current = current - 1) else this

    fun redo(): History = if (current < steps.lastIndex) copy(current = current + 1) else this

    /** Moves to any step. The steps above it stay available to redo. */
    fun jumpTo(index: Int): History = if (index in steps.indices) copy(current = index) else this

    companion object {
        fun start(document: Document): History = History(listOf(HistoryStep(HistoryLabel.Opened, document)), 0)
    }
}
