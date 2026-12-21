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

/** Brush strokes go into the current layer, and new shapes go above it and become current. */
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
    fun aStrokeOffTheShownImageAddsNoLayerNoPathAndNoStep() =
        runTest(dispatcher) {
            val cropped = ImageTransform(crop = Rect(0f, 0f, 1080f, 450f))
            val editor = editor(History.start(Document(size, cropped)))
            draw(editor, third)
            assertEquals(0, editor.ready().layerCount)

            draw(editor, first, third)
            assertEquals(listOf(first), editor.paths(0))
            assertEquals(1, editor.ready().history.current)
            assertEquals(1, editor.drafts.saved.size)
        }

    @Test
    fun aStrokeAcrossTheEdgeKeepsItsWholePath() =
        runTest(dispatcher) {
            val cropped = ImageTransform(crop = Rect(0f, 0f, 1080f, 450f))
            val editor = editor(History.start(Document(size, cropped)))
            val across = listOf(Point(300f, 400f), Point(300f, 900f), Point(-400f, 1200f))
            draw(editor, across)
            assertEquals(listOf(across), editor.paths(0))
        }

    @Test
    fun undoTakesOffOneStrokeAndTheLayerStaysCurrent() =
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
    fun aFreshImageStartsWithAnEmptyLayerOnTop() =
        runTest(dispatcher) {
            val editor = editor()
            assertEquals(PendingRow(LayerRef(LayerKind.Stroke, 1, null), 0), editor.pending())
            assertEquals(LayerRef(LayerKind.Stroke, 1, null), editor.ready().currentLayer)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), editor.ready().newLayer)
            assertEquals(Availability.Available, editor.ready().draw)

            draw(editor, first, second)

            assertNull(editor.pending())
            assertEquals(1, editor.current()?.number)
            assertEquals(Availability.Available, editor.ready().newLayer)
        }

    @Test
    fun newLayerAddsAnEmptyLayerAboveTheCurrentOne() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onLayerSelected(editor.layer(0).id)
            editor.viewModel.onNewLayerClicked()
            advanceUntilIdle()

            val waiting = editor.ready()
            assertEquals(PendingRow(LayerRef(LayerKind.Stroke, 3, null), 1), editor.pending())
            assertNull(editor.current())
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), waiting.newLayer)
            // New layer changes no history
            assertEquals(2, waiting.history.current)

            draw(editor, third)
            assertEquals(
                listOf(1, 3, 2),
                editor
                    .ready()
                    .document.layers
                    .map { it.number },
            )
            assertEquals(listOf(third), editor.paths(1))
            assertEquals(3, editor.current()?.number)
        }

    @Test
    fun makingAnotherLayerCurrentDropsTheEmptyOne() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            editor.viewModel.onLayerSelected(editor.layer(0).id)
            advanceUntilIdle()

            assertNull(editor.pending())
            assertEquals(1, editor.current()?.number)
            draw(editor, second)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun undoingTheFirstStrokeBringsTheEmptyLayerBack() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertEquals(0, editor.ready().layerCount)
            assertEquals(PendingRow(LayerRef(LayerKind.Stroke, 1, null), 0), editor.pending())
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), editor.ready().newLayer)
            draw(editor, second)
            assertEquals(listOf(second), editor.paths(0))
        }

    @Test
    fun aRedoBringsTheCurrentLayerBack() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onUndoClicked()
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            draw(editor, second)

            assertEquals(1, editor.ready().layerCount)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun strokesInAnotherStyleJoinTheSameLayerAndKeepTheirStyle() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            draw(editor, second)

            val stroke = editor.layer(0).shape as LayerShape.Stroke
            assertEquals(1, editor.ready().layerCount)
            assertEquals(listOf(StyleKind.Solid, StyleKind.Blur), stroke.paths.map { it.style.kind })
            assertEquals(
                1,
                editor
                    .ready()
                    .history.rows
                    .count { it.label is HistoryLabel.AddToStroke },
            )
        }

    @Test
    fun aBarGoesAboveTheCurrentLayerAndTheBrushThenSaysWhy() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onLayerSelected(editor.layer(0).id)
            editor.viewModel.onRulerToggled()
            draw(editor, third)

            assertEquals(
                listOf(false, true, false),
                editor
                    .ready()
                    .document.layers
                    .map { (it.shape as LayerShape.Stroke).ruler },
            )
            assertEquals(editor.layer(1).id, editor.current()?.id)

            editor.viewModel.onRulerToggled()
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerIsNotAStroke), editor.ready().draw)
            draw(editor, first)
            assertEquals(3, editor.ready().layerCount)
        }

    @Test
    fun aRegionGoesAboveTheCurrentLayerAndBecomesCurrent() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onLayerSelected(editor.layer(0).id)
            editor.viewModel.onRegionDrawn(RegionPrimitive.Rectangle(Point(400f, 400f), 100f, 50f))
            advanceUntilIdle()

            assertIs<LayerShape.Region>(editor.layer(1).shape)
            assertEquals(editor.layer(1).id, editor.current()?.id)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerIsNotAStroke), editor.ready().draw)
        }

    @Test
    fun aRegionTakesThePlaceOfTheEmptyLayer() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onLayerSelected(editor.layer(0).id)
            editor.viewModel.onNewLayerClicked()
            editor.viewModel.onRegionDrawn(RegionPrimitive.Rectangle(Point(400f, 400f), 100f, 50f))
            advanceUntilIdle()

            assertIs<LayerShape.Region>(editor.layer(1).shape)
            assertNull(editor.pending())
        }

    @Test
    fun aRowTapMakesALayerCurrentAndKeepsTheTool() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            val lower = editor.layer(0)

            editor.viewModel.onLayerSelected(lower.id)
            advanceUntilIdle()

            assertEquals(EditorTool.Pointer, editor.ready().tool)
            assertEquals(lower.id, editor.current()?.id)
            assertEquals(
                lower.id,
                editor
                    .ready()
                    .selection.layer
                    ?.id,
            )
            editor.viewModel.onToolSelected(EditorTool.Brush)
            advanceUntilIdle()
            assertNull(editor.ready().selection.layer)
            draw(editor, third)
            assertEquals(listOf(first, third), editor.paths(0))
            assertEquals(listOf(second), editor.paths(1))
        }

    @Test
    fun aPointerTapOnNothingKeepsTheCurrentLayer() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            editor.viewModel.onImageTapped(Point(900f, 1300f), viewScale = 1f)
            advanceUntilIdle()

            assertEquals(1, editor.current()?.number)
            assertEquals(
                editor.layer(0).id,
                editor
                    .ready()
                    .selection.layer
                    ?.id,
            )
        }

    @Test
    fun aHiddenOrLockedCurrentLayerRefusesStrokesWithTheReason() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            val id = editor.layer(0).id
            for ((toggle, reason) in listOf(
                editor.viewModel::onLayerHiddenToggled to UnavailableReason.LayerHidden,
                editor.viewModel::onLayerLockedToggled to UnavailableReason.LayerLocked,
            )) {
                toggle(id)
                advanceUntilIdle()
                assertEquals(Availability.Unavailable(reason), editor.ready().draw)
                draw(editor, second)
                assertEquals(listOf(first), editor.paths(0))
                toggle(id)
                advanceUntilIdle()
                assertEquals(id, editor.current()?.id)
            }
            draw(editor, second)
            assertEquals(listOf(first, second), editor.paths(0))
        }

    @Test
    fun deletingTheCurrentLayerLeavesAnEmptyLayerOnTop() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onNewLayerClicked()
            draw(editor, second)
            editor.viewModel.onLayerSelected(editor.layer(0).id)
            editor.viewModel.onLayerDeleteClicked(editor.layer(0).id)
            advanceUntilIdle()

            assertEquals(PendingRow(LayerRef(LayerKind.Stroke, 3, null), 0), editor.pending())
        }

    @Test
    fun aDuplicateIsCurrent() =
        runTest(dispatcher) {
            val editor = editor()
            draw(editor, first)
            editor.viewModel.onLayerDuplicateClicked(editor.layer(0).id)
            advanceUntilIdle()

            assertEquals(editor.layer(1).id, editor.current()?.id)
        }

    @Test
    fun aRegionRowTapMakesItCurrentAndTheBrushSaysWhy() =
        runTest(dispatcher) {
            val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(50f, 50f), 10f, 10f))))
            val (document, layer) = Document(size).addLayer(region)
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddRegion(layer.ref, region.firstShape), document))

            editor.viewModel.onLayerSelected(layer.id)
            advanceUntilIdle()

            assertEquals(EditorTool.Brush, editor.ready().tool)
            assertEquals(layer.id, editor.current()?.id)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerIsNotAStroke), editor.ready().draw)
            draw(editor, first)
            assertEquals(1, editor.ready().layerCount)
        }

    @Test
    fun aRestoredDraftStartsWithAnEmptyLayerOnTop() =
        runTest(dispatcher) {
            val stroke = LayerShape.Stroke.single(first, 64.8f, EndCaps.Round)
            val (document, layer) = Document(size).addLayer(stroke)
            val editor = editor(History.start(Document(size)).record(HistoryLabel.AddStroke(layer.ref), document))
            assertEquals(PendingRow(LayerRef(LayerKind.Stroke, 2, null), 0), editor.pending())

            draw(editor, second)
            assertEquals(2, editor.ready().layerCount)
            assertEquals(listOf(second), editor.paths(1))
        }
}
