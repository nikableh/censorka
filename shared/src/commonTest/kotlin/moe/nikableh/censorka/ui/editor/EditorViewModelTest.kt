package moe.nikableh.censorka.ui.editor

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.image.fakeImageAdder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryDirection
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryMove
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1080, 1440)
    private val stroke = LayerShape.Stroke.single(listOf(Point(10f, 10f), Point(200f, 10f)), 24f, EndCaps.Round)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun twoStrokes(): History {
        var history = History.start(Document(size))
        repeat(2) {
            val (document, layer) = history.document.addLayer(stroke)
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        return history
    }

    private class Editor(
        val viewModel: EditorViewModel,
        val drafts: FakeDraftRepository,
        val settings: FakeSettingsRepository,
    )

    private suspend fun TestScope.editor(
        draft: Draft? = Draft(SourceInfo("image/png"), twoStrokes(), hasUnexportedChanges = true),
        damaged: Boolean = false,
        settings: Settings = Settings(),
    ): Editor {
        val drafts = FakeDraftRepository()
        if (damaged) drafts.damage()
        if (draft != null) drafts.save(draft)
        drafts.saved.clear()
        val settingsRepository = FakeSettingsRepository(settings)
        val viewModel =
            EditorViewModel(
                DRAFT_ID,
                drafts,
                Autosaver(drafts, backgroundScope),
                settingsRepository,
                FakeExportCache(),
                fakeImageAdder(drafts),
            )
        backgroundScope.collect(viewModel)
        return Editor(viewModel, drafts, settingsRepository)
    }

    private fun CoroutineScope.collect(viewModel: EditorViewModel) {
        launch { viewModel.uiState.collect {} }
    }

    private fun Editor.ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)

    @Test
    fun loadsTheDraftOnFirstCollection() =
        runTest(dispatcher) {
            val editor = editor()
            assertEquals(EditorUiState.Loading, editor.viewModel.uiState.value)
            advanceUntilIdle()

            val ready = editor.ready()
            assertEquals(2, ready.layerCount)
            assertEquals(listOf(2, 1), ready.history.rows.map { it.index })
            assertEquals(Availability.Available, ready.history.undo)
            assertEquals(Availability.Unavailable(UnavailableReason.NothingToRedo), ready.history.redo)
            assertEquals(Availability.Available, ready.layersPanel.delete)
        }

    @Test
    fun missingAndDamagedDraftsFailWithTheirReason() =
        runTest(dispatcher) {
            val missing = editor(draft = null)
            val damaged = editor(draft = null, damaged = true)
            advanceUntilIdle()

            assertEquals(EditorUiState.Failed(EditorLoadFailure.DraftNotFound), missing.viewModel.uiState.value)
            assertEquals(EditorUiState.Failed(EditorLoadFailure.DraftDamaged), damaged.viewModel.uiState.value)
        }

    @Test
    fun undoRedoAndJumpMoveTheCurrentStepAndAutosave() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(1, editor.ready().history.current)
            assertEquals(
                StepPosition.Undone,
                editor
                    .ready()
                    .history.rows
                    .first()
                    .position,
            )

            editor.viewModel.onHistoryStepClicked(0)
            advanceUntilIdle()
            assertEquals(0, editor.ready().layerCount)

            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(1, editor.ready().history.current)
            assertEquals(
                1,
                editor.drafts.saved
                    .last()
                    .history.current,
            )
        }

    @Test
    fun undoAndRedoSayWhichStepTheyMovedUntilShown() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            val label =
                twoStrokes()
                    .steps
                    .last()
                    .label

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(HistoryMove(2, label, HistoryDirection.Undo), editor.ready().historyMove)
            editor.viewModel.onHistoryMoveShown()
            advanceUntilIdle()
            assertNull(editor.ready().historyMove)

            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(HistoryMove(2, label, HistoryDirection.Redo), editor.ready().historyMove)
        }

    @Test
    fun aHistoryJumpAndARefusedUndoOrRedoSayNothing() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()

            editor.viewModel.onRedoClicked()
            editor.viewModel.onHistoryStepClicked(0)
            editor.viewModel.onUndoClicked()
            editor.viewModel.onHistoryStepClicked(2)
            editor.viewModel.onCropClicked()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNull(editor.ready().historyMove)
        }

    @Test
    fun anUndoWhileAnOpacitySliderIsHeldNamesTheOpacityStep() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            val layer =
                editor
                    .ready()
                    .document.layers
                    .last()

            editor.viewModel.onLayerOpacityChanged(layer.id, 0.4f)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(HistoryLabel.PreviewOpacity(layer.ref, 0.4f), editor.ready().historyMove?.label)
        }

    @Test
    fun backWithUnexportedChangesKeepsTheDraftOnceItsLastWriteIsThrough() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            val gate = CompletableDeferred<Unit>()
            editor.drafts.gates += gate
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertNull(editor.ready().dialog, "Back never asks")
            assertFalse(editor.ready().closed, "The undo is still being written")

            gate.complete(Unit)
            runCurrent()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
            assertEquals(1, assertIs<StoredDraft.Restorable>(editor.drafts.listed.single()).document.layers.size)
            assertEquals(
                1,
                editor.drafts
                    .load()!!
                    .history.current,
            )
        }

    @Test
    fun aLeftEditorChangesNothingInTheDraftItKept() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertTrue(editor.drafts.saved.isEmpty())
            assertEquals(2, editor.ready().history.current)
        }

    @Test
    fun backWithALastWriteThatFailedStillLeaves() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            editor.drafts.results += false
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
        }

    @Test
    fun undoWhileTheCloseStepDeletesWritesNothing() =
        runTest(dispatcher) {
            val editor = editor(draft = Draft(SourceInfo("image/png"), twoStrokes(), hasUnexportedChanges = false))
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertTrue(editor.ready().closed)
            assertTrue(editor.drafts.saved.isEmpty())
            assertTrue(editor.drafts.listed.isEmpty())
        }

    @Test
    fun aFailedDiscardLetsEditingGoOn() =
        runTest(dispatcher) {
            val editor = editor(draft = Draft(SourceInfo("image/png"), twoStrokes(), hasUnexportedChanges = false))
            editor.drafts.failDeletes = true
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertEquals(1, editor.ready().history.current)
            assertEquals(1, editor.drafts.saved.size)
        }

    @Test
    fun failedDiscardStaysOpenAndSaysSo() =
        runTest(dispatcher) {
            val editor = editor(draft = Draft(SourceInfo("image/png"), twoStrokes(), hasUnexportedChanges = false))
            editor.drafts.failDeletes = true
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertEquals(false, editor.ready().closed)
            assertEquals(MessageKey.DraftNotDeleted, editor.ready().userMessage?.key)
        }

    @Test
    fun dialogTextIsCheckedAsTyped() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            editor.viewModel.onRulerAngleClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.RulerAngle("0", Availability.Available), editor.ready().dialog)

            editor.viewModel.onDialogTextChanged("360")
            advanceUntilIdle()
            assertEquals(
                Availability.Unavailable(UnavailableReason.RulerAngleInvalid),
                (editor.ready().dialog as EditorDialog.TextDialog).confirm,
            )

            // The ruler turns the full way round, so a typed angle past 180 keeps which way it lies
            editor.viewModel.onDialogTextChanged("359")
            advanceUntilIdle()
            assertEquals(EditorDialog.RulerAngle("359", Availability.Available), editor.ready().dialog)
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertEquals(359f, editor.ready().ruler.angleDegrees)
            editor.viewModel.onRulerAngleClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.RulerAngle("359", Availability.Available), editor.ready().dialog)
        }

    @Test
    fun snapToLayersStartsFromSettingsAndTogglesFromWhatIsShown() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(snapToLayers = false))
            advanceUntilIdle()
            assertEquals(false, editor.ready().snapToLayers)

            editor.viewModel.onSnapToLayersToggled()
            advanceUntilIdle()
            assertEquals(true, editor.ready().snapToLayers)
        }

    @Test
    fun theMagnifierButtonTurnsTheMagnifierAndSettingsKeepIt() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(magnifier = true))
            advanceUntilIdle()
            assertEquals(true, editor.ready().magnifier)

            editor.viewModel.onMagnifierToggled()
            advanceUntilIdle()
            assertEquals(false, editor.ready().magnifier)
            assertEquals(false, editor.settings.state.value.magnifier)

            editor.viewModel.onMagnifierToggled()
            advanceUntilIdle()
            assertEquals(true, editor.ready().magnifier)
            assertEquals(true, editor.settings.state.value.magnifier)
        }

    @Test
    fun aMagnifierThatFailsToSaveStillTurnsForTheOpenImage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.settings.failWrites = true
            advanceUntilIdle()
            editor.viewModel.onMagnifierToggled()
            advanceUntilIdle()
            assertEquals(false, editor.ready().magnifier)
            assertEquals(MessageKey.SettingsNotSaved, editor.ready().userMessage?.key)
            assertEquals(true, editor.settings.state.value.magnifier)
        }

    @Test
    fun aFreshImageClosesWithoutAskingUntilItsFirstEdit() =
        runTest(dispatcher) {
            val editor = editor(draft = Draft(SourceInfo("image/png"), twoStrokes().jumpTo(0), hasUnexportedChanges = false))
            advanceUntilIdle()
            assertEquals(false, editor.ready().hasUnexportedChanges)

            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(true, editor.ready().hasUnexportedChanges)
            assertEquals(
                true,
                editor.drafts.saved
                    .last()
                    .hasUnexportedChanges,
            )

            // Back at the opened image it still keeps the draft, since only an export clears the flag
            editor.viewModel.onUndoClicked()
            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
            assertEquals(0, assertIs<StoredDraft.Restorable>(editor.drafts.listed.single()).document.layers.size)
        }

    @Test
    fun backWhileTheDraftLoadsLeavesItLikeAnyOther() =
        runTest(dispatcher) {
            val untouched = Draft(SourceInfo("image/png"), History.start(Document(size)), hasUnexportedChanges = true)
            for ((draft, kept) in listOf(untouched to 0, untouched.copy(history = twoStrokes()) to 1)) {
                val editor = editor(draft = draft)
                assertEquals(EditorUiState.Loading, editor.viewModel.uiState.value)

                editor.viewModel.onCloseClicked()
                advanceUntilIdle()
                assertTrue(editor.ready().closed)
                assertEquals(kept, editor.drafts.listed.size)
            }
        }

    @Test
    fun backFromAnImageWithNoEditKeepsOnlyAPhotoTakenHere() =
        runTest(dispatcher) {
            for (takenHere in listOf(false, true)) {
                val source = SourceInfo("image/png", takenHere)
                val editor = editor(draft = Draft(source, History.start(Document(size)), hasUnexportedChanges = true))
                advanceUntilIdle()

                editor.viewModel.onCloseClicked()
                advanceUntilIdle()
                assertTrue(editor.ready().closed)
                assertEquals(takenHere, editor.drafts.listed.isNotEmpty())
            }
        }

    @Test
    fun backAfterAnExportWithNoChangeSinceDeletesTheDraft() =
        runTest(dispatcher) {
            val editor = editor(draft = Draft(SourceInfo("image/png"), History.start(Document(size)), hasUnexportedChanges = false))
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
            assertTrue(editor.drafts.listed.isEmpty())
        }

    @Test
    fun aFailedAutosaveIsReportedOncePerRunOfFailures() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            editor.drafts.results.addAll(listOf(false, false, true, false))

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.DraftNotSaved, kind = MessageKind.Sticky), editor.ready().userMessage)
            editor.viewModel.onUserMessageShown()
            advanceUntilIdle()
            assertNull(editor.ready().userMessage)

            // Still failing, so nothing new to say
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNull(editor.ready().userMessage)

            // A write succeeds, then the next failure is reported again
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertNull(editor.ready().userMessage)
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(MessageKey.DraftNotSaved, editor.ready().userMessage?.key)
        }

    @Test
    fun readyStateNamesTheSourceCopyAndAnUnreadableCopyFails() =
        runTest(dispatcher) {
            val editor = editor()
            advanceUntilIdle()
            assertEquals(editor.drafts.files(DRAFT_ID), editor.ready().files)

            editor.viewModel.onImageUnreadable()
            advanceUntilIdle()
            assertEquals(EditorUiState.Failed(EditorLoadFailure.ImageUnreadable), editor.viewModel.uiState.value)
        }

    @Test
    fun aPreviewThatFailsBecauseBackDeletedTheImageStillCloses() =
        runTest(dispatcher) {
            val editor = editor(draft = Draft(SourceInfo("image/png"), History.start(Document(size)), hasUnexportedChanges = true))
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            editor.viewModel.onImageUnreadable()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
        }

    @Test
    fun lockedLayersRefuseDelete() =
        runTest(dispatcher) {
            var history = twoStrokes()
            val top = history.document.layers.last()
            history = history.record(HistoryLabel.SetLocked(top.ref, true), history.document.updateLayer(top.id) { it.copy(locked = true) })
            val editor = editor(draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true))
            advanceUntilIdle()

            val row =
                editor
                    .ready()
                    .layersPanel.rows
                    .first()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerLocked), row.delete)
            assertEquals(
                Availability.Available,
                editor
                    .ready()
                    .layersPanel.rows
                    .last()
                    .delete,
            )
        }
}
