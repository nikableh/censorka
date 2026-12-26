package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import moe.nikableh.censorka.R
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel
import moe.nikableh.censorka.ui.editor.ImageRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.geometry.Rect as ScreenRect

/** The layers sheet, crop and the ruler's first open driven through the real ViewModel, as the route wires them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorLayersCropTest {
    @get:Rule
    val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var viewModel: EditorViewModel
    private val cropDrags = mutableListOf<CropGrab>()
    private val view = CanvasViewState()

    @After
    fun tearDown() = scope.cancel()

    private fun show(history: History) {
        val drafts = MemoryDraftRepository(Draft(SourceInfo("image/png"), history))
        viewModel =
            EditorViewModel(
                DRAFT_ID,
                drafts,
                Autosaver(drafts, scope),
                MemorySettingsRepository(),
                memoryImageAdder(drafts, ImageSize(300, 200)),
                TextPainter.None,
                memoryFontShelf(),
            )
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val state by viewModel.uiState.collectAsState()
                val actions =
                    remember {
                        editorActions(viewModel, view, {}, {}).let { bound ->
                            bound.copy(
                                crop =
                                    bound.crop.copy(onDrag = { grab, delta ->
                                        cropDrags += grab
                                        viewModel.onCropDragged(grab, delta)
                                    }),
                            )
                        }
                    }
                EditorScreen(state = state, images = null, comparing = false, viewState = view, actions = actions)
            }
        }
        compose.waitForIdle()
    }

    private val ready get() = viewModel.uiState.value as EditorUiState.Ready

    private fun string(id: Int) = context.getString(id)

    @Test
    fun theRulerOpensLevelOnATurnedAndZoomedView() {
        show(EditorFixtures.fourLayers)
        // Past a half turn, where a ruler read as a line would have its handle on the left
        view.transformBy(Offset.Zero, Offset(150f, 240f), 3f, 200f)
        compose.onNodeWithContentDescription(string(R.string.editor_ruler)).performClick()
        compose.waitForIdle()
        val grip = compose.onNodeWithContentDescription(string(R.string.ruler_move)).getUnclippedBoundsInRoot()
        val handle = compose.onNodeWithContentDescription(string(R.string.ruler_rotate)).getUnclippedBoundsInRoot()
        assertEquals(grip.top.value, handle.top.value, 0.5f)
        assertEquals(76f, (handle.left - grip.left).value, 0.5f)
    }

    @Test
    fun aLongTextTakesTwoLinesOfItsRow() {
        val words = "word ".repeat(400).trim()
        val text = LayerShape.Text(words, TextLook(), 20f, RegionPrimitive.Rectangle(Point(100f, 100f), 80f, 30f))
        val (document, layer) = Document(EditorFixtures.imageSize).addLayer(text)
        show(History.start(Document(EditorFixtures.imageSize)).record(HistoryLabel.AddText(layer.ref), document))
        viewModel.onLayersClicked()
        compose.waitForIdle()
        val row = compose.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("The words are ${row.size.height} px tall", row.size.height < with(compose.density) { 48.dp.toPx() })
    }

    @Test
    fun newLayerOffersAnEmptyLayerAnImageAndTheClipboards() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        openNewLayerMenu()
        // The clipboard holds no image, so Paste image says so in place of closing the menu
        compose.onNodeWithText(string(R.string.start_paste_image)).performClick()
        compose.waitForIdle()
        assertNull(ready.addImage.request)
        compose.onNodeWithText(string(R.string.message_clipboard_has_no_image)).assertExists()

        compose.onNodeWithText(string(R.string.start_open_image)).performClick()
        compose.waitForIdle()
        assertEquals(ImageRequest.Pick, ready.addImage.request)
        viewModel.onImageRequestHandled()
        viewModel.onImageChosen("content://images/1")
        compose.waitForIdle()
        assertNull(ready.sheet)
        val image = ready.document.layers.last()
        assertEquals(image.id, ready.selection.layer?.id)

        viewModel.onLayersClicked()
        compose.waitForIdle()
        // Its row, and the name of the selected layer behind the sheet
        compose.onAllNodesWithText(context.getString(R.string.layer_image, 1)).assertCountEquals(2)
        compose.onAllNodesWithText(context.getString(R.string.size_in_pixels, 300, 200)).assertCountEquals(2)
        openNewLayerMenu()
        compose.onNodeWithText(string(R.string.editor_empty_layer)).performClick()
        compose.waitForIdle()
        assertEquals(0, ready.layersPanel.pending?.index)
    }

    private fun openNewLayerMenu() {
        val button = compose.onNodeWithText(string(R.string.editor_new_layer))
        button.assert(hasStateDescription(string(R.string.state_collapsed)))
        button.performClick()
        compose.waitForIdle()
        button.assert(hasStateDescription(string(R.string.state_expanded)))
    }

    @Test
    fun locateInARowMenuMakesTheLayerCurrentAndZoomsTheViewOntoIt() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        val name = context.getString(R.string.layer_stroke, 1)
        compose.onNodeWithContentDescription(context.getString(R.string.layers_row_more, name)).performClick()
        compose.onNodeWithText(string(R.string.layer_locate)).performClick()
        compose.waitForIdle()

        assertNull(ready.sheet)
        val first = ready.document.layers.first()
        assertEquals(first.id, ready.selection.layer?.id)
        assertNull(ready.locateLayer)
        assertTrue("The view did not zoom in: ${view.zoom}", view.zoom > 1f)
        assertEquals(0, view.rotationShown)
    }

    @Test
    fun changeStyleMovesTheViewOnceToWhereTheShapeClearsTheSheetOfEveryStyle() {
        view.transformBy(Offset(40f, 90f), Offset(-70f, 60f), zoomChange = 1.3f, rotationChange = 20f)
        val before = view.zoom to view.pan
        show(EditorFixtures.circleLayer)
        viewModel.onToolSelected(EditorTool.Pointer)
        viewModel.onLayerSelected(
            ready.document.layers
                .last()
                .id,
        )
        compose.waitForIdle()
        assertEquals(before, view.zoom to view.pan)

        compose.onNodeWithContentDescription(string(R.string.layer_change_style)).performClick()
        compose.waitForIdle()
        val glided = view.zoom to view.pan
        assertNotEquals(before, glided)
        // Blur with the hint has the tallest sheet, and the shape sits in the middle of what that one leaves
        compose.onNodeWithText(string(R.string.style_name_blur)).performClick()
        assertShapeAboveSheet()
        listOf(R.string.style_name_pixelate, R.string.style_name_smart_fill, R.string.style_name_solid).forEach {
            compose.onNodeWithText(string(it)).performClick()
            compose.waitForIdle()
            assertEquals(glided, view.zoom to view.pan)
        }

        compose.onNodeWithContentDescription(string(R.string.colour_pick)).performClick()
        compose.waitForIdle()
        assertNotNull(ready.pick)
        viewModel.onPickCancelled()
        compose.waitForIdle()
        assertEquals(glided, view.zoom to view.pan)

        viewModel.onSheetDismissed()
        compose.waitForIdle()
        assertEquals(glided, view.zoom to view.pan)
        assertEquals(0f, view.rotationDegrees, 0f)
    }

    /** The circle's box on screen lies between the zoom chip and the sheet, which is its own window. */
    private fun assertShapeAboveSheet() {
        compose.waitForIdle()
        val density = context.resources.displayMetrics.density
        // The handle's node starts at the sheet's top edge, with the padding over the bar
        val sheetTop =
            compose
                .onNodeWithContentDescription(string(R.string.action_close))
                .fetchSemanticsNode()
                .positionOnScreen.y
        val chip = compose.onNodeWithContentDescription(string(R.string.editor_reset_view)).fetchSemanticsNode().boundsInRoot
        val document = ready.document
        val circle = document.layers.last().shape
        val box = requireNotNull(circle.shownBounds(document.imageSize, document.transform))
        val corners =
            listOf(Offset(box.left, box.top), Offset(box.right, box.top), Offset(box.right, box.bottom), Offset(box.left, box.bottom))
                .map { view.outputToScreen(it, editorFit()) }
        val middle = corners.first().plus(corners[2]) / 2f
        assertTrue("$corners reach the sheet at $sheetTop", corners.all { it.y < sheetTop })
        assertTrue("$corners reach the zoom chip at ${chip.bottom}", corners.all { it.y > chip.bottom })
        // The chip is centred in a row as tall as a control
        val rowBottom = chip.center.y + Sizes.control.value * density / 2
        assertEquals((rowBottom + sheetTop) / 2, middle.y, 1f)
    }

    /** The canvas area of a phone without system bars. */
    private fun editorFit(): CanvasFit {
        val density = context.resources.displayMetrics.density
        val root =
            compose
                .onAllNodes(isRoot())
                .onFirst()
                .fetchSemanticsNode()
                .size
        val margin = Layout.screenMargin.value * density
        val top = (Layout.editorZoomChipY - Layout.editorTopBarY + Sizes.control + Spacing.s8).value * density
        val panelGap = (PanelHeight - Sizes.control - Sizes.controlLarge) / 2
        val bottom = root.height - (panelGap + PanelHeight + Spacing.s8).value * density
        return CanvasFit.of(ScreenRect(margin, top, root.width - margin, bottom), EditorFixtures.imageSize)
    }

    @Test
    fun checkingALayerMovesNoRow() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        val rows = (1..3).map { compose.onNodeWithText(context.getString(R.string.layer_stroke, it)) }
        val before = rows.map { it.getBoundsInRoot() }
        // The middle of a row is its Hide button
        rows.last().performTouchInput { longClick(percentOffset(0.1f, 0.5f)) }
        compose.waitForIdle()
        assertEquals(1, ready.layersPanel.checked.size)
        assertEquals(before, rows.map { it.getBoundsInRoot() })
        // While a row is checked a tap checks another
        rows.first().performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        compose.waitForIdle()
        assertEquals(2, ready.layersPanel.checked.size)
    }

    @Test
    fun deleteStaysUnderTheFingerAndTheSheetOpenDownToTheLastLayer() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        viewModel.onLayerSelected(
            ready.document.layers
                .last()
                .id,
        )
        compose.waitForIdle()
        val delete = compose.onNodeWithText(string(R.string.layers_delete))
        val place = delete.getBoundsInRoot()
        repeat(ready.document.layers.size) {
            delete.performClick()
            compose.waitForIdle()
            assertEquals(EditorSheet.Layers, ready.sheet)
            assertEquals(place, delete.getBoundsInRoot())
        }
        assertTrue(ready.document.layers.isEmpty())
        compose.onNodeWithText(string(R.string.layers_title)).assertIsDisplayed()
    }

    @Test
    fun mergeDownKeepsTheSheetOpenAndDeleteInPlace() {
        show(EditorFixtures.touchingHistory)
        viewModel.onLayersClicked()
        viewModel.onLayerSelected(
            ready.document.layers
                .last()
                .id,
        )
        compose.waitForIdle()
        val delete = compose.onNodeWithText(string(R.string.layers_delete))
        val place = delete.getBoundsInRoot()
        compose.onNodeWithText(string(R.string.layers_merge_down)).performClick()
        compose.waitForIdle()
        assertEquals(1, ready.document.layers.size)
        assertEquals(EditorSheet.Layers, ready.sheet)
        assertEquals(place, delete.getBoundsInRoot())
        viewModel.onLayerChecked(
            ready.document.layers
                .single()
                .id,
        )
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.layers_merge_down)).assertDoesNotExist()
        assertEquals(place, delete.getBoundsInRoot())
    }

    @Test
    fun aRowTapMakesALayerCurrentAndKeepsTheTool() {
        show(EditorFixtures.paintedHistory)
        viewModel.onToolSelected(EditorTool.Brush)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        val painted = ready.document.layer(EditorFixtures.paintedLayer)!!
        compose
            .onNodeWithText(
                context.getString(R.string.layer_stroke, painted.number),
            ).performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        compose.waitForIdle()
        assertEquals(
            painted.id,
            ready.layersPanel.rows
                .single { it.current }
                .layer.id,
        )
        assertEquals(EditorTool.Brush, ready.tool)
        assertTrue(ready.layersPanel.checked.isEmpty())
    }

    @Test
    fun aRegionRowTapMakesTheBrushSayWhy() {
        show(EditorFixtures.fourLayers)
        viewModel.onToolSelected(EditorTool.Brush)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        for ((name, draw) in listOf(
            R.string.layer_stroke to Availability.Available,
            R.string.layer_region to Availability.Unavailable(UnavailableReason.LayerIsNotAStroke),
        )) {
            compose.onNodeWithText(context.getString(name, 1)).performTouchInput { click(percentOffset(0.1f, 0.5f)) }
            compose.waitForIdle()
            assertEquals(EditorTool.Brush, ready.tool)
            assertEquals(draw, ready.draw)
        }
    }

    @Test
    fun aCropHandleDragReportsOnceOnLift() {
        show(EditorFixtures.empty)
        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        compose.waitForIdle()
        val corner = cropCanvasCorner()
        compose.onRoot().performTouchInput {
            down(0, corner)
            repeat(10) { moveBy(0, Offset(-15f, -15f)) }
        }
        compose.waitForIdle()
        assertTrue(cropDrags.isEmpty())
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()

        assertEquals(listOf(CropGrab.BottomRight), cropDrags)
        val full = Rect(0f, 0f, EditorFixtures.imageSize.width.toFloat(), EditorFixtures.imageSize.height.toFloat())
        assertNotEquals(full, ready.crop?.rect)
        assertTrue(ready.document.transform.isIdentity)
    }

    @Test
    fun applyRecordsTheCropAndCancelDropsIt() {
        show(EditorFixtures.idleHistory)
        val stepsBefore = ready.history.rows.size
        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        compose.onNodeWithContentDescription(string(R.string.crop_turn_right)).performClick()
        compose.onNodeWithText(string(R.string.crop_apply)).performClick()
        compose.waitForIdle()
        assertNull(ready.crop)
        assertEquals(1, ready.document.transform.quarterTurns)
        assertEquals(stepsBefore + 1, ready.history.rows.size)
        assertTrue(
            ready.document.layers
                .single()
                .shape is LayerShape.Stroke,
        )

        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        compose.onNodeWithContentDescription(string(R.string.crop_flip_horizontal)).performClick()
        compose.onNodeWithContentDescription(string(R.string.crop_cancel)).performClick()
        compose.waitForIdle()
        assertNull(ready.crop)
        assertEquals(1, ready.document.transform.quarterTurns)
        assertEquals(false, ready.document.transform.flipHorizontal)
        assertEquals(stepsBefore + 1, ready.history.rows.size)
    }

    @Test
    fun theAngleKeepsItsDecimalAtWholeDegrees() {
        show(EditorFixtures.empty)
        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        listOf(0f to "0.0", 0.5f to "0.5", 1f to "1.0", -2f to "-2.0").forEach { (degrees, shown) ->
            viewModel.onCropStraightenChanged(degrees)
            compose.onNodeWithText(context.getString(R.string.crop_angle, shown)).assertExists()
        }
    }

    /** The bottom right corner of a fresh crop frame, which covers the whole image, in root pixels. */
    private fun cropCanvasCorner(): Offset {
        val density = context.resources.displayMetrics.density
        val bar = compose.onNodeWithContentDescription(string(R.string.crop_cancel)).fetchSemanticsNode().boundsInRoot
        val angle = compose.onNodeWithText(context.getString(R.string.crop_angle, "0.0")).fetchSemanticsNode().boundsInRoot
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val gap = 8 * density
        val inset = 16 * density
        // The angle is centred on the zoom chip's line
        val canvas = ScreenRect(0f, bar.bottom + gap, width, angle.center.y - 22 * density - gap)
        val area = ScreenRect(inset, canvas.top + inset, width - inset, canvas.bottom - inset)
        val fit = CanvasFit.of(area, EditorFixtures.imageSize)
        return fit.centre + fit.outputCentre * fit.fitScale - Offset(2f, 2f)
    }
}
