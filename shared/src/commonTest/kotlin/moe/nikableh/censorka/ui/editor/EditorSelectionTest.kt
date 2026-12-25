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
import moe.nikableh.censorka.data.font.fakeFontShelf
import moe.nikableh.censorka.data.image.fakeImageAdder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.style
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.render.FakeTextPainter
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
    private val hole = rectangle(400f, 120f, 450f, 150f)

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
            val (document, layer) = history.document.addLayer(shape)
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                FakeSettingsRepository(settings),
                FakeExportCache(),
                fakeImageAdder(drafts),
                FakeTextPainter,
                fakeFontShelf(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        viewModel.onToolSelected(EditorTool.Select)
        advanceUntilIdle()
        return Editor(viewModel, drafts)
    }

    @Test
    fun aDrawnAreaBecomesOneSelectedRegionLayerInTheNewLayerStyleAsOneStep() =
        runTest(dispatcher) {
            val style = RedactionStyle.Pixelate(0.5f)
            val editor = editor(settings = Settings(defaultStyle = style))
            editor.viewModel.onRegionDrawn(box)
            advanceUntilIdle()

            val ready = editor.ready()
            val layer = ready.document.layers.single()
            assertEquals(LayerShape.Region(listOf(RegionPart(CombineOp.Add, box)), style), layer.shape)
            assertEquals(listOf(HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle)), ready.history.rows.map { it.label })
            assertEquals(layer.id, ready.selection.layer?.id)
            assertEquals(EditorTool.Pointer, ready.tool)
            assertTrue(ready.hasUnexportedChanges)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(0, editor.ready().layerCount)

            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(
                layer,
                editor
                    .ready()
                    .document.layers
                    .single(),
            )
        }

    @Test
    fun anAreaOffTheImageAddsNoLayerAndNoStep() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onRegionDrawn(rectangle(-300f, 100f, -5f, 300f))
            advanceUntilIdle()
            assertEquals(0, editor.ready().layerCount)
            assertEquals(0, editor.ready().history.current)
            assertEquals(EditorTool.Select, editor.ready().tool)

            val across = rectangle(-300f, 100f, 5f, 300f)
            editor.viewModel.onRegionDrawn(across)
            advanceUntilIdle()
            val region =
                assertIs<LayerShape.Region>(
                    editor
                        .ready()
                        .document.layers
                        .single()
                        .shape,
                )
            assertEquals(across, region.parts.single().primitive)
            assertEquals(EditorTool.Pointer, editor.ready().tool)
        }

    @Test
    fun aShapeWithNoAreaAddsNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onRegionDrawn(rectangle(10f, 10f, 10.5f, 80f))
            editor.viewModel.onRegionDrawn(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(10f, 10f))))
            advanceUntilIdle()
            assertEquals(0, editor.ready().layerCount)
            assertTrue(
                editor
                    .ready()
                    .history.rows
                    .isEmpty(),
            )
        }

    @Test
    fun aClosedPolygonAddsAPolygonLayer() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onSelectionShapeSelected(SelectionShape.Polygon)
            val polygon = RegionPrimitive.Polygon(listOf(Point(100f, 100f), Point(300f, 120f), Point(200f, 300f)))
            editor.viewModel.onRegionDrawn(polygon)
            advanceUntilIdle()
            val layer =
                editor
                    .ready()
                    .document.layers
                    .single()
            assertEquals(LayerShape.Region(listOf(RegionPart(CombineOp.Add, polygon))), layer.shape)
            assertEquals(
                HistoryLabel.AddRegion(layer.ref, SelectionShape.Polygon),
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )
        }

    @Test
    fun eachAreaIsALayerOfItsOwn() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onRegionDrawn(box)
            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onRegionDrawn(hole)
            advanceUntilIdle()
            assertEquals(
                listOf(
                    LayerShape.Region(listOf(RegionPart(CombineOp.Add, box))),
                    LayerShape.Region(listOf(RegionPart(CombineOp.Add, hole))),
                ),
                editor
                    .ready()
                    .document.layers
                    .map { it.shape },
            )
            assertEquals(
                2,
                editor
                    .ready()
                    .history.rows.size,
            )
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
    fun aDrawnSquareIsNamedSquareInHistory() =
        runTest(dispatcher) {
            val editor = editor()
            val square = RegionPrimitive.Rectangle(Point(150f, 150f), 80f, 80f, square = true)
            editor.viewModel.onRegionDrawn(square)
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
    fun aToolStaysPickedThroughASecondTap() =
        runTest(dispatcher) {
            val editor = editor()
            for (tool in EditorTool.entries) {
                repeat(2) {
                    editor.viewModel.onToolSelected(tool)
                    advanceUntilIdle()
                    assertEquals(tool, editor.ready().tool)
                }
            }
        }

    @Test
    fun pickingSelectDropsTheSelectedLayerAndAnAreaSelectsItsOwn() =
        runTest(dispatcher) {
            val editor = editor(layers = listOf(LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(500f, 500f, 600f, 600f))))))
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            editor.viewModel.onImageTapped(Point(550f, 550f), viewScale = 1f)
            advanceUntilIdle()
            assertNotNull(editor.selection().layer)

            editor.viewModel.onToolSelected(EditorTool.Select)
            advanceUntilIdle()
            assertNull(editor.selection().layer)

            editor.viewModel.onRegionDrawn(box)
            advanceUntilIdle()
            assertEquals(2, editor.ready().layerCount)
            assertEquals(
                editor
                    .ready()
                    .document.layers
                    .last()
                    .id,
                editor.selection().layer?.id,
            )
        }

    @Test
    fun aTapWithSelectDoesNothing() =
        runTest(dispatcher) {
            val editor = editor(layers = listOf(LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(500f, 500f, 600f, 600f))))))
            val before = editor.ready().history
            editor.viewModel.onImageTapped(Point(550f, 550f), viewScale = 1f)
            advanceUntilIdle()
            assertNull(editor.selection().layer)
            assertEquals(before, editor.ready().history)
            assertEquals(EditorTool.Select, editor.ready().tool)
        }
}
