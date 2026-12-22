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
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.assertClose
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.geometry.withWidth
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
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
class EditorLayersTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1000, 800)

    /** Layer 1, bottom. */
    private val wide = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(100f, 100f, 500f, 400f))))

    /** Layer 2, a bar across the middle of layer 1. */
    private val bar = LayerShape.Stroke.single(listOf(Point(150f, 250f), Point(450f, 250f)), 20f, EndCaps.Round)

    /** Layer 3, the top, a small region inside layer 1 away from the bar. */
    private val small = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(200f, 120f, 260f, 160f))))

    private val one = LayerId(1)
    private val two = LayerId(2)
    private val three = LayerId(3)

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

        fun layer(id: LayerId): Layer = assertNotNull(ready().document.layer(id))

        fun selected(): LayerSelection? = ready().selection.layer

        fun lastLabel(): HistoryLabel =
            ready()
                .history.rows
                .first()
                .label
    }

    private suspend fun TestScope.editor(
        transform: ImageTransform = ImageTransform(),
        change: (Document) -> Document = { it },
    ): Editor {
        var document = Document(size, transform)
        for (shape in listOf(wide, bar, small)) document = document.addLayer(shape).first
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), History.start(change(document)), hasUnexportedChanges = false))
        drafts.saved.clear()
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                FakeSettingsRepository(Settings()),
                FakeExportCache(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        viewModel.onToolSelected(EditorTool.Pointer)
        advanceUntilIdle()
        return Editor(viewModel, drafts)
    }

    private suspend fun TestScope.select(
        editor: Editor,
        id: LayerId,
    ) {
        editor.viewModel.onLayerSelected(id)
        advanceUntilIdle()
    }

    /** A tap where no layer is. */
    private suspend fun TestScope.miss(editor: Editor) {
        editor.viewModel.onImageTapped(Point(900f, 750f), viewScale = 1f)
        advanceUntilIdle()
    }

    @Test
    fun aTapSelectsTheTopmostVisibleLayerAndAMissDeselects() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(three, editor.selected()?.id)

            // 12 dp of slop at 2 dp per pixel reaches 6 pixels past the bar's edge at y 260
            editor.viewModel.onImageTapped(Point(300f, 265f), viewScale = 2f)
            advanceUntilIdle()
            assertEquals(two, editor.selected()?.id)

            miss(editor)
            assertNull(editor.selected())
            assertEquals(EditorTool.Pointer, editor.ready().tool)
            assertEquals(CurrentLayer.Existing(two), editor.ready().current)
        }

    @Test
    fun aMissClosesTheAdjustPanel() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            editor.viewModel.onLayerAdjustClicked()
            miss(editor)
            tap(editor)
            assertFalse(editor.selected()!!.adjustOpen)
        }

    @Test
    fun nothingMovesTheLayerWhileItIsDeselected() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            miss(editor)
            val before = editor.ready()
            editor.viewModel.onLayerNudged(Point(1f, 0f))
            editor.viewModel.onLayerGrowClicked()
            editor.viewModel.onLayerAdjustClicked()
            advanceUntilIdle()
            assertEquals(before, editor.ready())
        }

    @Test
    fun aRowTapLocateOrANewLayerSelectAgain() =
        runTest(dispatcher) {
            val editor = editor()
            val again =
                listOf<(EditorViewModel) -> Unit>(
                    { it.onLayerSelected(three) },
                    { it.onLayerLocateClicked(three) },
                    { it.onLayerDuplicateClicked(three) },
                )
            for (act in again) {
                select(editor, three)
                miss(editor)
                assertNull(editor.selected())
                act(editor.viewModel)
                advanceUntilIdle()
                assertEquals((editor.ready().current as CurrentLayer.Existing).id, editor.selected()?.id)
            }
        }

    @Test
    fun aDeselectedLayerStaysSoThroughAnotherToolABrushStrokeAndADeleteElsewhere() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Brush)
            val line = listOf(Point(600f, 600f), Point(700f, 600f))
            editor.viewModel.onStrokeDrawn(line, viewScale = 1f)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            advanceUntilIdle()
            val painted = editor.selected()!!.id
            miss(editor)

            editor.viewModel.onToolSelected(EditorTool.Brush)
            editor.viewModel.onStrokeDrawn(line.map { it + Point(0f, 50f) }, viewScale = 1f)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            advanceUntilIdle()
            assertIs<HistoryLabel.AddToStroke>(editor.lastLabel())
            assertNull(editor.selected())

            editor.viewModel.onLayerDeleteClicked(two)
            advanceUntilIdle()
            assertEquals(CurrentLayer.Existing(painted), editor.ready().current)
            assertNull(editor.selected())
        }

    @Test
    fun aRedoThatBringsTheDeselectedLayerBackSelectsIt() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerDuplicateClicked(three)
            advanceUntilIdle()
            miss(editor)
            editor.viewModel.onUndoClicked()
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(LayerId(4), editor.selected()?.id)
        }

    @Test
    fun aHandleTurnIsOneRotateStepThatUndoes() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            editor.viewModel.onLayerRotated(three, 90f)
            advanceUntilIdle()
            val turned = editor.layer(three).shape as LayerShape.Region
            val rectangle = turned.parts.single().primitive as RegionPrimitive.Rectangle
            assertEquals(Point(230f, 140f), rectangle.center)
            assertEquals(90f, rectangle.rotationDegrees)
            assertEquals(HistoryLabel.Rotate(editor.layer(three).ref), editor.lastLabel())

            // A turn of nothing, or of a whole turn, records nothing
            editor.viewModel.onLayerRotated(three, 0f)
            editor.viewModel.onLayerRotated(three, 360f)
            advanceUntilIdle()
            assertEquals(
                1,
                editor
                    .ready()
                    .history.rows.size,
            )

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(small, editor.layer(three).shape)
        }

    @Test
    fun aLockedLayerRefusesATurn() =
        runTest(dispatcher) {
            val editor = editor { it.updateLayer(three) { layer -> layer.copy(locked = true) } }
            select(editor, three)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerLocked), editor.selected()!!.edit)
            editor.viewModel.onLayerRotated(three, 45f)
            advanceUntilIdle()
            assertEquals(small, editor.layer(three).shape)
            assertEquals(0, editor.drafts.saved.size)
        }

    @Test
    fun hiddenLayersAreSkippedAndLockedOnesSelectWithTheirReason() =
        runTest(dispatcher) {
            val editor =
                editor { document ->
                    document.updateLayer(three) { it.copy(hidden = true) }.updateLayer(one) { it.copy(locked = true) }
                }
            editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
            advanceUntilIdle()
            val selected = assertNotNull(editor.selected())
            assertEquals(one, selected.id)
            val locked = Availability.Unavailable(UnavailableReason.LayerLocked)
            assertEquals(locked, selected.edit)
            assertEquals(locked, selected.delete)
            assertEquals(locked, selected.grow)
            assertEquals(locked, selected.shrink)

            editor.viewModel.onLayerNudged(Point(1f, 0f))
            editor.viewModel.onLayerGrowClicked()
            editor.viewModel.onLayerDeleteClicked(one)
            editor.viewModel.onLayerChanged(one, wide.translated(Point(5f, 5f)))
            advanceUntilIdle()
            assertEquals(0, editor.drafts.saved.size)
        }

    @Test
    fun onlyThePointerSelectsLayers() =
        runTest(dispatcher) {
            val editor = editor()
            for (tool in listOf(EditorTool.Brush, EditorTool.Select, EditorTool.Hand)) {
                editor.viewModel.onToolSelected(tool)
                editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
                advanceUntilIdle()
                assertNull(editor.selected(), "$tool selected a layer")
            }
        }

    @Test
    fun leavingThePointerDropsTheSelectedLayerWithoutAStep() =
        runTest(dispatcher) {
            for (tool in listOf(EditorTool.Brush, EditorTool.Select, EditorTool.Hand)) {
                val editor = editor()
                editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
                advanceUntilIdle()
                assertEquals(three, editor.selected()?.id)
                editor.viewModel.onToolSelected(tool)
                advanceUntilIdle()
                assertNull(editor.selected(), "Picking $tool kept the layer")
                assertEquals(0, editor.drafts.saved.size)
            }
        }

    @Test
    fun aSecondTapOnThePointerClosesTheAdjustPanelAndNothingElse() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            tap(editor)
            val before = editor.ready()
            assertTrue(editor.selected()!!.corners)
            editor.viewModel.onLayerAdjustClicked()
            advanceUntilIdle()
            assertTrue(editor.selected()!!.adjustOpen)
            repeat(2) {
                editor.viewModel.onToolSelected(EditorTool.Pointer)
                advanceUntilIdle()
                assertEquals(before, editor.ready())
            }
        }

    @Test
    fun theHandClosesTheAdjustPanelAndKeepsTheCurrentLayer() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            editor.viewModel.onLayerAdjustClicked()
            editor.viewModel.onToolSelected(EditorTool.Hand)
            advanceUntilIdle()
            assertNull(editor.selected())

            editor.viewModel.onToolSelected(EditorTool.Pointer)
            advanceUntilIdle()
            assertEquals(three, editor.selected()?.id)
            assertFalse(editor.selected()!!.adjustOpen)
        }

    @Test
    fun aLayerPickedInTheSheetKeepsTheTool() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Brush)
            editor.viewModel.onLayerSelected(two)
            advanceUntilIdle()
            assertEquals(EditorTool.Brush, editor.ready().tool)
            assertNull(editor.selected())
            assertTrue(
                editor
                    .ready()
                    .layersPanel.rows
                    .single { it.layer.id == two }
                    .current,
            )
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            advanceUntilIdle()
            assertEquals(two, editor.selected()?.id)
        }

    @Test
    fun locateSelectsTheLayerClosesTheSheetAndAsksForTheView() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Brush)
            editor.viewModel.onLayersClicked()
            advanceUntilIdle()
            assertEquals(EditorSheet.Layers, editor.ready().sheet)

            editor.viewModel.onLayerLocateClicked(two)
            advanceUntilIdle()
            val ready = editor.ready()
            assertNull(ready.sheet)
            assertEquals(EditorTool.Pointer, ready.tool)
            assertEquals(two, editor.selected()?.id)
            assertEquals(two, ready.locateLayer)
            assertEquals(0, editor.drafts.saved.size)

            editor.viewModel.onLayerLocated()
            advanceUntilIdle()
            assertNull(editor.ready().locateLayer)
            assertEquals(two, editor.selected()?.id)
        }

    @Test
    fun locateIgnoresAMissingLayerAndAnOpenCrop() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerLocateClicked(LayerId(99))
            advanceUntilIdle()
            assertNull(editor.ready().locateLayer)
            assertNull(editor.selected())

            editor.viewModel.onCropClicked()
            editor.viewModel.onLayerLocateClicked(two)
            advanceUntilIdle()
            assertNull(editor.ready().locateLayer)
            assertNull(editor.selected())
        }

    @Test
    fun aLocatedLayerDeletedBeforeTheViewMovedLeavesNoRequest() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerLocateClicked(three)
            editor.viewModel.onLayerDeleteClicked(three)
            advanceUntilIdle()
            assertNull(editor.ready().locateLayer)
        }

    @Test
    fun undoKeepsTheSelectedLayerWithThePointer() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
            editor.viewModel.onLayerChanged(three, small.translated(Point(30f, 40f)))
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(three, editor.selected()?.id)
            assertEquals(EditorTool.Pointer, editor.ready().tool)
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(three, editor.selected()?.id)
        }

    @Test
    fun aChangedShapeRecordsMoveOrResize() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerChanged(three, small.translated(Point(30f, 40f)))
            advanceUntilIdle()
            assertEquals(HistoryLabel.Move(listOf(editor.layer(three).ref)), editor.lastLabel())

            val resized = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(200f, 120f, 300f, 160f))))
            editor.viewModel.onLayerChanged(three, resized)
            editor.viewModel.onLayerChanged(two, bar.withWidth(30f))
            advanceUntilIdle()
            assertEquals(resized, editor.layer(three).shape)
            assertEquals(HistoryLabel.Resize(editor.layer(two).ref), editor.lastLabel())
            assertEquals(
                3,
                editor
                    .ready()
                    .history.rows.size,
            )

            // The other kind, and a region that starts with Subtract, are not shapes this layer can take
            editor.viewModel.onLayerChanged(three, bar)
            editor.viewModel.onLayerChanged(three, LayerShape.Region(listOf(RegionPart(CombineOp.Subtract, rectangle(0f, 0f, 10f, 10f)))))
            advanceUntilIdle()
            assertEquals(
                3,
                editor
                    .ready()
                    .history.rows.size,
            )
        }

    private val corners = listOf(Point(200f, 120f), Point(260f, 120f), Point(260f, 160f), Point(200f, 160f))

    // Not the default style, so a reshape that rebuilt the region in the default style would show
    private val polygonStyle = RedactionStyle.Blur(0.4f)

    /** Layer 3 as a polygon over the same box. */
    private suspend fun TestScope.polygonEditor(locked: Boolean = false): Editor =
        editor { document -> document.updateLayer(three) { it.copy(shape = polygonRegion(corners, polygonStyle), locked = locked) } }

    private suspend fun TestScope.tap(editor: Editor) {
        editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
        advanceUntilIdle()
    }

    @Test
    fun aSecondTapOnASelectedPolygonSwitchesToItsCornersAndAThirdBack() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            assertEquals(three, editor.selected()?.id)
            assertFalse(editor.selected()!!.corners)
            tap(editor)
            assertTrue(editor.selected()!!.corners)
            tap(editor)
            assertFalse(editor.selected()!!.corners)
            assertEquals(three, editor.selected()?.id)
            assertEquals(0, editor.drafts.saved.size)
        }

    @Test
    fun onlyAnUnlockedPolygonShowsItsCorners() =
        runTest(dispatcher) {
            for (editor in listOf(editor(), polygonEditor(locked = true))) {
                tap(editor)
                tap(editor)
                assertEquals(three, editor.selected()?.id)
                assertFalse(editor.selected()!!.corners)
            }
        }

    @Test
    fun anotherLayerOrToolOrATapOnNothingLeavesTheCorners() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            tap(editor)
            select(editor, two)
            select(editor, three)
            assertFalse(editor.selected()!!.corners, "Selecting another layer kept the corners")

            tap(editor)
            assertTrue(editor.selected()!!.corners)
            miss(editor)
            tap(editor)
            assertFalse(editor.selected()!!.corners, "The tap that selects again opened the corners")

            tap(editor)
            editor.viewModel.onToolSelected(EditorTool.Brush)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            select(editor, three)
            assertFalse(editor.selected()!!.corners, "Another tool kept the corners")
        }

    @Test
    fun aPolygonThatADeleteTookAwayComesBackWithItsBox() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            tap(editor)
            editor.viewModel.onLayerDeleteClicked(three)
            advanceUntilIdle()
            editor.viewModel.onUndoClicked()
            select(editor, three)
            assertFalse(editor.selected()!!.corners, "The corners came back with the layer")
        }

    @Test
    fun aRowPickOfTheSelectedPolygonDoesNotSwitch() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            select(editor, three)
            assertFalse(editor.selected()!!.corners)
        }

    @Test
    fun newCornersRecordReshapeAndMarkTheCornerThatMoved() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            tap(editor)
            val added = corners + Point(180f, 140f)
            editor.viewModel.onLayerReshaped(three, added, corner = 4)
            advanceUntilIdle()
            assertEquals(polygonRegion(added, polygonStyle), editor.layer(three).shape)
            assertEquals(HistoryLabel.Reshape(editor.layer(three).ref), editor.lastLabel())
            assertEquals(4, editor.selected()!!.markedCorner)
            val rows =
                editor
                    .ready()
                    .history.rows.size

            // The same corners, corners with no area, and a layer that is no polygon record nothing
            editor.viewModel.onLayerReshaped(three, added, corner = 0)
            editor.viewModel.onLayerReshaped(three, listOf(Point(0f, 0f), Point(10f, 0f)), corner = 0)
            editor.viewModel.onLayerReshaped(one, corners, corner = 0)
            advanceUntilIdle()
            assertEquals(
                rows,
                editor
                    .ready()
                    .history.rows.size,
            )
            assertEquals(wide, editor.layer(one).shape)
        }

    @Test
    fun aLockedPolygonIsNotReshaped() =
        runTest(dispatcher) {
            val editor = polygonEditor(locked = true)
            editor.viewModel.onLayerReshaped(three, corners + Point(180f, 140f), corner = 4)
            advanceUntilIdle()
            assertEquals(0, editor.drafts.saved.size)
        }

    @Test
    fun removeCornerTakesTheMarkedCornerAndClearsTheMark() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            tap(editor)
            val noMark = Availability.Unavailable(UnavailableReason.NoCornerMarked)
            assertEquals(noMark, editor.selected()!!.removeCorner)
            editor.viewModel.onCornerRemoveClicked()
            advanceUntilIdle()
            assertEquals(0, editor.drafts.saved.size)

            editor.viewModel.onCornerMarked(1)
            advanceUntilIdle()
            assertEquals(1, editor.selected()!!.markedCorner)
            assertEquals(Availability.Available, editor.selected()!!.removeCorner)
            editor.viewModel.onCornerRemoveClicked()
            advanceUntilIdle()
            assertEquals(polygonRegion(corners - corners[1], polygonStyle), editor.layer(three).shape)
            assertEquals(HistoryLabel.Reshape(editor.layer(three).ref), editor.lastLabel())
            assertNull(editor.selected()!!.markedCorner)
            assertTrue(editor.selected()!!.corners)

            editor.viewModel.onCornerMarked(0)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.PolygonAtMinimumCorners), editor.selected()!!.removeCorner)
            editor.viewModel.onCornerRemoveClicked()
            advanceUntilIdle()
            assertEquals(polygonRegion(corners - corners[1], polygonStyle), editor.layer(three).shape)
        }

    @Test
    fun aMarkNeedsTheCornersAndEndsWithThem() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            editor.viewModel.onCornerMarked(1)
            advanceUntilIdle()
            assertNull(editor.selected()!!.markedCorner, "A mark without the corners showing")

            tap(editor)
            editor.viewModel.onCornerMarked(9)
            advanceUntilIdle()
            assertNull(editor.selected()!!.markedCorner, "A mark past the last corner")

            editor.viewModel.onCornerMarked(2)
            tap(editor)
            tap(editor)
            assertNull(editor.selected()!!.markedCorner, "Leaving the corners kept the mark")
        }

    @Test
    fun anUndoThatTakesTheMarkedCornerAwayDropsTheMark() =
        runTest(dispatcher) {
            val editor = polygonEditor()
            tap(editor)
            tap(editor)
            editor.viewModel.onLayerReshaped(three, corners + Point(180f, 140f), corner = 4)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNull(editor.selected()!!.markedCorner)
        }

    @Test
    fun aNudgeMovesAsShownOnATurnedImage() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(quarterTurns = 1))
            select(editor, three)
            editor.viewModel.onLayerNudged(Point(-LayerSelection.LONG_NUDGE, 0f))
            advanceUntilIdle()
            // A clockwise quarter turn shows the source's y axis growing to the left
            assertEquals(small.translated(Point(0f, 10f)), editor.layer(three).shape)
            assertEquals(HistoryLabel.Move(listOf(editor.layer(three).ref)), editor.lastLabel())
        }

    @Test
    fun theAdjustPanelShowsTheBoxAsShownAndGrowsAndShrinksInSteps() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(crop = Rect(100f, 100f, 900f, 700f)))
            select(editor, three)
            assertFalse(editor.selected()!!.adjustOpen)
            editor.viewModel.onLayerAdjustClicked()
            advanceUntilIdle()
            val selected = editor.selected()!!
            assertTrue(selected.adjustOpen)
            assertClose(Rect(100f, 20f, 160f, 60f), selected.box!!)
            assertEquals(editor.layer(three), selected.layer)

            editor.viewModel.onLayerGrowClicked()
            advanceUntilIdle()
            assertClose(Rect(98f, 18f, 162f, 62f), editor.selected()!!.box!!)
            assertEquals(HistoryLabel.Resize(editor.layer(three).ref), editor.lastLabel())

            editor.viewModel.onLayerShrinkClicked()
            advanceUntilIdle()
            assertClose(Rect(100f, 20f, 160f, 60f), editor.selected()!!.box!!)
            assertEquals(
                2,
                editor
                    .ready()
                    .history.rows.size,
            )

            // Selecting another layer closes the panel
            select(editor, two)
            assertFalse(editor.selected()!!.adjustOpen)
        }

    @Test
    fun aTypedGrowStepIsCheckedAndGrowsAndShrinksTheOpenImage() =
        runTest(dispatcher) {
            val editor = editor(transform = ImageTransform(crop = Rect(100f, 100f, 900f, 700f)))
            select(editor, three)
            editor.viewModel.onLayerAdjustClicked()
            advanceUntilIdle()
            assertEquals(LayerSelection.DEFAULT_GROW_STEP, editor.selected()!!.growStep)

            editor.viewModel.onGrowStepClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.GrowStep("2", Availability.Available), editor.ready().dialog)
            listOf("", " ", "0", "1000", "abc", "2.5").forEach { text ->
                editor.viewModel.onDialogTextChanged(text)
                editor.viewModel.onDialogConfirmed()
                advanceUntilIdle()
                val dialog = assertIs<EditorDialog.GrowStep>(editor.ready().dialog, text)
                assertEquals(Availability.Unavailable(UnavailableReason.GrowStepInvalid), dialog.confirm, text)
            }
            listOf("1", "999", " 12 ").forEach { text ->
                editor.viewModel.onDialogTextChanged(text)
                advanceUntilIdle()
                assertEquals(EditorDialog.GrowStep(text, Availability.Available), editor.ready().dialog)
            }
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
            assertEquals(12, editor.selected()!!.growStep)
            // The step is view state, so setting it records no step and writes no draft
            assertEquals(0, editor.drafts.saved.size)

            editor.viewModel.onLayerGrowClicked()
            advanceUntilIdle()
            assertClose(Rect(88f, 8f, 172f, 72f), editor.selected()!!.box!!)
            assertEquals(HistoryLabel.Resize(editor.layer(three).ref), editor.lastLabel())
            editor.viewModel.onLayerShrinkClicked()
            advanceUntilIdle()
            assertClose(Rect(100f, 20f, 160f, 60f), editor.selected()!!.box!!)

            // Another layer keeps the typed step, and the dialog opens on it
            select(editor, two)
            assertEquals(12, editor.selected()!!.growStep)
            editor.viewModel.onGrowStepClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.GrowStep("12", Availability.Available), editor.ready().dialog)
        }

    @Test
    fun shrinkStopsAtTheFloorWithItsReason() =
        runTest(dispatcher) {
            val tiny = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(10f, 10f, 11f, 11f))))
            val editor = editor { it.updateLayer(three) { layer -> layer.copy(shape = tiny) } }
            select(editor, three)
            editor.viewModel.onLayerAdjustClicked()
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerAtMinimumSize), editor.selected()!!.shrink)
            editor.viewModel.onLayerShrinkClicked()
            advanceUntilIdle()
            assertEquals(0, editor.drafts.saved.size)
        }

    @Test
    fun aCopyIsCurrent() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            editor.viewModel.onLayerDuplicateClicked(three)
            advanceUntilIdle()
            val copy =
                editor
                    .ready()
                    .document.layers
                    .last()
            assertEquals(LayerId(4), copy.id)
            assertEquals(small, copy.shape)
            assertEquals(HistoryLabel.Duplicate(editor.layer(three).ref, copy.ref), editor.lastLabel())
            assertEquals(copy.id, editor.selected()?.id)

            editor.viewModel.onLayerDuplicateClicked(one)
            advanceUntilIdle()
            assertEquals(LayerId(5), editor.selected()?.id)
        }

    @Test
    fun hideLockAndOpacityAreStepsAndWorkOnLockedLayers() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerLockedToggled(two)
            editor.viewModel.onLayerHiddenToggled(two)
            editor.viewModel.onLayerOpacityChanged(two, 1.4f)
            editor.viewModel.onLayerOpacityChanged(two, 0.4f)
            editor.viewModel.onLayerOpacityChanged(two, Float.NaN)
            editor.viewModel.onLayerOpacityReleased(two)
            advanceUntilIdle()
            val layer = editor.layer(two)
            assertTrue(layer.locked)
            assertTrue(layer.hidden)
            assertEquals(0.4f, layer.previewOpacity)
            assertEquals(
                listOf(
                    HistoryLabel.PreviewOpacity(layer.ref, 0.4f),
                    HistoryLabel.SetHidden(listOf(layer.ref), true),
                    HistoryLabel.SetLocked(layer.ref, true),
                ),
                editor
                    .ready()
                    .history.rows
                    .map { it.label },
            )
        }

    @Test
    fun anOpacitySliderShowsEachMoveAndRecordsOneStepOnRelease() =
        runTest(dispatcher) {
            val editor = editor()
            val steps =
                editor
                    .ready()
                    .history.rows.size
            editor.viewModel.onLayerOpacityChanged(two, 0.8f)
            editor.viewModel.onLayerOpacityChanged(two, 0.3f)
            advanceUntilIdle()
            assertEquals(0.3f, editor.layer(two).previewOpacity)
            assertEquals(two, editor.ready().slidingLayer)
            assertEquals(
                steps,
                editor
                    .ready()
                    .history.rows.size,
            )

            editor.viewModel.onLayerOpacityReleased(two)
            advanceUntilIdle()
            assertEquals(0.3f, editor.layer(two).previewOpacity)
            assertEquals(null, editor.ready().slidingLayer)
            assertEquals(
                steps + 1,
                editor
                    .ready()
                    .history.rows.size,
            )
            assertEquals(HistoryLabel.PreviewOpacity(editor.layer(two).ref, 0.3f), editor.lastLabel())

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(1f, editor.layer(two).previewOpacity)
        }

    @Test
    fun anUndoDuringAnOpacityMoveTakesBackTheMoveAndLeavesNoneShowing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerOpacityChanged(two, 0.3f)
            advanceUntilIdle()

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(1f, editor.layer(two).previewOpacity)
            assertEquals(null, editor.ready().slidingLayer)
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(0.3f, editor.layer(two).previewOpacity)
            assertEquals(HistoryLabel.PreviewOpacity(editor.layer(two).ref, 0.3f), editor.lastLabel())
        }

    @Test
    fun deleteInARowsMenuMakesTheLayerBelowCurrent() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            editor.viewModel.onLayerDeleteClicked(three)
            advanceUntilIdle()
            assertNull(editor.ready().document.layer(three))
            assertEquals(two, editor.selected()?.id)
            assertIs<HistoryLabel.DeleteLayers>(editor.lastLabel())

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNotNull(editor.ready().document.layer(three))

            // Another layer's row leaves the current one as it is
            editor.viewModel.onLayerDeleteClicked(three)
            advanceUntilIdle()
            assertEquals(two, editor.selected()?.id)
        }

    @Test
    fun theSheetsDeleteWalksDownTheLayersAndKeepsTheSheetOpen() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayersClicked()
            editor.viewModel.onLayerSelected(two)
            advanceUntilIdle()

            fun delete(): CurrentLayer {
                assertEquals(Availability.Available, editor.ready().layersPanel.delete)
                editor.viewModel.onPanelDeleteClicked()
                advanceUntilIdle()
                assertEquals(EditorSheet.Layers, editor.ready().sheet)
                return editor.ready().current
            }
            assertEquals(CurrentLayer.Existing(one), delete())
            // Nothing is below the bottom layer
            assertEquals(CurrentLayer.Existing(three), delete())
            assertEquals(CurrentLayer.Pending(), delete())
            assertEquals(
                3,
                editor
                    .ready()
                    .history.rows.size,
            )
            assertEquals(Availability.Unavailable(UnavailableReason.NoLayersToDelete), editor.ready().layersPanel.delete)
            editor.viewModel.onPanelDeleteClicked()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(CurrentLayer.Existing(three), editor.ready().current)
            assertEquals(EditorSheet.Layers, editor.ready().sheet)
        }

    @Test
    fun theSheetsDeleteDropsTheNewEmptyLayerWithoutAStep() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayersClicked()
            editor.viewModel.onLayerSelected(two)
            editor.viewModel.onNewLayerClicked()
            advanceUntilIdle()
            assertEquals(CurrentLayer.Pending(below = two), editor.ready().current)
            val steps =
                editor
                    .ready()
                    .history.rows.size
            editor.viewModel.onPanelDeleteClicked()
            advanceUntilIdle()
            assertEquals(CurrentLayer.Existing(two), editor.ready().current)
            assertEquals(3, editor.ready().layerCount)
            assertEquals(
                steps,
                editor
                    .ready()
                    .history.rows.size,
            )
            assertEquals(EditorSheet.Layers, editor.ready().sheet)
        }

    @Test
    fun theSheetsDeleteRefusesALockedCurrentLayer() =
        runTest(dispatcher) {
            val editor = editor { it.updateLayer(two) { layer -> layer.copy(locked = true) } }
            editor.viewModel.onLayerSelected(two)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerLocked), editor.ready().layersPanel.delete)
            editor.viewModel.onPanelDeleteClicked()
            advanceUntilIdle()
            assertEquals(3, editor.ready().layerCount)
        }

    @Test
    fun mergeDownIsOneStepThatLeavesTheMergedLayerCurrent() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayersClicked()
            select(editor, two)
            assertEquals(Availability.Available, editor.ready().layersPanel.merge)
            val upper = editor.layer(two).ref
            editor.viewModel.onLayerOpacityChanged(two, 0.5f)
            editor.viewModel.onMergeDownClicked()
            advanceUntilIdle()

            val merged = editor.layer(one)
            assertEquals(LayerRef(LayerKind.Stroke, 2, null), merged.ref)
            assertEquals(HistoryLabel.MergeDown(upper, merged.ref), editor.lastLabel())
            assertEquals(CurrentLayer.Existing(one), editor.ready().current)
            assertEquals(EditorSheet.Layers, editor.ready().sheet)
            assertEquals(2, editor.ready().layerCount)
            assertEquals(Availability.Unavailable(UnavailableReason.NoLayerBelow), editor.ready().layersPanel.merge)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(
                listOf(wide, bar, small),
                editor
                    .ready()
                    .document.layers
                    .map { it.shape },
            )
            assertEquals(0.5f, editor.layer(two).previewOpacity)
        }

    @Test
    fun aMergedLayerMovesTurnsGrowsAndTakesTheBrushAndTheEraser() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, two)
            editor.viewModel.onMergeDownClicked()
            advanceUntilIdle()
            val merged = editor.layer(one)
            editor.viewModel.onLayerNudged(Point(1f, 0f))
            advanceUntilIdle()
            assertEquals(HistoryLabel.Move(listOf(merged.ref)), editor.lastLabel())
            editor.viewModel.onLayerChanged(one, editor.layer(one).shape.translated(Point(9f, 5f)))
            advanceUntilIdle()
            assertEquals(merged.shape.translated(Point(10f, 5f)), editor.layer(one).shape)
            editor.viewModel.onLayerRotated(one, 20f)
            advanceUntilIdle()
            assertEquals(HistoryLabel.Rotate(merged.ref), editor.lastLabel())
            assertEquals(Availability.Available, editor.selected()!!.grow)
            editor.viewModel.onLayerGrowClicked()
            advanceUntilIdle()
            assertEquals(HistoryLabel.Resize(merged.ref), editor.lastLabel())
            assertEquals(Availability.Available, editor.ready().draw)
        }

    @Test
    fun mergeDownRefusedRecordsNothing() =
        runTest(dispatcher) {
            val editor = editor { it.updateLayer(one) { layer -> layer.copy(locked = true) } }
            editor.viewModel.onLayerSelected(two)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerBelowLocked), editor.ready().layersPanel.merge)
            editor.viewModel.onMergeDownClicked()
            editor.viewModel.onNewLayerClicked()
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.LayerStillEmpty), editor.ready().layersPanel.merge)
            editor.viewModel.onMergeDownClicked()
            advanceUntilIdle()
            assertEquals(3, editor.ready().layerCount)
            assertEquals(0, editor.drafts.saved.size)
        }

    @Test
    fun renameChecksTheLengthTrimsAndPutsTheDefaultBackWhenEmpty() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerRenameClicked(two)
            advanceUntilIdle()
            val dialog = assertIs<EditorDialog.RenameLayer>(editor.ready().dialog)
            assertEquals("", dialog.text)
            assertEquals(Availability.Available, dialog.confirm)

            editor.viewModel.onDialogTextChanged("x".repeat(65))
            advanceUntilIdle()
            assertEquals(
                Availability.Unavailable(UnavailableReason.LayerNameTooLong),
                editor
                    .ready()
                    .dialog!!
                    .let {
                        it as EditorDialog.TextDialog
                    }.confirm,
            )
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNotNull(editor.ready().dialog)

            editor.viewModel.onDialogTextChanged("  Card number  ")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
            assertEquals("Card number", editor.layer(two).name)
            assertEquals(HistoryLabel.Rename(Layer(two, 1, bar).ref, "Card number"), editor.lastLabel())

            editor.viewModel.onLayerRenameClicked(two)
            advanceUntilIdle()
            assertEquals("Card number", (editor.ready().dialog as EditorDialog.RenameLayer).text)
            editor.viewModel.onDialogTextChanged("   ")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNull(editor.layer(two).name)
        }

    @Test
    fun aRenameWhoseLayerGoesAwayIsDropped() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerDeleteClicked(three)
            advanceUntilIdle()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            editor.viewModel.onLayerRenameClicked(three)
            advanceUntilIdle()
            assertNotNull(editor.ready().dialog)
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
        }

    @Test
    fun checkedRowsDeleteAsOneStepUnlessOneIsLocked() =
        runTest(dispatcher) {
            val editor = editor { it.updateLayer(one) { layer -> layer.copy(locked = true) } }
            editor.viewModel.onLayersClicked()
            editor.viewModel.onLayerSelected(three)
            editor.viewModel.onLayerChecked(one)
            editor.viewModel.onLayerChecked(three)
            advanceUntilIdle()
            assertEquals(setOf(one, three), editor.ready().layersPanel.checked)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerLocked), editor.ready().layersPanel.delete)
            editor.viewModel.onPanelDeleteClicked()
            advanceUntilIdle()
            assertEquals(3, editor.ready().layerCount)

            editor.viewModel.onLayerChecked(one)
            editor.viewModel.onLayerChecked(two)
            editor.viewModel.onPanelDeleteClicked()
            advanceUntilIdle()
            assertEquals(
                listOf(one),
                editor
                    .ready()
                    .document.layers
                    .map { it.id },
            )
            val label = assertIs<HistoryLabel.DeleteLayers>(editor.lastLabel())
            assertEquals(2, label.layers.size)
            assertEquals(
                1,
                editor
                    .ready()
                    .history.rows.size,
            )
            assertEquals(emptySet(), editor.ready().layersPanel.checked)
            // Both the current layer and the one below it went
            assertEquals(CurrentLayer.Existing(one), editor.ready().current)
            assertEquals(EditorSheet.Layers, editor.ready().sheet)
        }

    private fun frame(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = listOf(Point(left, top), Point(right, top), Point(right, bottom), Point(left, bottom))

    /** Layers 2 and 3 as a group, through their checked rows, which are the same set a rectangle makes. */
    private suspend fun TestScope.groupTwo(editor: Editor) {
        for (id in listOf(two, three)) editor.viewModel.onLayerChecked(id)
        advanceUntilIdle()
        assertEquals(listOf(two, three), editor.ready().selection.group)
    }

    @Test
    fun aFrameTouchingSeveralLayersSelectsThemTogether() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            // It touches the middle of the bar and lies inside the large rectangle, which both count
            editor.viewModel.onLayersFramed(frame(240f, 240f, 260f, 260f))
            advanceUntilIdle()
            assertEquals(listOf(one, two), editor.ready().selection.group)
            assertNull(editor.selected())
            assertEquals(CurrentLayer.Existing(three), editor.ready().current)
            assertEquals(setOf(one, two), editor.ready().layersPanel.checked)
            assertEquals(emptyList(), editor.ready().history.rows)

            // Other tools have no group, and Pointer has it again
            editor.viewModel.onToolSelected(EditorTool.Brush)
            advanceUntilIdle()
            assertEquals(emptyList(), editor.ready().selection.group)
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            advanceUntilIdle()
            assertEquals(listOf(one, two), editor.ready().selection.group)
        }

    @Test
    fun aFrameTouchingOneLayerSelectsItAndAnEmptyOneDeselects() =
        runTest(dispatcher) {
            val editor = editor()
            groupTwo(editor)
            editor.viewModel.onLayersFramed(frame(400f, 300f, 450f, 350f))
            advanceUntilIdle()
            assertEquals(one, editor.selected()?.id)
            assertEquals(CurrentLayer.Existing(one), editor.ready().current)
            assertEquals(emptySet(), editor.ready().layersPanel.checked)

            editor.viewModel.onLayersFramed(frame(700f, 500f, 800f, 600f))
            advanceUntilIdle()
            assertNull(editor.selected())
            assertEquals(CurrentLayer.Existing(one), editor.ready().current)
        }

    /** The rectangle starts in the margin round the image, past its left and top edges and past the crop. */
    @Test
    fun aFrameMayStartOffTheImage() =
        runTest(dispatcher) {
            val editor = editor(ImageTransform(crop = Rect(80f, 80f, 600f, 500f)))
            editor.viewModel.onLayersFramed(frame(-300f, -200f, 520f, 420f))
            advanceUntilIdle()
            assertEquals(listOf(one, two, three), editor.ready().selection.group)
        }

    @Test
    fun onlyThePointerFramesLayers() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Brush)
            editor.viewModel.onLayersFramed(frame(0f, 0f, 1000f, 800f))
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            advanceUntilIdle()
            assertEquals(emptySet(), editor.ready().layersPanel.checked)
        }

    @Test
    fun aTapEndsTheGroup() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, one)
            groupTwo(editor)
            miss(editor)
            assertEquals(emptyList(), editor.ready().selection.group)
            assertEquals(emptySet(), editor.ready().layersPanel.checked)
            assertNull(editor.selected())

            groupTwo(editor)
            editor.viewModel.onImageTapped(Point(230f, 140f), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(emptyList(), editor.ready().selection.group)
            assertEquals(three, editor.selected()?.id)
        }

    @Test
    fun aGroupMovesAsOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            groupTwo(editor)
            editor.viewModel.onGroupMoved(Point(30f, 40f))
            advanceUntilIdle()
            assertEquals(bar.translated(Point(30f, 40f)), editor.layer(two).shape)
            assertEquals(small.translated(Point(30f, 40f)), editor.layer(three).shape)
            assertEquals(wide, editor.layer(one).shape)
            assertEquals(HistoryLabel.Move(listOf(editor.layer(three).ref, editor.layer(two).ref)), editor.lastLabel())
            assertEquals(listOf(two, three), editor.ready().selection.group)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(bar, editor.layer(two).shape)
            assertEquals(small, editor.layer(three).shape)
            assertEquals(listOf(two, three), editor.ready().selection.group)
        }

    @Test
    fun aHeldArrowMovesTheGroupInOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            groupTwo(editor)
            editor.viewModel.onLayerNudged(Point(1f, 0f))
            repeat(3) { editor.viewModel.onLayerNudged(Point(1f, 0f), continues = true) }
            advanceUntilIdle()
            assertEquals(bar.translated(Point(4f, 0f)), editor.layer(two).shape)
            assertEquals(small.translated(Point(4f, 0f)), editor.layer(three).shape)
            assertEquals(
                1,
                editor
                    .ready()
                    .history.rows.size,
            )
        }

    @Test
    fun theGroupsEyeHidesAndShowsItAndKeepsItSelected() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, one)
            groupTwo(editor)
            val refs = listOf(editor.layer(three).ref, editor.layer(two).ref)
            editor.viewModel.onGroupHiddenToggled()
            advanceUntilIdle()
            assertEquals(listOf(false, true, true), listOf(one, two, three).map { editor.layer(it).hidden })
            assertEquals(HistoryLabel.SetHidden(refs, true), editor.lastLabel())
            assertEquals(listOf(two, three), editor.ready().selection.group)
            assertTrue(editor.ready().selection.groupHidden)
            assertEquals(setOf(two, three), editor.ready().layersPanel.checked)

            editor.viewModel.onGroupHiddenToggled()
            advanceUntilIdle()
            assertEquals(listOf(false, false, false), listOf(one, two, three).map { editor.layer(it).hidden })
            assertEquals(HistoryLabel.SetHidden(refs, false), editor.lastLabel())
            assertFalse(editor.ready().selection.groupHidden)
            assertEquals(
                2,
                editor
                    .ready()
                    .history.rows.size,
            )
        }

    /** As with one layer, the eye is closed only while all are hidden, so a mixed group's eye hides the rest. */
    @Test
    fun aMixedGroupsEyeHidesTheOnesThatShow() =
        runTest(dispatcher) {
            val editor = editor()
            groupTwo(editor)
            editor.viewModel.onLayerHiddenToggled(three)
            advanceUntilIdle()
            assertEquals(listOf(two, three), editor.ready().selection.group)
            assertFalse(editor.ready().selection.groupHidden)

            editor.viewModel.onGroupHiddenToggled()
            advanceUntilIdle()
            assertEquals(HistoryLabel.SetHidden(listOf(editor.layer(two).ref), true), editor.lastLabel())
            assertTrue(editor.ready().selection.groupHidden)
        }

    @Test
    fun aHiddenGroupMovesAndDeletesButAFrameLeavesHiddenLayersOut() =
        runTest(dispatcher) {
            val editor = editor()
            groupTwo(editor)
            editor.viewModel.onGroupHiddenToggled()
            editor.viewModel.onGroupMoved(Point(30f, 0f))
            advanceUntilIdle()
            assertEquals(bar.translated(Point(30f, 0f)), editor.layer(two).shape)
            assertEquals(small.translated(Point(30f, 0f)), editor.layer(three).shape)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            miss(editor)
            // Of the three it touches, only the large rectangle shows
            editor.viewModel.onLayersFramed(frame(130f, 110f, 470f, 270f))
            advanceUntilIdle()
            assertEquals(emptyList(), editor.ready().selection.group)
            assertEquals(one, editor.selected()?.id)

            for (id in listOf(two, three)) editor.viewModel.onLayerChecked(id)
            advanceUntilIdle()
            assertTrue(editor.ready().selection.groupHidden)
            editor.viewModel.onGroupDeleteClicked()
            advanceUntilIdle()
            assertEquals(
                listOf(one),
                editor
                    .ready()
                    .document.layers
                    .map { it.id },
            )
        }

    @Test
    fun deletingTheGroupIsOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, one)
            groupTwo(editor)
            editor.viewModel.onGroupDeleteClicked()
            advanceUntilIdle()
            assertEquals(
                listOf(one),
                editor
                    .ready()
                    .document.layers
                    .map { it.id },
            )
            assertEquals(2, assertIs<HistoryLabel.DeleteLayers>(editor.lastLabel()).layers.size)
            assertEquals(emptyList(), editor.ready().selection.group)
            // Checking rows never deselected the current layer
            assertEquals(one, editor.selected()?.id)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(3, editor.ready().layerCount)
            assertEquals(emptyList(), editor.ready().selection.group)
        }

    @Test
    fun aLockOrAnUndoTakesALayerOutOfTheGroupAndAHideDoesNot() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerDuplicateClicked(three)
            advanceUntilIdle()
            val copy =
                editor
                    .ready()
                    .document.layers
                    .last()
                    .id
            for (id in listOf(two, three, copy)) editor.viewModel.onLayerChecked(id)
            advanceUntilIdle()
            assertEquals(listOf(two, three, copy), editor.ready().selection.group)

            editor.viewModel.onLayerLockedToggled(two)
            advanceUntilIdle()
            assertEquals(listOf(three, copy), editor.ready().selection.group)
            editor.viewModel.onUndoClicked()
            editor.viewModel.onLayerHiddenToggled(three)
            advanceUntilIdle()
            assertEquals(listOf(two, three, copy), editor.ready().selection.group)
            editor.viewModel.onUndoClicked()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(listOf(two, three), editor.ready().selection.group)
        }

    /** The rows checked in the panel are the group, so TalkBack reaches it without the rectangle. */
    @Test
    fun checkedRowsAreAGroupFromTwoOn() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, one)
            editor.viewModel.onLayerChecked(three)
            advanceUntilIdle()
            assertEquals(emptyList(), editor.ready().selection.group)
            assertEquals(one, editor.selected()?.id)
            editor.viewModel.onLayerChecked(two)
            advanceUntilIdle()
            assertEquals(listOf(two, three), editor.ready().selection.group)
            assertNull(editor.selected())
            // As for a single layer, a tap on nothing lets go of everything
            miss(editor)
            assertNull(editor.selected())
            assertEquals(emptySet(), editor.ready().layersPanel.checked)
        }

    @Test
    fun aNewAreaIsSelectedInPlaceOfTheGroup() =
        runTest(dispatcher) {
            val editor = editor()
            groupTwo(editor)
            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onRegionDrawn(rectangle(600f, 500f, 700f, 600f))
            advanceUntilIdle()
            assertEquals(emptyList(), editor.ready().selection.group)
            assertEquals(
                editor
                    .ready()
                    .document.layers
                    .last()
                    .id,
                editor.selected()?.id,
            )
        }

    @Test
    fun aCheckedLayerDeletedFromItsRowComesBackUnchecked() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerChecked(one)
            editor.viewModel.onLayerDeleteClicked(one)
            advanceUntilIdle()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNotNull(editor.ready().document.layer(one))
            assertEquals(emptySet(), editor.ready().layersPanel.checked)
        }

    @Test
    fun reorderMovesInTheBottomFirstList() =
        runTest(dispatcher) {
            val editor = editor { it.updateLayer(three) { layer -> layer.copy(locked = true) } }
            editor.viewModel.onLayerReordered(three, 0)
            advanceUntilIdle()
            assertEquals(
                listOf(three, one, two),
                editor
                    .ready()
                    .document.layers
                    .map { it.id },
            )
            assertEquals(
                listOf(two, one, three),
                editor
                    .ready()
                    .layersPanel.rows
                    .map { it.layer.id },
            )
            assertEquals(HistoryLabel.Reorder(editor.layer(three).ref), editor.lastLabel())
        }

    @Test
    fun aLayerAnUndoTookAwayIsCurrentAgainAfterTheRedo() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerDuplicateClicked(three)
            advanceUntilIdle()
            select(editor, LayerId(4))
            editor.viewModel.onLayerAdjustClicked()
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertNull(editor.selected())
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertEquals(LayerId(4), editor.selected()?.id)
        }

    @Test
    fun aHeldArrowKeyIsOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            select(editor, three)
            val before = editor.ready().history.current
            editor.viewModel.onLayerNudged(Point(1f, 0f))
            repeat(4) { editor.viewModel.onLayerNudged(Point(1f, 0f), continues = true) }
            advanceUntilIdle()
            assertEquals(small.translated(Point(5f, 0f)), editor.layer(three).shape)
            assertEquals(before + 1, editor.ready().history.current)
            editor.viewModel.onLayerNudged(Point(1f, 0f))
            advanceUntilIdle()
            assertEquals(before + 2, editor.ready().history.current)
        }
}
