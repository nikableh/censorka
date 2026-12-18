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
import moe.nikableh.censorka.data.template.FakeTemplateRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.rectangle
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorSelectionTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1000, 800)
    private val box = rectangle(100f, 100f, 300f, 200f)
    private val hole = rectangle(150f, 120f, 200f, 150f)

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

        fun selection(): SelectionState = ready().selection
    }

    private suspend fun TestScope.editor(
        settings: Settings = Settings(),
        layers: List<LayerShape> = emptyList(),
    ): Editor {
        var history = History.start(Document(size))
        for (shape in layers) {
            val (document, layer) = history.document.addLayer(shape, RedactionStyle.Solid())
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                FakeTemplateRepository(emptyList()),
                FakeSettingsRepository(settings),
                CountingIds(),
                FakeExportCache(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        viewModel.onToolSelected(EditorTool.Select)
        advanceUntilIdle()
        return Editor(viewModel, drafts)
    }

    @Test
    fun nothingSelectedRefusesFillAndSubtractWithAReason() =
        runTest(dispatcher) {
            val editor = editor()
            val selection = editor.selection()
            assertEquals(Availability.Unavailable(UnavailableReason.NoSelection), selection.fill)
            assertEquals(Availability.Unavailable(UnavailableReason.NoSelection), selection.subtract)

            editor.viewModel.onSelectionCombineSelected(SelectionCombine.Subtract)
            editor.viewModel.onSelectionFillClicked()
            advanceUntilIdle()
            assertEquals(SelectionCombine.New, editor.selection().combine)
            assertEquals(0, editor.ready().layerCount)
        }

    @Test
    fun shapesJoinTheSelectionAsTheCombineSays() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionShapeSelected(SelectionShape.Ellipse)
            editor.viewModel.onSelectionDrawn(box)
            advanceUntilIdle()
            assertEquals(SelectionShape.Ellipse, editor.selection().shape)
            assertEquals(listOf(RegionPart(CombineOp.Add, box)), editor.selection().parts)
            assertEquals(Availability.Available, editor.selection().fill)

            editor.viewModel.onSelectionCombineSelected(SelectionCombine.Subtract)
            editor.viewModel.onSelectionDrawn(hole)
            editor.viewModel.onSelectionCombineSelected(SelectionCombine.Add)
            val more = rectangle(300f, 100f, 400f, 150f)
            editor.viewModel.onSelectionDrawn(more)
            advanceUntilIdle()
            assertEquals(
                listOf(RegionPart(CombineOp.Add, box), RegionPart(CombineOp.Subtract, hole), RegionPart(CombineOp.Add, more)),
                editor.selection().parts,
            )

            editor.viewModel.onSelectionCombineSelected(SelectionCombine.New)
            editor.viewModel.onSelectionDrawn(hole)
            advanceUntilIdle()
            assertEquals(listOf(RegionPart(CombineOp.Add, hole)), editor.selection().parts)
            assertEquals(
                listOf(
                    HistoryLabel.Select(SelectionShape.Rectangle),
                    HistoryLabel.Select(SelectionShape.Rectangle, op = CombineOp.Add),
                    HistoryLabel.Select(SelectionShape.Rectangle, op = CombineOp.Subtract),
                    HistoryLabel.Select(SelectionShape.Rectangle),
                ),
                editor
                    .ready()
                    .history.rows
                    .map { it.label },
            )
            assertFalse(editor.ready().hasUnexportedChanges, "A live selection changes nothing an export would save")
        }

    @Test
    fun aShapeWithNoAreaChangesNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionDrawn(rectangle(10f, 10f, 10.5f, 80f))
            editor.viewModel.onSelectionDrawn(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(10f, 10f))))
            advanceUntilIdle()
            assertEquals(emptyList(), editor.selection().parts)
        }

    @Test
    fun anEditedSelectionReplacesThePartsWhenTheyMakeARegion() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionChanged(listOf(RegionPart(CombineOp.Add, box)))
            advanceUntilIdle()
            assertEquals(emptyList(), editor.selection().parts, "No live selection to edit")

            editor.viewModel.onSelectionDrawn(box)
            val moved = listOf(RegionPart(CombineOp.Add, rectangle(110f, 100f, 310f, 200f)))
            editor.viewModel.onSelectionChanged(moved)
            editor.viewModel.onSelectionChanged(listOf(RegionPart(CombineOp.Subtract, box)))
            advanceUntilIdle()
            assertEquals(moved, editor.selection().parts)
        }

    @Test
    fun undoAfterDraggingTheSelectionPutsItBackAndKeepsTheLayers() =
        runTest(dispatcher) {
            val stroke = LayerShape.Stroke(listOf(Point(500f, 500f), Point(600f, 500f)), 10f, EndCaps.Round)
            val editor = editor(layers = listOf(stroke))
            editor.viewModel.onSelectionDrawn(box)
            val moved = listOf(RegionPart(CombineOp.Add, rectangle(110f, 100f, 310f, 200f)))
            editor.viewModel.onSelectionChanged(moved)
            advanceUntilIdle()
            assertEquals(moved, editor.selection().parts)
            assertEquals(
                HistoryLabel.MoveSelection,
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(listOf(RegionPart(CombineOp.Add, box)), editor.selection().parts)
            assertEquals(1, editor.ready().layerCount, "Undo took the selection drag back, not the stroke below it")

            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(moved, editor.selection().parts)
        }

    @Test
    fun aHandleDragOnTheSelectionIsOneResizeStep() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionDrawn(box)
            val wider = listOf(RegionPart(CombineOp.Add, rectangle(100f, 100f, 340f, 200f)))
            editor.viewModel.onSelectionChanged(wider)
            advanceUntilIdle()
            assertEquals(
                HistoryLabel.ResizeSelection,
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )
            assertEquals(
                2,
                editor
                    .ready()
                    .history.rows.size,
            )

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(listOf(RegionPart(CombineOp.Add, box)), editor.selection().parts)
        }

    @Test
    fun fillMakesOneRegionLayerInTheNewLayerStyleAsOneStep() =
        runTest(dispatcher) {
            val style = RedactionStyle.Pixelate(0.5f)
            val editor = editor(settings = Settings(defaultStyle = style))
            editor.viewModel.onSelectionDrawn(box)
            editor.viewModel.onSelectionCombineSelected(SelectionCombine.Subtract)
            editor.viewModel.onSelectionDrawn(hole)
            editor.viewModel.onSelectionFillClicked()
            advanceUntilIdle()

            val ready = editor.ready()
            val layer = ready.document.layers.single()
            assertEquals(LayerShape.Region(listOf(RegionPart(CombineOp.Add, box), RegionPart(CombineOp.Subtract, hole))), layer.shape)
            assertEquals(style, layer.style)
            assertEquals(
                HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle),
                ready.history.rows
                    .first()
                    .label,
            )
            assertEquals(3, ready.history.rows.size, "Two parts drawn, then Fill as one step")
            assertEquals(emptyList(), ready.selection.parts)
            assertEquals(SelectionCombine.New, ready.selection.combine)
            assertNull(ready.selection.layer)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(0, editor.ready().layerCount)
            assertEquals(listOf(RegionPart(CombineOp.Add, box), RegionPart(CombineOp.Subtract, hole)), editor.selection().parts)
        }

    @Test
    fun aSecondTapSwitchesRectangleAndEllipseToSquareAndCircleEachOnItsOwn() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionShapeSelected(SelectionShape.Rectangle)
            advanceUntilIdle()
            assertEquals(SelectionShape.Rectangle, editor.selection().shape)
            assertTrue(editor.selection().drawsSquare)

            editor.viewModel.onSelectionShapeSelected(SelectionShape.Ellipse)
            advanceUntilIdle()
            assertFalse(editor.selection().drawsSquare, "Ellipse keeps its own form")
            assertEquals(setOf(SelectionShape.Rectangle), editor.selection().squareForms)

            editor.viewModel.onSelectionShapeSelected(SelectionShape.Ellipse)
            editor.viewModel.onSelectionShapeSelected(SelectionShape.Rectangle)
            advanceUntilIdle()
            assertEquals(setOf(SelectionShape.Rectangle, SelectionShape.Ellipse), editor.selection().squareForms)
            assertTrue(editor.selection().drawsSquare)

            editor.viewModel.onSelectionShapeSelected(SelectionShape.Rectangle)
            advanceUntilIdle()
            assertEquals(setOf(SelectionShape.Ellipse), editor.selection().squareForms)

            editor.viewModel.onSelectionShapeSelected(SelectionShape.Lasso)
            editor.viewModel.onSelectionShapeSelected(SelectionShape.Lasso)
            advanceUntilIdle()
            assertEquals(SelectionShape.Lasso, editor.selection().shape)
            assertEquals(setOf(SelectionShape.Ellipse), editor.selection().squareForms)
        }

    @Test
    fun aFilledSquareIsNamedSquareInHistory() =
        runTest(dispatcher) {
            val editor = editor()
            val square = RegionPrimitive.Rectangle(Point(150f, 150f), 80f, 80f, square = true)
            editor.viewModel.onSelectionDrawn(square)
            editor.viewModel.onSelectionFillClicked()
            advanceUntilIdle()
            val layer =
                editor
                    .ready()
                    .document.layers
                    .single()
            assertEquals(
                HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle, square = true),
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )
        }

    @Test
    fun clearAndTheBrushDropTheSelection() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionDrawn(box)
            editor.viewModel.onSelectionCombineSelected(SelectionCombine.Add)
            editor.viewModel.onSelectionCleared()
            advanceUntilIdle()
            assertEquals(emptyList(), editor.selection().parts)
            assertEquals(
                HistoryLabel.Deselect,
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )

            editor.viewModel.onSelectionDrawn(hole)
            editor.viewModel.onToolSelected(EditorTool.Brush)
            advanceUntilIdle()
            assertEquals(emptyList(), editor.selection().parts)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(listOf(RegionPart(CombineOp.Add, hole)), editor.selection().parts)
            assertEquals(EditorTool.Select, editor.ready().tool, "Only Select shows a live selection")
        }

    @Test
    fun undoingADeselectBringsTheSelectionBackAndDropsTheSelectedLayer() =
        runTest(dispatcher) {
            val editor = editor(layers = listOf(LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(500f, 500f, 600f, 600f))))))
            editor.viewModel.onSelectionDrawn(box)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            editor.viewModel.onImageTapped(Point(550f, 550f), viewScale = 1f)
            advanceUntilIdle()
            assertNotNull(editor.selection().layer)
            assertEquals(
                HistoryLabel.Deselect,
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
                "Picking Pointer dropped the selection",
            )

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(listOf(RegionPart(CombineOp.Add, box)), editor.selection().parts)
            assertNull(editor.selection().layer)
            assertEquals(EditorTool.Select, editor.ready().tool)

            editor.viewModel.onCropClicked()
            editor.viewModel.onCropCancelled()
            advanceUntilIdle()
            assertEquals(emptyList(), editor.selection().parts)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(listOf(RegionPart(CombineOp.Add, box)), editor.selection().parts)
        }

    @Test
    fun aDraftRestoredOnAStepWithASelectionOpensWithSelect() =
        runTest(dispatcher) {
            val opened = Document(size)
            val history =
                History.start(opened).record(HistoryLabel.Select(SelectionShape.Rectangle), opened, listOf(RegionPart(CombineOp.Add, box)))
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
            val viewModel =
                EditorViewModel(
                    drafts,
                    Autosaver(drafts, backgroundScope),
                    FakeTemplateRepository(emptyList()),
                    FakeSettingsRepository(Settings()),
                    CountingIds(),
                    FakeExportCache(),
                )
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            val ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)
            assertEquals(EditorTool.Select, ready.tool)
            assertEquals(listOf(RegionPart(CombineOp.Add, box)), ready.selection.parts)
        }

    @Test
    fun aSecondTapPutsTheToolDownAndDropsTheSelection() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionDrawn(box)
            editor.viewModel.onToolSelected(EditorTool.Select)
            advanceUntilIdle()
            assertEquals(EditorTool.None, editor.ready().tool)
            assertEquals(emptyList(), editor.selection().parts)

            editor.viewModel.onToolSelected(EditorTool.Select)
            advanceUntilIdle()
            assertEquals(EditorTool.Select, editor.ready().tool)
        }

    @Test
    fun pickingSelectDropsTheSelectedLayerAndSelectingALayerDropsTheSelection() =
        runTest(dispatcher) {
            val editor = editor(layers = listOf(LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(500f, 500f, 600f, 600f))))))
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            editor.viewModel.onImageTapped(Point(550f, 550f), viewScale = 1f)
            advanceUntilIdle()
            val layer = assertNotNull(editor.selection().layer).id

            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onSelectionDrawn(box)
            advanceUntilIdle()
            assertNull(editor.selection().layer)
            assertEquals(1, editor.selection().parts.size)

            editor.viewModel.onLayerSelected(layer)
            advanceUntilIdle()
            assertEquals(layer, editor.selection().layer?.id)
            assertEquals(EditorTool.Pointer, editor.ready().tool)
            assertEquals(emptyList(), editor.selection().parts)
        }

    @Test
    fun aTapWithSelectDropsTheSelectionAndSelectsNoLayer() =
        runTest(dispatcher) {
            val editor = editor(layers = listOf(LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(500f, 500f, 600f, 600f))))))
            editor.viewModel.onSelectionDrawn(box)
            editor.viewModel.onImageTapped(Point(550f, 550f), viewScale = 1f)
            advanceUntilIdle()
            assertNull(editor.selection().layer)
            assertEquals(emptyList(), editor.selection().parts)
            assertEquals(EditorTool.Select, editor.ready().tool)
        }
}
