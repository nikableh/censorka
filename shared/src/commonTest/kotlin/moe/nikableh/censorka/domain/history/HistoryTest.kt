package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HistoryTest {
    private val stroke = LayerShape.Stroke(listOf(Point(0f, 0f), Point(10f, 10f)), 8f, EndCaps.Round)
    private val opened = Document(ImageSize(100, 80))

    private fun Document.add(inReview: Boolean = false): Document = addLayer(stroke, RedactionStyle.Solid(), inReview).first

    /** Opened plus three recorded strokes, sitting on the last one. */
    private fun threeSteps(): History {
        var history = History.start(opened)
        repeat(3) {
            val (document, layer) = history.document.addLayer(stroke, RedactionStyle.Solid())
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        return history
    }

    @Test
    fun startHoldsTheOpenedDocumentAsStep0() {
        val history = History.start(opened)
        assertEquals(listOf(HistoryStep(HistoryLabel.Opened, opened)), history.steps)
        assertEquals(0, history.current)
        assertEquals(opened, history.document)
    }

    @Test
    fun recordAddsAStepAndMovesToIt() {
        val (document, layer) = opened.addLayer(stroke, RedactionStyle.Solid())
        val label = HistoryLabel.AddStroke(layer.ref)
        val history = History.start(opened).record(label, document)
        assertEquals(1, history.current)
        assertEquals(HistoryStep(label, document), history.steps.last())
        assertEquals(document, history.document)
    }

    @Test
    fun recordingAnEqualDocumentRecordsNothing() {
        val history = threeSteps()
        assertSame(history, history.record(HistoryLabel.Crop, history.document.copy()))
    }

    @Test
    fun aSelectionChangeIsAStepAndOtherStepsKeepTheSelection() {
        val selection = listOf(RegionPart(CombineOp.Add, rectangle(10f, 10f, 40f, 30f)))
        val selected = History.start(opened).record(HistoryLabel.Select(SelectionShape.Rectangle), opened, selection)
        assertEquals(1, selected.current)
        assertEquals(selection, selected.selection)
        assertSame(selected, selected.record(HistoryLabel.MoveSelection, opened, selection))

        val stroked = selected.record(HistoryLabel.Crop, opened.add())
        assertEquals(selection, stroked.selection)
        assertEquals(emptyList(), stroked.undo().undo().selection)
    }

    @Test
    fun undoMovesBackOneStep() {
        val history = threeSteps()
        val undone = history.undo()
        assertEquals(2, undone.current)
        assertEquals(history.steps[2].document, undone.document)
    }

    @Test
    fun redoMovesForwardOneStep() {
        val history = threeSteps().undo().undo()
        assertEquals(2, history.redo().current)
    }

    @Test
    fun undoAtTheOpenedStepChangesNothing() {
        val history = History.start(opened)
        assertSame(history, history.undo())
    }

    @Test
    fun redoAtTheLatestStepChangesNothing() {
        val history = threeSteps()
        assertSame(history, history.redo())
    }

    @Test
    fun undoIsUnavailableAtTheOpenedStep() {
        assertEquals(Availability.Unavailable(UnavailableReason.NothingToUndo), History.start(opened).undo)
    }

    @Test
    fun redoIsUnavailableAtTheLatestStep() {
        assertEquals(Availability.Unavailable(UnavailableReason.NothingToRedo), threeSteps().redo)
    }

    @Test
    fun undoAndRedoAreAvailableInTheMiddle() {
        val history = threeSteps().undo()
        assertEquals(Availability.Available, history.undo)
        assertEquals(Availability.Available, history.redo)
    }

    @Test
    fun redoIsUnavailableAfterANewEdit() {
        val undone = threeSteps().undo()
        val history = undone.record(HistoryLabel.Crop, undone.document.copy(nextStrokeNumber = 50))
        assertEquals(Availability.Unavailable(UnavailableReason.NothingToRedo), history.redo)
    }

    @Test
    fun jumpToMovesToTheStep() {
        val history = threeSteps().jumpTo(1)
        assertEquals(1, history.current)
        assertEquals(1, history.document.layers.size)
    }

    @Test
    fun jumpingBackKeepsTheLaterStepsForRedo() {
        val history = threeSteps()
        val jumped = history.jumpTo(0)
        assertEquals(history.steps, jumped.steps)
        assertEquals(history, jumped.redo().redo().redo())
    }

    @Test
    fun jumpingForwardAfterJumpingBackRestoresTheLaterStep() {
        val history = threeSteps()
        assertEquals(history, history.jumpTo(1).jumpTo(3))
    }

    @Test
    fun aNewEditAfterJumpingBackDropsTheLaterSteps() {
        val jumped = threeSteps().jumpTo(1)
        val (document, layer) = jumped.document.addLayer(stroke, RedactionStyle.Blur())
        val history = jumped.record(HistoryLabel.AddStroke(layer.ref), document)
        assertEquals(3, history.steps.size)
        assertEquals(2, history.current)
        assertEquals(document, history.steps.last().document)
    }

    @Test
    fun jumpToOutsideTheStepsChangesNothing() {
        val history = threeSteps()
        assertSame(history, history.jumpTo(-1))
        assertSame(history, history.jumpTo(4))
    }

    @Test
    fun oneStyleSheetRecordsOneStep() {
        val start = threeSteps()
        val id =
            start.document.layers
                .last()
                .id
        val session =
            StyleSession(start.document, id)
                .edit { it.copy(style = RedactionStyle.Blur()) }
                .edit { it.copy(style = RedactionStyle.Solid(0xFF0000)) }
                .edit { it.copy(shape = stroke.copy(width = 24f)) }
                .edit { it.copy(style = RedactionStyle.Solid(0x00FF00)) }
        val history = session.commit(start)
        assertEquals(start.steps.size + 1, history.steps.size)
        assertEquals(RedactionStyle.Solid(0x00FF00), history.document.layer(id)!!.style)
        assertEquals(24f, (history.document.layer(id)!!.shape as LayerShape.Stroke).width)
    }

    @Test
    fun oneUndoRevertsTheWholeStyleSheet() {
        val start = threeSteps()
        val id =
            start.document.layers
                .last()
                .id
        val history =
            StyleSession(start.document, id)
                .edit { it.copy(style = RedactionStyle.Pixelate(0.8f)) }
                .edit { it.copy(shape = stroke.copy(width = 2f)) }
                .commit(start)
        assertEquals(start.document, history.undo().document)
    }

    @Test
    fun aStyleSheetIsLabelledWithTheKindItOpenedWithAndTheKindItClosedWith() {
        val start = threeSteps()
        val layer = start.document.layers.last()
        val history =
            StyleSession(start.document, layer.id)
                .edit { it.copy(style = RedactionStyle.Blur()) }
                .edit { it.copy(style = RedactionStyle.SmartFill) }
                .commit(start)
        assertEquals(HistoryLabel.ChangeStyle(layer.ref, StyleKind.Solid, StyleKind.SmartFill), history.steps.last().label)
    }

    @Test
    fun aStyleSheetThatEndsWhereItStartedRecordsNothing() {
        val start = threeSteps()
        val id =
            start.document.layers
                .last()
                .id
        val session =
            StyleSession(start.document, id)
                .edit { it.copy(style = RedactionStyle.Blur()) }
                .edit { it.copy(style = RedactionStyle.Solid()) }
        assertSame(start, session.commit(start))
    }

    @Test
    fun aStyleSheetOnAMissingLayerRecordsNothing() {
        val start = threeSteps()
        val missing = start.document.copy(layers = emptyList())
        val session =
            StyleSession(
                missing,
                start.document.layers
                    .last()
                    .id,
            )
        assertSame(start, session.commit(start))
    }

    @Test
    fun oneTemplateApplyRecordsOneStep() {
        val start = threeSteps()
        val applied =
            start.document
                .add(inReview = true)
                .add(inReview = true)
                .add(inReview = true)
        val history = start.record(HistoryLabel.ApplyTemplate("Receipt", 3), applied)
        assertEquals(start.steps.size + 1, history.steps.size)
        assertEquals(3, history.document.layersInReview.size)
    }

    @Test
    fun oneUndoRemovesEveryLayerOfATemplateApply() {
        val start = threeSteps()
        val applied =
            start.document
                .add(inReview = true)
                .add(inReview = true)
                .add(inReview = true)
        val undone = start.record(HistoryLabel.ApplyTemplate("Receipt", 3), applied).undo()
        assertEquals(start.document, undone.document)
        assertTrue(undone.document.layersInReview.isEmpty())
    }
}
