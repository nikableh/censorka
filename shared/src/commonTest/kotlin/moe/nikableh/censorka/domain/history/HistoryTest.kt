package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.style
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.withWidth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HistoryTest {
    private val stroke = LayerShape.Stroke.single(listOf(Point(0f, 0f), Point(10f, 10f)), 8f, EndCaps.Round)
    private val opened = Document(ImageSize(100, 80))

    private fun Document.add(): Document = addLayer(stroke).first

    /** Opened plus three recorded strokes, sitting on the last one. */
    private fun threeSteps(): History {
        var history = History.start(opened)
        repeat(3) {
            val (document, layer) = history.document.addLayer(stroke)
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
        val (document, layer) = opened.addLayer(stroke)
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
    fun anUndoNamesTheStepItTakesBackAndARedoTheOneItBringsBack() {
        val history = threeSteps()
        assertNull(history.redoMove)
        assertEquals(HistoryMove(3, history.steps[3].label, HistoryDirection.Undo), history.undoMove)
        assertEquals(HistoryMove(3, history.steps[3].label, HistoryDirection.Redo), history.undo().redoMove)
        assertNull(history.jumpTo(0).undoMove)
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
        val (document, layer) = jumped.document.addLayer(stroke.withStyle(RedactionStyle.Blur()))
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
}
