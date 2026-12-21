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
import moe.nikableh.censorka.domain.document.Brush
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
        val settings: FakeSettingsRepository,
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

    private suspend fun TestScope.editor(
        history: History = History.start(Document(size)),
        settings: FakeSettingsRepository = FakeSettingsRepository(Settings()),
    ): Editor {
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val viewModel = EditorViewModel(drafts, Autosaver(drafts, backgroundScope), settings, FakeExportCache())
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, drafts, settings)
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

    @Test
    fun theEraserKeepsItsOwnSizeAndSharesTheCaps() =
        runTest(dispatcher) {
            val editor = editor(settings = FakeSettingsRepository(Settings(defaultBrush = Brush(10f), eraserSize = 20f)))
            draw(editor, first)
            tap(editor)
            assertEquals(Brush(20f), editor.ready().brush)

            editor.viewModel.onBrushSizeChanged(25f)
            editor.viewModel.onBrushCapsSelected(EndCaps.Flat)
            editor.viewModel.onBrushStepped(larger = true)
            advanceUntilIdle()
            assertEquals(Brush(28f, EndCaps.Flat), editor.ready().brush)
            draw(editor, across)
            val erase = (editor.layer(0).shape as LayerShape.Stroke).paths.last()
            assertEquals(1080 * 0.28f, erase.width, 0.01f)

            tap(editor)
            assertEquals(Brush(10f, EndCaps.Flat), editor.ready().brush)
            val kept = editor.settings.state.value
            assertEquals(Brush(10f, EndCaps.Flat), kept.defaultBrush)
            assertEquals(28f, kept.eraserSize)

            // After a restart
            val next = editor(settings = editor.settings)
            tap(next)
            assertEquals(Brush(28f, EndCaps.Flat), next.ready().brush)
        }

    @Test
    fun aSliderKeepsItsSizeOnceWhenItIsReleased() =
        runTest(dispatcher) {
            val editor = editor()
            listOf(6f, 7f, 8f).forEach(editor.viewModel::onBrushSizeChanged)
            advanceUntilIdle()
            assertEquals(Brush(8f), editor.ready().brush)
            assertEquals(Brush(), editor.settings.state.value.defaultBrush)
            editor.viewModel.onBrushSizeReleased()
            advanceUntilIdle()
            assertEquals(Brush(8f), editor.settings.state.value.defaultBrush)
        }

    @Test
    fun aTypedSizeIsCheckedAndSetsWhicheverIsOn() =
        runTest(dispatcher) {
            val editor = editor()
            tap(editor)
            editor.viewModel.onBrushSizeClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.BrushSize(erasing = true, widths = 11..540, text = "54"), editor.ready().dialog)
            listOf("", "10", "541", "abc", "60.5").forEach { text ->
                editor.viewModel.onDialogTextChanged(text)
                editor.viewModel.onDialogConfirmed()
                advanceUntilIdle()
                val dialog = assertIs<EditorDialog.BrushSize>(editor.ready().dialog, text)
                assertEquals(Availability.Unavailable(UnavailableReason.BrushSizeInvalid), dialog.confirm, text)
            }
            editor.viewModel.onDialogTextChanged("61")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
            assertEquals(61f, editor.ready().brush.imageWidth(size), 0.01f)
            assertEquals(61 / 10.8f, editor.settings.state.value.eraserSize, 0.01f)
            assertEquals(Brush(), editor.settings.state.value.defaultBrush)
        }
}
