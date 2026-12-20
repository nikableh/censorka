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
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.lines
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.settings.Settings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Brush strokes collect in the open stroke layer until New layer, a brush change or anything drawn above it. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorPaintingTest {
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

    @Test
    fun strokesGoIntoOneLayerEachAsItsOwnStep() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first, second, third)

            val ready = editor.ready()
            assertEquals(1, ready.layerCount)
            assertEquals(listOf(first, second, third), editor.paths(0))
            assertEquals(3, ready.history.current)
            val labels = ready.history.rows.map { it.label }
            assertIs<HistoryLabel.AddStroke>(labels.last())
            assertEquals(2, labels.count { it is HistoryLabel.AddToStroke })
            assertEquals(3, editor.drafts.saved.size)
        }

    @Test
    fun theStateNamesTheOpenLayerAndItsStrokes() =
        runTest(dispatcher) {
            val editor = editor()
            assertNull(editor.ready().painting.layer)
            assertEquals(1, editor.ready().painting.nextNumber)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), editor.ready().painting.newLayer)

            draw(editor, first, second)

            val painting = editor.ready().painting
            assertEquals(1, painting.layer?.number)
            assertEquals(2, painting.strokeCount)
            assertEquals(Availability.Available, painting.newLayer)
            assertTrue(
                editor
                    .ready()
                    .layersPanel.rows
                    .single()
                    .painting,
            )
        }

    @Test
    fun newLayerMakesTheNextStrokeStartOne() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first, second)
            editor.viewModel.onNewLayerClicked()
            advanceUntilIdle()

            val waiting = editor.ready()
            assertNull(waiting.painting.layer)
            assertEquals(2, waiting.painting.nextNumber)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), waiting.painting.newLayer)
            assertTrue(waiting.layersPanel.rows.none { it.painting })
            // New layer changes no history
            assertEquals(2, waiting.history.current)

            draw(editor, third)
            assertEquals(2, editor.ready().layerCount)
            assertEquals(listOf(third), editor.paths(1))
            assertEquals(
                2,
                editor
                    .ready()
                    .painting.layer
                    ?.number,
            )
        }

    @Test
    fun undoTakesOffOneStrokeAndTheLayerStaysOpen() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first, second)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertEquals(listOf(first), editor.paths(0))
            assertEquals(1, editor.ready().painting.strokeCount)
            draw(editor, third)
            assertEquals(listOf(first, third), editor.paths(0))
        }

    @Test
    fun aBrushSizeChangeStartsANewLayer() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onBrushSizeChanged(8f)
            advanceUntilIdle()

            assertNull(editor.ready().painting.layer)
            draw(editor, second)
            assertEquals(2, editor.ready().layerCount)
        }

    @Test
    fun aBarIsItsOwnLayerAndEndsTheOpenOne() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onRulerToggled()
            advanceUntilIdle()
            assertNull(editor.ready().painting.layer)

            draw(editor, second, third)
            assertEquals(3, editor.ready().layerCount)
            editor.viewModel.onRulerToggled()
            draw(editor, first)
            assertEquals(4, editor.ready().layerCount)
        }

    @Test
    fun aRegionAboveTheOpenLayerEndsIt() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onRegionDrawn(RegionPrimitive.Rectangle(Point(400f, 400f), 100f, 50f))
            advanceUntilIdle()

            assertNull(editor.ready().painting.layer)
            draw(editor, second)
            assertEquals(3, editor.ready().layerCount)
        }

    @Test
    fun aRestoredDraftStartsWithNothingOpen() =
        runTest(dispatcher) {
            val stroke = LayerShape.Stroke.single(first, 64.8f, EndCaps.Round)
            val (document, layer) = Document(size).addLayer(stroke, RedactionStyle.Solid())
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddStroke(layer.ref), document))
            assertNull(editor.ready().painting.layer)

            draw(editor, second)
            assertEquals(2, editor.ready().layerCount)
        }

    @Test
    fun aRegionLayerIsNeverPaintedInto() =
        runTest(dispatcher) {
            val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(0f, 0f), 10f, 10f))))
            val (document, layer) = Document(size).addLayer(region, RedactionStyle.Solid())
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddRegion(layer.ref, region.firstShape), document))
            draw(editor, first, second)

            assertEquals(2, editor.ready().layerCount)
            assertEquals(listOf(first, second), editor.paths(1))
        }
}
