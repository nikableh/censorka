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
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StyleKind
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Brush strokes collect in the open stroke layer until New layer, a style change or opening another row. */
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

        fun openLayer(): Layer? =
            ready()
                .layersPanel.rows
                .firstOrNull { it.painting }
                ?.layer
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
    fun theOpenRowIsMarkedAndNewLayerIsAvailable() =
        runTest(dispatcher) {
            val editor = editor()
            assertNull(editor.openLayer())
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), editor.ready().newLayer)

            draw(editor, first, second)

            assertEquals(1, editor.openLayer()?.number)
            assertEquals(Availability.Available, editor.ready().newLayer)
        }

    @Test
    fun newLayerMakesTheNextStrokeStartOne() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first, second)
            editor.viewModel.onNewLayerClicked()
            advanceUntilIdle()

            val waiting = editor.ready()
            assertNull(editor.openLayer())
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), waiting.newLayer)
            // New layer changes no history
            assertEquals(2, waiting.history.current)

            draw(editor, third)
            assertEquals(2, editor.ready().layerCount)
            assertEquals(listOf(third), editor.paths(1))
            assertEquals(2, editor.openLayer()?.number)
        }

    @Test
    fun undoTakesOffOneStrokeAndTheLayerStaysOpen() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first, second)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertEquals(listOf(first), editor.paths(0))
            draw(editor, third)
            assertEquals(listOf(first, third), editor.paths(0))
        }

    @Test
    fun aBrushChangeKeepsAddingWithTheNewWidthAndCaps() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onStyleClicked()
            editor.viewModel.onBrushSizeChanged(8f)
            editor.viewModel.onBrushCapsSelected(EndCaps.Flat)
            advanceUntilIdle()
            draw(editor, second)

            val paths =
                (
                    editor
                        .ready()
                        .document.layers
                        .single()
                        .shape as LayerShape.Stroke
                ).paths
            assertEquals(listOf(first, second), paths.map { it.points })
            assertNotEquals(paths[0].width, paths[1].width)
            assertEquals(listOf(EndCaps.Round, EndCaps.Flat), paths.map { it.caps })
        }

    @Test
    fun aStyleChangeStartsANewLayerAndChangingBackContinues() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            val solid = editor.ready().newLayerStyle
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            advanceUntilIdle()
            assertNull(editor.openLayer())

            editor.viewModel.onStyleKindSelected(solid.kind)
            advanceUntilIdle()
            draw(editor, second)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun aBarIsItsOwnLayerAndTheOpenOneWaits() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onRulerToggled()
            advanceUntilIdle()
            assertNull(editor.openLayer())

            draw(editor, second, third)
            assertEquals(3, editor.ready().layerCount)
            editor.viewModel.onRulerToggled()
            draw(editor, first)
            assertEquals(3, editor.ready().layerCount)
            assertEquals(listOf(first, first), editor.paths(0))
        }

    @Test
    fun aRegionAboveTheOpenLayerLeavesItOpen() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onRegionDrawn(RegionPrimitive.Rectangle(Point(400f, 400f), 100f, 50f))
            advanceUntilIdle()

            assertEquals(1, editor.openLayer()?.number)
            draw(editor, second)
            assertEquals(2, editor.ready().layerCount)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun aRowTapOpensALowerStrokeLayerAndPicksTheBrush() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            val lower = editor.ready().document.layers[0]

            editor.viewModel.onLayerRowClicked(lower.id)
            advanceUntilIdle()

            assertEquals(EditorTool.Brush, editor.ready().tool)
            assertEquals(lower.id, editor.openLayer()?.id)
            draw(editor, third)
            assertEquals(listOf(first, third), editor.paths(0))
            assertEquals(listOf(second), editor.paths(1))
        }

    @Test
    fun openingARowTakesItsStyleSoTheNextStrokeJoins() =
        runTest(dispatcher) {
            val stroke = LayerShape.Stroke.single(first, 24f, EndCaps.Round)
            val (document, layer) = Document(size).addLayer(stroke, RedactionStyle.Blur(0.3f))
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddStroke(layer.ref), document))

            editor.viewModel.onLayerRowClicked(layer.id)
            advanceUntilIdle()

            assertEquals(RedactionStyle.Blur(0.3f), editor.ready().newLayerStyle)
            draw(editor, second)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun aHiddenOrLockedStrokeRowSaysWhyAndStaysClosed() =
        runTest(dispatcher) {
            val stroke = LayerShape.Stroke.single(first, 24f, EndCaps.Round)
            val (one, hidden) = Document(size).addLayer(stroke, RedactionStyle.Solid())
            val (two, locked) = one.addLayer(stroke, RedactionStyle.Solid())
            val document = two.updateLayer(hidden.id) { it.copy(hidden = true) }.updateLayer(locked.id) { it.copy(locked = true) }
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddStroke(locked.ref), document))

            val rows = editor.ready().layersPanel.rows
            assertEquals(Availability.Unavailable(UnavailableReason.LayerHidden), rows.single { it.layer.id == hidden.id }.open)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerLocked), rows.single { it.layer.id == locked.id }.open)
            editor.viewModel.onLayerRowClicked(hidden.id)
            editor.viewModel.onLayerRowClicked(locked.id)
            advanceUntilIdle()
            assertNull(editor.openLayer())
        }

    @Test
    fun openingARowTurnsTheRulerOffSoTheNextStrokeJoins() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onRulerToggled()
            advanceUntilIdle()
            val layer = editor.ready().document.layers[0]

            editor.viewModel.onLayerRowClicked(layer.id)
            advanceUntilIdle()

            assertEquals(layer.id, editor.openLayer()?.id)
            draw(editor, second)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun hidingLockingOrDeletingTheOpenLayerClosesIt() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            val id =
                editor
                    .ready()
                    .document.layers[0]
                    .id
            for (close in listOf<(LayerId) -> Unit>(editor.viewModel::onLayerHiddenToggled, editor.viewModel::onLayerLockedToggled)) {
                close(id)
                advanceUntilIdle()
                close(id)
                advanceUntilIdle()
                assertNull(editor.openLayer())
                editor.viewModel.onLayerRowClicked(id)
                advanceUntilIdle()
                assertEquals(id, editor.openLayer()?.id)
            }
            editor.viewModel.onLayerDeleteClicked(id)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNull(editor.openLayer())
        }

    @Test
    fun aRegionRowTapSelectsItForThePointer() =
        runTest(dispatcher) {
            val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(50f, 50f), 10f, 10f))))
            val (document, layer) = Document(size).addLayer(region, RedactionStyle.Solid())
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddRegion(layer.ref, region.firstShape), document))

            editor.viewModel.onLayerRowClicked(layer.id)
            advanceUntilIdle()

            assertEquals(EditorTool.Pointer, editor.ready().tool)
            assertEquals(
                layer.id,
                editor
                    .ready()
                    .selection.layer
                    ?.id,
            )
            assertNull(editor.openLayer())
        }

    @Test
    fun aRestoredDraftStartsWithNothingOpen() =
        runTest(dispatcher) {
            val stroke = LayerShape.Stroke.single(first, 64.8f, EndCaps.Round)
            val (document, layer) = Document(size).addLayer(stroke, RedactionStyle.Solid())
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddStroke(layer.ref), document))
            assertNull(editor.openLayer())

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
