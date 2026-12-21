package moe.nikableh.censorka.ui.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.lines
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.settings.Settings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The second tap on Brush makes it the eraser, which takes strokes off the current layer. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorEraserTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1080, 1440)
    private val first = listOf(Point(20f, 400f), Point(300f, 410f))
    private val second = listOf(Point(20f, 500f), Point(300f, 510f))
    private val third = listOf(Point(20f, 600f), Point(300f, 610f))

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Editor(
        val viewModel: EditorViewModel,
        val drafts: FakeDraftRepository,
    ) {
        fun ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)

        fun paths(index: Int): List<List<Point>> = (ready().document.layers[index].shape as LayerShape.Stroke).lines

        fun current(): Layer? =
            ready()
                .layersPanel.rows
                .firstOrNull { it.current }
                ?.layer

        fun pending(): PendingRow? = ready().layersPanel.pending

        fun layer(index: Int): Layer = ready().document.layers[index]
    }

    private suspend fun TestScope.editor(history: History = History.start(Document(size))): Editor {
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val viewModel = EditorViewModel(drafts, Autosaver(drafts, backgroundScope), FakeSettingsRepository(Settings()), FakeExportCache())
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, drafts)
    }

    private fun TestScope.draw(
        editor: Editor,
        vararg paths: List<Point>,
    ) {
        for (path in paths) {
            editor.viewModel.onStrokeDrawn(path, viewScale = 1f)
            advanceUntilIdle()
        }
    }

    private val across = listOf(Point(150f, 380f), Point(150f, 430f))

    private fun TestScope.tap(
        editor: Editor,
        tool: EditorTool = EditorTool.Brush,
    ) {
        editor.viewModel.onToolSelected(tool)
        advanceUntilIdle()
    }

    @Test
    fun tapsOnBrushSwitchTheEraserOnAndOff() =
        runTest(dispatcher) {
            val editor = editor()
            assertEquals(false, editor.ready().erasing)
            tap(editor)
            assertEquals(true, editor.ready().erasing)
            assertEquals(EditorTool.Brush, editor.ready().tool)
            tap(editor)
            assertEquals(false, editor.ready().erasing)

            tap(editor)
            tap(editor, EditorTool.Hand)
            assertEquals(false, editor.ready().erasing)
            tap(editor)
            assertEquals(EditorTool.Brush, editor.ready().tool)
            assertEquals(false, editor.ready().erasing)
        }

    @Test
    fun anEraseIsOneStepThatUndoes() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first, second)
            val before = editor.layer(0)
            tap(editor)
            draw(editor, across)
            val shape = editor.layer(0).shape as LayerShape.Stroke
            assertEquals(listOf(first, second, across), shape.lines)
            assertEquals(listOf(false, false, true), shape.paths.map { it.erases })
            assertEquals(shape.paths.first().width, shape.paths.last().width)
            assertEquals(3, editor.ready().history.current)
            assertEquals(
                HistoryLabel.Erase(before.ref),
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(before, editor.layer(0))
            assertEquals(true, editor.ready().erasing)
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(shape, editor.layer(0).shape)

            tap(editor)
            draw(editor, across)
            assertEquals(false, (editor.layer(0).shape as LayerShape.Stroke).paths.last().erases)
        }

    @Test
    fun anEraseOfNothingAddsNoStep() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            tap(editor)
            draw(editor, third)
            assertEquals(1, editor.ready().history.current)
            assertEquals(listOf(first), editor.paths(0))
        }

    @Test
    fun aNewEmptyLayerHasNothingToEraseAndNoneIsMade() =
        runTest(dispatcher) {
            val editor = editor()
            tap(editor)
            assertEquals(Availability.Unavailable(UnavailableReason.NothingToErase), editor.ready().draw)
            draw(editor, first)
            assertEquals(0, editor.ready().layerCount)
            assertEquals(0, editor.ready().history.current)
        }

    @Test
    fun aLayerErasedWholeStaysCurrentAndTakesStrokes() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            tap(editor)
            repeat(5) { editor.viewModel.onBrushStepped(larger = true) }
            draw(editor, first)
            assertEquals(1, editor.ready().layerCount)
            assertEquals(editor.layer(0), editor.current())
            assertEquals(Availability.Unavailable(UnavailableReason.NothingToErase), editor.ready().draw)
            tap(editor)
            assertEquals(Availability.Available, editor.ready().draw)
            draw(editor, first)
            assertEquals(1, editor.ready().layerCount)
        }

    @Test
    fun aRefusedLayerKeepsItsReasonWithTheRulerOn() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onRulerToggled()
            advanceUntilIdle()
            tap(editor)
            assertEquals(Availability.Available, editor.ready().draw)
            draw(editor, across)
            assertEquals(1, editor.ready().layerCount)
            assertEquals(2, editor.ready().history.current)

            tap(editor)
            draw(editor, third)
            val bar = editor.current()!!
            assertEquals(true, (bar.shape as LayerShape.Stroke).ruler)
            tap(editor)
            assertEquals(Availability.Unavailable(UnavailableReason.OnlyStrokesErase), editor.ready().draw)
            draw(editor, third)
            assertEquals(bar, editor.current())
        }
}
