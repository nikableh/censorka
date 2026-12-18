package moe.nikableh.censorka.ui.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.data.template.FakeTemplateRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.id.CountingIds
import moe.nikableh.censorka.domain.settings.Settings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The editor's side of Export: opening it, sharing the draft with it and the requests it sends back. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorExportTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1080, 1440)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun stroke(y: Float) = LayerShape.Stroke(listOf(Point(10f, y), Point(200f, y)), 24f, EndCaps.Round)

    /** Three strokes. The first is hidden, the second and third came from a template and wait for review. */
    private fun history(): History {
        var history = History.start(Document(size))
        repeat(3) { i ->
            val (document, layer) = history.document.addLayer(stroke(10f + i * 40f), RedactionStyle.Solid())
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        val ids = history.document.layers.map { it.id }
        var document = history.document.updateLayer(ids[0]) { it.copy(hidden = true) }
        document = document.updateLayer(ids[1]) { it.copy(inReview = true) }
        document = document.updateLayer(ids[2]) { it.copy(inReview = true) }
        return history.record(HistoryLabel.Crop, document)
    }

    private class Editor(
        val viewModel: EditorViewModel,
        val autosaver: Autosaver,
        val drafts: FakeDraftRepository,
        val cache: FakeExportCache,
    )

    private suspend fun TestScope.editor(): Editor {
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history(), hasUnexportedChanges = true))
        drafts.saved.clear()
        val autosaver = Autosaver(drafts, backgroundScope)
        val cache = FakeExportCache()
        val viewModel =
            EditorViewModel(
                drafts,
                autosaver,
                FakeTemplateRepository(emptyList()),
                FakeSettingsRepository(Settings()),
                CountingIds(),
                cache,
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, autosaver, drafts, cache)
    }

    private fun Editor.ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)

    @Test
    fun exportOpensOnceAndRecordsAnOpenStyleSheetFirst() =
        runTest(dispatcher) {
            val editor = editor()
            val layer = editor.ready().document.layers[1]
            editor.viewModel.onLayerStyleClicked(layer.id)
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            val steps =
                editor
                    .ready()
                    .history.rows.size

            editor.viewModel.onExportClicked()
            advanceUntilIdle()

            assertTrue(editor.ready().openExport)
            assertNull(editor.ready().sheet)
            assertEquals(
                steps + 1,
                editor
                    .ready()
                    .history.rows.size,
                "The style sheet's step is recorded before Export reads",
            )
            assertIs<RedactionStyle.Blur>(
                editor.autosaver.draft.value!!
                    .history.document.layers[1]
                    .style,
            )

            editor.viewModel.onExportOpened()
            advanceUntilIdle()
            assertFalse(editor.ready().openExport)
        }

    @Test
    fun exportChoicesMadeOnExportSurviveTheNextEdit() =
        runTest(dispatcher) {
            val editor = editor()
            val choices = ExportChoices(ExportFormat.Webp, 70)
            editor.autosaver.update { it.copy(export = choices) }

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertEquals(
                choices,
                editor.drafts.saved
                    .last()
                    .export,
            )
            assertTrue(
                editor.drafts.saved
                    .last()
                    .hasUnexportedChanges,
            )
        }

    @Test
    fun backAfterAnExportDeletesTheDraft() =
        runTest(dispatcher) {
            val editor = editor()
            editor.autosaver.update { it.copy(hasUnexportedChanges = false) }
            advanceUntilIdle()
            assertFalse(editor.ready().hasUnexportedChanges)

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()

            assertNull(editor.ready().dialog)
            assertTrue(editor.ready().closed)
            assertNull(editor.drafts.load())
            assertNull(editor.autosaver.draft.value)
            assertEquals(1, editor.cache.clears, "Closing the image deletes the files Share and Copy handed out")
        }

    @Test
    fun backAfterAnExportAndAnotherEditKeepsTheDraft() =
        runTest(dispatcher) {
            val editor = editor()
            editor.autosaver.update { it.copy(hasUnexportedChanges = false) }
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            editor.viewModel.onCloseClicked()
            advanceUntilIdle()

            assertTrue(editor.ready().closed)
            assertEquals(DraftStatus.Restorable(layerCount = 3), editor.drafts.status.first())
            assertTrue(editor.drafts.load()!!.hasUnexportedChanges)
        }

    @Test
    fun showMakesEveryHiddenLayerVisibleInOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            val steps =
                editor
                    .ready()
                    .history.rows.size

            editor.viewModel.onShowHiddenLayersRequested()
            advanceUntilIdle()

            val ready = editor.ready()
            assertTrue(ready.document.layers.none { it.hidden })
            assertEquals(steps + 1, ready.history.rows.size)
            assertEquals(
                HistoryLabel.ShowHiddenLayers(1),
                editor.drafts.saved
                    .last()
                    .history.steps
                    .last()
                    .label,
            )

            editor.viewModel.onShowHiddenLayersRequested()
            advanceUntilIdle()
            assertEquals(
                steps + 1,
                editor
                    .ready()
                    .history.rows.size,
                "Nothing hidden records nothing",
            )
        }

    @Test
    fun reviewOpensTheLayersSheetWithTheLayersUnderReviewChecked() =
        runTest(dispatcher) {
            val editor = editor()
            val inReview =
                editor
                    .ready()
                    .document.layers
                    .filter { it.inReview }
                    .map { it.id }
                    .toSet()

            editor.viewModel.onReviewTemplateLayersRequested()
            advanceUntilIdle()

            assertEquals(EditorSheet.Layers, editor.ready().sheet)
            assertEquals(inReview, editor.ready().layersPanel.checked)
        }
}
