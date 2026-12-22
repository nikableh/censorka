package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.HIT_SLOP_DP
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.geometry.layersTouching
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.LayerSelection
import moe.nikableh.censorka.ui.editor.SelectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Select and Pointer tools against a stand-in for the ViewModel that keeps the state the way it does: a drawn area,
 * a polygon, a tap on a layer, a drag of the selected layer, the brush and Select leaving layers alone and a long press
 * on a nudge arrow.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class SelectionGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun show(
        initial: EditorUiState.Ready,
        viewState: CanvasViewState = CanvasViewState(),
        editState: CanvasEditState = CanvasEditState(),
        actions: (get: () -> EditorUiState.Ready, set: (EditorUiState.Ready) -> Unit) -> EditorActions,
    ) {
        var state by mutableStateOf(initial)
        val editorActions = actions({ state }, { state = it })
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                // The frames' status bar, so the image sits where the screenshot tests and frames put it
                Column {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    EditorScreen(
                        state = state,
                        images = null,
                        comparing = false,
                        viewState = viewState,
                        editState = editState,
                        actions = editorActions,
                    )
                }
            }
        }
    }

    @Test
    fun aDrawnAreaIsHandedOverOnceOnLiftAndTheShapesStay() {
        val rectangleChip = context.getString(R.string.shape_rectangle).capitalized()
        val drawn = mutableListOf<RegionPrimitive>()
        val taps = mutableListOf<Point>()
        show(EditorFixtures.ready(EditorFixtures.empty, tool = EditorTool.Select)) { _, _ ->
            EditorActions(selection = SelectionActions(onRegionDraw = { drawn += it }, onImageTap = { point, _ -> taps += point }))
        }
        compose.onRoot().performTouchInput {
            down(0, dp(image(60f to 200f)))
            repeat(10) { moveBy(0, Offset(30f, 20f)) }
            assertTrue(drawn.isEmpty())
            up(0)
        }
        compose.waitForIdle()
        val rectangle = drawn.single() as RegionPrimitive.Rectangle
        // 300 by 200 px at xxhdpi is 100 by 67 dp, 200 by 133 source pixels at the fit's half dp per pixel
        assertEquals(200f, rectangle.width, 2f)
        assertEquals(133f, rectangle.height, 2f)
        compose.onNodeWithContentDescription(rectangleChip).assertExists()

        compose.onRoot().performTouchInput { click(dp(image(200f to 300f))) }
        compose.waitForIdle()
        assertEquals(1, drawn.size)
        assertTrue("A tap with Select selects nothing", taps.isEmpty())
    }

    @Test
    fun pickingAnotherToolDropsAnOpenPolygon() = interruptedPolygonStartsAgain { it.copy(tool = EditorTool.Brush) }

    @Test
    fun openingCropDropsAnOpenPolygon() = interruptedPolygonStartsAgain { it.copy(crop = EditorFixtures.crop) }

    /** Two corners, then [interrupt] and back, so the next three corners and a tap on the first close a triangle. */
    private fun interruptedPolygonStartsAgain(interrupt: (EditorUiState.Ready) -> EditorUiState.Ready) {
        val drawn = mutableListOf<RegionPrimitive>()
        val select =
            EditorFixtures.ready(
                EditorFixtures.empty,
                tool = EditorTool.Select,
                selection = SelectionState(shape = SelectionShape.Polygon),
            )
        var setState: (EditorUiState.Ready) -> Unit = {}
        show(select) { _, set ->
            setState = set
            EditorActions(selection = SelectionActions(onRegionDraw = { drawn += it }))
        }
        val corners = listOf(image(80f to 100f), image(240f to 120f), image(160f to 260f))
        tapAt(corners.take(2))
        setState(interrupt(select))
        compose.waitForIdle()
        setState(select)
        compose.waitForIdle()

        tapAt(corners + image(84f to 104f))
        val polygon = drawn.single() as RegionPrimitive.Polygon
        assertEquals(3, polygon.points.size)
    }

    private fun tapAt(points: List<Pair<Float, Float>>) =
        points.forEach { point ->
            compose.onRoot().performTouchInput { click(dp(point)) }
            compose.waitForIdle()
        }

    @Test
    fun tapWithThePointerReachesTheLayerUnderIt() {
        val history = EditorFixtures.fiveLayers
        val taps = mutableListOf<Pair<Point, Float>>()
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer)) { _, _ ->
            EditorActions(selection = SelectionActions(onImageTap = { point, scale -> taps += point to scale }))
        }
        compose.onRoot().performTouchInput { click(dp(onLine(STROKE_3))) }
        compose.waitForIdle()
        val (point, viewScale) = taps.single()
        assertEquals(history.document.layers[2].id, hitTest(history.document, point, HIT_SLOP_DP / viewScale))
    }

    @Test
    fun draggingTheSelectedLayerChangesItOnce() {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val id = document.layers[2].id
        val changes = mutableListOf<Pair<LayerId, LayerShape>>()
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = EditorFixtures.layerSelection(document, id))) { _, _ ->
            EditorActions(selection = SelectionActions(onLayerChange = { layer, shape -> changes += layer to shape }))
        }
        compose.onRoot().performTouchInput {
            down(0, dp(onLine(STROKE_3)))
            repeat(10) { moveBy(0, Offset(0f, 15f)) }
            assertTrue(changes.isEmpty())
            up(0)
        }
        compose.waitForIdle()
        val (layer, shape) = changes.single()
        assertEquals(id, layer)
        val before =
            (document.layer(id)!!.shape as LayerShape.Stroke)
                .paths
                .single()
                .points
                .first()
        val after =
            (shape as LayerShape.Stroke)
                .paths
                .single()
                .points
                .first()
        // 150 px down at xxhdpi is 50 dp, 100 source pixels, give or take a snap to the layers around it
        assertEquals(100f, after.distanceTo(before), SNAP_REACH)
    }

    @Test
    fun draggingTheRotateKnobTurnsTheLayerOnce() {
        val rectangle = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(300f, 400f), 200f, 100f))))
        val start = EditorFixtures.empty
        val (document, layer) = start.document.addLayer(rectangle)
        val history = start.record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle), document)
        val turns = mutableListOf<Pair<LayerId, Float>>()
        val selection = EditorFixtures.layerSelection(document, layer.id)
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection)) { _, _ ->
            EditorActions(selection = SelectionActions(onLayerRotate = { id, degrees -> turns += id to degrees }))
        }
        // The knob sits a 3 dp gap and a 48 dp stem above the top side, 6 and 96 source pixels at the fit
        val knob = source(Point(300f, 400f - 50f - 6f - 96f))
        compose.onRoot().performTouchInput {
            down(0, dp(knob))
            // A quarter of a circle round the centre, so the finger ends level with it on the right
            (1..10).forEach { step ->
                val radians = (step / 10.0 - 1.0) * PI / 2
                moveTo(0, dp(source(Point(300f + 152f * cos(radians).toFloat(), 400f + 152f * sin(radians).toFloat()))))
            }
            assertTrue(turns.isEmpty())
            up(0)
        }
        compose.waitForIdle()
        val (id, degrees) = turns.single()
        assertEquals(layer.id, id)
        assertEquals(90f, degrees, 1f)
    }

    @Test
    fun aTapOnTheRotateKnobKeepsTheSelection() {
        val rectangle = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(300f, 400f), 200f, 100f))))
        val start = EditorFixtures.empty
        val (document, layer) = start.document.addLayer(rectangle)
        val history = start.record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle), document)
        val edits = mutableListOf<String>()
        val selection = EditorFixtures.layerSelection(document, layer.id)
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection)) { _, _ ->
            EditorActions(
                selection =
                    SelectionActions(
                        onImageTap = { _, _ -> edits += "tap" },
                        onLayerRotate = { _, _ -> edits += "turn" },
                    ),
            )
        }
        compose.onRoot().performTouchInput { click(dp(source(Point(300f, 400f - 50f - 6f - 96f)))) }
        compose.waitForIdle()
        assertTrue(edits.isEmpty())
    }

    @Test
    fun aCornerOfAStrokeLayerScalesItWholeAboutTheCornerAcross() {
        val history = EditorFixtures.paintedHistory
        val document = history.document
        val id = EditorFixtures.paintedLayer
        val before = document.layer(id)!!.shape as LayerShape.Stroke
        val changes = mutableListOf<LayerShape>()
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = EditorFixtures.layerSelection(document, id))) { _, _ ->
            EditorActions(selection = SelectionActions(onLayerChange = { _, shape -> changes += shape }))
        }
        // The fit shows half a dp per source pixel
        val handles =
            editOutline(
                before,
                document,
                ComponentSizes.editOutlineLayerGap.value * 2,
            )!!.handles.filterIsInstance<EditHandle.Scale>()
        assertEquals(4, handles.size)
        val handle = handles.maxBy { it.knob.x + it.knob.y }
        compose.onRoot().performTouchInput {
            down(0, dp(image(handle.knob.x / 2 to handle.knob.y / 2)))
            repeat(10) { moveBy(0, Offset(15f, 15f)) }
            up(0)
        }
        compose.waitForIdle()
        val after = changes.single() as LayerShape.Stroke
        val factor = after.paths.first().width / before.paths.first().width
        assertTrue("factor $factor", factor > 1.2f)
        before.paths.zip(after.paths).forEach { (old, new) ->
            assertEquals(old.width * factor, new.width, 0.01f)
            old.points.zip(new.points).forEach { (p, q) ->
                val expected = handle.anchor + (p - handle.anchor) * factor
                assertEquals(expected.x, q.x, 0.01f)
                assertEquals(expected.y, q.y, 0.01f)
            }
        }
    }

    @Test
    fun draggingARegionKeepsItsStyle() {
        val history = EditorFixtures.fourLayers
        val document = history.document
        val id = document.layers.last().id
        val changes = mutableListOf<LayerShape>()
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = EditorFixtures.layerSelection(document, id))) { _, _ ->
            EditorActions(selection = SelectionActions(onLayerChange = { _, shape -> changes += shape }))
        }
        compose.onRoot().performTouchInput {
            down(0, dp(onLine(REGION)))
            repeat(10) { moveBy(0, Offset(15f, 0f)) }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(RedactionStyle.SmartFill, (changes.single() as LayerShape.Region).style)
    }

    @Test
    fun withThePointerADragOffTheSelectedLayerPans() {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val edits = mutableListOf<String>()
        val viewState = CanvasViewState()
        val selection = EditorFixtures.layerSelection(document, document.layers[2].id)
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection), viewState) { _, _ ->
            EditorActions(
                selection =
                    SelectionActions(
                        onLayerChange = { _, _ -> edits += "layer" },
                        onImageTap = { _, _ -> edits += "tap" },
                    ),
            )
        }
        compose.onRoot().performTouchInput {
            down(0, dp(image(300f to 60f)))
            repeat(10) { moveBy(0, Offset(0f, 15f)) }
            up(0)
        }
        compose.waitForIdle()
        assertTrue(edits.isEmpty())
        assertTrue(viewState.pan.y > 100f)
    }

    @Test
    fun theBrushNeitherSelectsNorMovesALayer() = otherToolsLeaveLayersAlone(EditorTool.Brush)

    @Test
    fun selectNeitherSelectsNorMovesALayer() = otherToolsLeaveLayersAlone(EditorTool.Select)

    /** Even with a layer selected, which the ViewModel never leaves under these tools, the canvas does not edit it. */
    private fun otherToolsLeaveLayersAlone(tool: EditorTool) {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val edits = mutableListOf<String>()
        val selection = EditorFixtures.layerSelection(document, document.layers[2].id)
        show(EditorFixtures.ready(history, tool = tool, selection = selection, currentLayer = null)) { _, _ ->
            EditorActions(
                onStrokeDrawn = { _, _ -> edits += "stroke" },
                selection =
                    SelectionActions(
                        onRegionDraw = { edits += "area" },
                        onLayerChange = { _, _ -> edits += "layer" },
                    ),
            )
        }
        compose.onRoot().performTouchInput {
            down(0, dp(onLine(STROKE_3)))
            repeat(10) { moveBy(0, Offset(15f, 15f)) }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(listOf(if (tool == EditorTool.Brush) "stroke" else "area"), edits)
        edits.clear()

        holdThenDrag(onLine(STROKE_3), step = Offset(15f, 15f))
        assertEquals(listOf(if (tool == EditorTool.Brush) "stroke" else "area"), edits)
    }

    @Test
    fun draggingALockedLayerShowsWhyOnce() {
        val id =
            EditorFixtures.fiveLayers.document.layers[2]
                .id
        val document = EditorFixtures.fiveLayers.document.updateLayer(id) { it.copy(locked = true) }
        val edits = mutableListOf<String>()
        val selection = EditorFixtures.layerSelection(document, id)
        show(EditorFixtures.ready(History.start(document), tool = EditorTool.Pointer, selection = selection)) { _, _ ->
            EditorActions(
                onStrokeDrawn = { _, _ -> edits += "stroke" },
                selection =
                    SelectionActions(
                        onRegionDraw = { edits += "area" },
                        onLayerChange = { _, _ -> edits += "layer" },
                        onImageTap = { _, _ -> edits += "tap" },
                    ),
            )
        }
        val text = context.getString(R.string.reason_layer_locked)
        compose.onRoot().performTouchInput { click(dp(onLine(STROKE_3))) }
        compose.waitForIdle()
        compose.onNodeWithText(text).assertDoesNotExist()
        assertEquals(listOf("tap"), edits)
        edits.clear()

        repeat(2) {
            compose.onRoot().performTouchInput {
                down(0, dp(onLine(STROKE_3)))
                repeat(10) { moveBy(0, Offset(15f, 15f)) }
                up(0)
            }
            compose.waitUntil(TOOLTIP_MILLIS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(TOOLTIP_MILLIS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
        }
        assertTrue(edits.isEmpty())
    }

    /** What the pointer reported, in the order it did. */
    private class PointerEdits {
        val frames = mutableListOf<List<Point>>()
        val moves = mutableListOf<Point>()
        val taps = mutableListOf<Point>()
        val others = mutableListOf<String>()

        val actions =
            EditorActions(
                selection =
                    SelectionActions(
                        onLayersFrame = { frames += it },
                        onGroupMove = { moves += it },
                        onImageTap = { point, _ -> taps += point },
                        onLayerChange = { _, _ -> others += "layer" },
                        onLayerRotate = { _, _ -> others += "turn" },
                    ),
            )

        fun assertNothing() {
            assertTrue(frames.isEmpty() && moves.isEmpty() && taps.isEmpty() && others.isEmpty())
        }
    }

    private fun showPointer(
        selection: SelectionState = SelectionState(),
        viewState: CanvasViewState = CanvasViewState(),
        history: History = EditorFixtures.fiveLayers,
        editState: CanvasEditState = CanvasEditState(),
    ): PointerEdits {
        val edits = PointerEdits()
        val state = EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection)
        show(state, viewState, editState) { _, _ -> edits.actions }
        return edits
    }

    /** Strokes 3 and 4 of [EditorFixtures.fiveLayers], the last two that are neither hidden nor locked before the region. */
    private val group =
        EditorFixtures.fiveLayers.document.layers
            .subList(2, 4)
            .map { it.id }

    @Test
    fun holdingAndDraggingFramesLayers() {
        val editState = CanvasEditState()
        val edits = showPointer(editState = editState)
        val document = EditorFixtures.fiveLayers.document
        compose.onRoot().performTouchInput { down(0, dp(image(4f to 4f))) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput { repeat(10) { moveBy(0, Offset(105f, 141f)) } }
        compose.waitForIdle()
        // Stroke 1 is locked and Stroke 2 hidden
        val open = document.layers.drop(2).map { it.id }
        assertEquals(open, editState.frame!!.touched)
        assertTrue(edits.frames.isEmpty())
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        assertEquals(open, document.layersTouching(edits.frames.single()))
        assertEquals(null, editState.frame)
        assertTrue(edits.taps.isEmpty() && edits.others.isEmpty())
    }

    @Test
    fun aHoldNeedsNoMoveToStart() {
        val haptics = mutableListOf<HapticFeedbackType>()
        val edits = PointerEdits()
        compose.setContent {
            CompositionLocalProvider(
                LocalHapticFeedback provides
                    object : HapticFeedback {
                        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                            haptics += hapticFeedbackType
                        }
                    },
            ) {
                CensorkaTheme(darkTheme = false) {
                    EditorScreen(
                        state = EditorFixtures.ready(EditorFixtures.fiveLayers, tool = EditorTool.Pointer),
                        images = null,
                        comparing = false,
                        viewState = CanvasViewState(),
                        actions = edits.actions,
                    )
                }
            }
        }
        compose.onRoot().performTouchInput { down(0, dp(image(150f to 200f))) }
        assertTrue(haptics.isEmpty())
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        // Nothing was framed, and it was no tap either
        edits.assertNothing()
    }

    @Test
    fun holdingOnTheSelectedLayerFramesInPlaceOfMovingIt() {
        val document = EditorFixtures.fiveLayers.document
        val edits = showPointer(EditorFixtures.layerSelection(document, document.layers[2].id))
        holdThenDrag(onLine(STROKE_3))
        assertEquals(1, edits.frames.size)
        assertTrue(edits.others.isEmpty())
    }

    @Test
    fun holdingOnALockedLayerFramesToo() {
        val document = EditorFixtures.fiveLayers.document
        val edits = showPointer(EditorFixtures.layerSelection(document, document.layers[0].id))
        holdThenDrag(onLine(72f to 88.5f))
        assertEquals(1, edits.frames.size)
    }

    @Test
    fun holdingOnAHandleStaysWithTheHandle() {
        val rectangle = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(300f, 400f), 200f, 100f))))
        val start = EditorFixtures.empty
        val (document, layer) = start.document.addLayer(rectangle)
        val history = start.record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Rectangle), document)
        val edits = showPointer(EditorFixtures.layerSelection(document, layer.id), history = history)
        // The bottom right corner, then the rotate knob
        holdThenDrag(source(Point(400f, 450f)))
        assertEquals(listOf("layer"), edits.others)
        holdThenDrag(source(Point(300f, 248f)), Offset(15f, 0f))
        assertEquals(listOf("layer", "turn"), edits.others)
        assertTrue(edits.frames.isEmpty())
    }

    @Test
    fun holdingOnAPolygonCornerOrMiddleStaysWithIt() {
        val edits = showCorners(square)
        holdThenDrag(source(square[0]), Offset(15f, 0f))
        holdThenDrag(source(Point(350f, 300f)), Offset(0f, -15f))
        assertEquals(listOf(0, 1), edits.reshapes.map { it.second })
        assertTrue(edits.others.isEmpty())
    }

    @Test
    fun aDragBeforeTheHoldPansAndNeverFrames() {
        val viewState = CanvasViewState()
        val edits = showPointer(viewState = viewState)
        compose.onRoot().performTouchInput {
            down(0, dp(image(60f to 400f)))
            repeat(5) { moveBy(0, Offset(20f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput {
            repeat(5) { moveBy(0, Offset(20f, 0f)) }
            up(0)
        }
        compose.waitForIdle()
        assertTrue(viewState.pan.x > 0f)
        edits.assertNothing()
    }

    @Test
    fun aSecondFingerDropsTheFrame() {
        val editState = CanvasEditState()
        val edits = showPointer(editState = editState)
        compose.onRoot().performTouchInput { down(0, dp(image(4f to 4f))) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput { repeat(10) { moveBy(0, Offset(60f, 60f)) } }
        compose.waitForIdle()
        assertTrue(editState.frame != null)
        compose.onRoot().performTouchInput {
            down(1, dp(image(300f to 100f)))
            moveBy(1, Offset(10f, 0f))
        }
        compose.waitForIdle()
        assertEquals(null, editState.frame)
        compose.onRoot().performTouchInput {
            up(1)
            moveBy(0, Offset(60f, 60f))
            up(0)
        }
        compose.waitForIdle()
        edits.assertNothing()
    }

    @Test
    fun aCancelledHoldChangesNothing() {
        val editState = CanvasEditState()
        val edits = showPointer(editState = editState)
        compose.onRoot().performTouchInput { down(0, dp(image(4f to 4f))) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput {
            repeat(10) { moveBy(0, Offset(60f, 60f)) }
            cancel()
        }
        compose.waitForIdle()
        assertEquals(null, editState.frame)
        edits.assertNothing()
    }

    /** The corners are the finger's screen corners, which taps there report too, whatever the view and the image do. */
    @Test
    fun theFrameIsUprightOnTheScreenInATurnedView() {
        val transform = ImageTransform(quarterTurns = 1, flipHorizontal = true, straightenDegrees = 7f, crop = Rect(80f, 60f, 780f, 560f))
        val viewState = CanvasViewState()
        viewState.transformBy(Offset(40f, 30f), Offset(10f, 20f), 1.7f, 25f)
        val document = EditorFixtures.fiveLayers.document.copy(transform = transform)
        val edits = showPointer(viewState = viewState, history = History.start(document))
        val from = image(120f to 180f)
        val to = from.first + 100f to from.second + 120f
        holdThenDrag(from, Offset(30f, 36f))
        tapAt(listOf(from, to.first to from.second, to, from.first to to.second))
        val corners = edits.frames.single()
        assertEquals(4, edits.taps.size)
        corners.zip(edits.taps).forEach { (corner, tapped) -> assertEquals(0f, corner.distanceTo(tapped), 0.5f) }
    }

    @Test
    fun aDragOnOneLayerOfAGroupMovesTheGroupOnce() {
        val editState = CanvasEditState()
        val edits = showPointer(SelectionState(group = group), editState = editState)
        val document = EditorFixtures.fiveLayers.document
        compose.onRoot().performTouchInput {
            down(0, dp(onLine(STROKE_3)))
            repeat(10) { moveBy(0, Offset(0f, 15f)) }
        }
        compose.waitForIdle()
        assertEquals(group, editState.layers.map { it.id })
        val live = editState.layers
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        val move = edits.moves.single()
        assertEquals(100f, move.distanceTo(Point.Zero), SNAP_REACH)
        assertEquals(live.map { it.shape }, group.map { document.layer(it)!!.shape.translated(move) })
        assertTrue(edits.taps.isEmpty() && edits.others.isEmpty())
    }

    @Test
    fun aDragBesideTheGroupPansAndATapReachesTheImage() {
        val viewState = CanvasViewState()
        val edits = showPointer(SelectionState(group = group), viewState)
        tapAt(listOf(onLine(STROKE_3)))
        assertEquals(1, edits.taps.size)
        compose.onRoot().performTouchInput {
            down(0, dp(image(300f to 440f)))
            repeat(10) { moveBy(0, Offset(-15f, 0f)) }
            up(0)
        }
        compose.waitForIdle()
        assertTrue(viewState.pan.x < 0f)
        assertTrue(edits.moves.isEmpty())
    }

    @Test
    fun theGroupsRowCountsHidesAndDeletes() {
        val clicks = mutableListOf<String>()
        val ready = EditorFixtures.ready(EditorFixtures.fiveLayers, tool = EditorTool.Pointer, selection = SelectionState(group = group))
        show(ready) { _, _ ->
            EditorActions(layers = LayerActions(onGroupHiddenToggle = { clicks += "eye" }, onGroupDeleteClick = { clicks += "delete" }))
        }
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.layers_selected, 2, 2)).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.group_show)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.group_hide)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.group_delete)).performClick()
        assertEquals(listOf("eye", "delete"), clicks)
        compose.onNodeWithContentDescription(context.getString(R.string.layer_adjust)).assertDoesNotExist()
    }

    @Test
    fun aHiddenGroupsEyeIsClosedAndShowsIt() {
        val clicks = mutableListOf<String>()
        val ready =
            EditorFixtures.ready(
                EditorFixtures.fiveLayers,
                tool = EditorTool.Pointer,
                selection = SelectionState(group = group, groupHidden = true),
            )
        show(ready) { _, _ -> EditorActions(layers = LayerActions(onGroupHiddenToggle = { clicks += "eye" })) }
        compose.onNodeWithContentDescription(context.getString(R.string.group_hide)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.group_show)).performClick()
        assertEquals(listOf("eye"), clicks)
    }

    /** A finger held still past the long press timeout on [at], then moved ten [step]s, 50 dp down by default, and lifted. */
    private fun holdThenDrag(
        at: Pair<Float, Float>,
        step: Offset = Offset(0f, 15f),
    ) {
        compose.onRoot().performTouchInput { down(0, dp(at)) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput {
            repeat(10) { moveBy(0, step) }
            up(0)
        }
        compose.waitForIdle()
    }

    /** What a polygon with its corners shown reported: reshapes as corners and the corner moved, marks, taps and layer changes. */
    private class CornerEdits {
        val reshapes = mutableListOf<Pair<List<Point>, Int>>()
        val marks = mutableListOf<Int>()
        val others = mutableListOf<String>()
    }

    /**
     * A selected polygon over [corners] in source pixels with its corners shown. At the fit's half dp per source pixel,
     * source (x, y) is at image dp (x / 2, y / 2).
     */
    private fun showCorners(corners: List<Point>): CornerEdits {
        val (document, layer) = Document(EditorFixtures.imageSize).addLayer(polygonRegion(corners, RedactionStyle.Solid()))
        val edits = CornerEdits()
        val selection = EditorFixtures.layerSelection(document, layer.id, corners = true)
        show(EditorFixtures.ready(History.start(document), tool = EditorTool.Pointer, selection = selection)) { _, _ ->
            EditorActions(
                selection =
                    SelectionActions(
                        onLayerReshape = { id, points, corner ->
                            assertEquals(layer.id, id)
                            edits.reshapes += points to corner
                        },
                        onCornerMark = { edits.marks += it },
                        onLayerChange = { _, _ -> edits.others += "layer" },
                        onImageTap = { _, _ -> edits.others += "tap" },
                    ),
            )
        }
        return edits
    }

    private fun source(point: Point) = image(point.x / 2 to point.y / 2)

    private fun drag(
        from: Point,
        step: Offset,
    ) {
        compose.onRoot().performTouchInput {
            down(0, dp(source(from)))
            repeat(10) { moveBy(0, step) }
            up(0)
        }
        compose.waitForIdle()
    }

    private val square = listOf(Point(200f, 300f), Point(500f, 300f), Point(500f, 700f), Point(200f, 700f))

    @Test
    fun draggingACornerMovesItAlone() {
        val edits = showCorners(square)
        // 150 px right at xxhdpi is 50 dp, 100 source pixels
        drag(square[0], Offset(15f, 0f))
        val (moved, corner) = edits.reshapes.single()
        assertEquals(0, corner)
        assertEquals(4, moved.size)
        assertEquals(300f, moved[0].x, 1f)
        assertEquals(300f, moved[0].y, 1f)
        assertEquals(square.drop(1), moved.drop(1))
        assertTrue(edits.others.isEmpty())
    }

    @Test
    fun draggingASideMiddleAddsACorner() {
        val edits = showCorners(square)
        drag(Point(350f, 300f), Offset(0f, -15f))
        val (added, corner) = edits.reshapes.single()
        assertEquals(1, corner)
        assertEquals(5, added.size)
        assertEquals(350f, added[1].x, 1f)
        assertEquals(200f, added[1].y, 1f)
        assertEquals(square[0], added[0])
        assertEquals(square.drop(1), added.drop(2))
        assertTrue(edits.others.isEmpty())
    }

    @Test
    fun tappingACornerMarksItAndChangesNothing() {
        val edits = showCorners(square)
        tapAt(listOf(source(square[1]), source(square[3])))
        assertEquals(listOf(1, 3), edits.marks)
        assertTrue(edits.reshapes.isEmpty())
        assertTrue("A tap on a corner fell through to the image", edits.others.isEmpty())
    }

    @Test
    fun aTapOnAMiddleDoesNothing() {
        val edits = showCorners(square)
        tapAt(listOf(source(Point(350f, 300f))))
        assertTrue(edits.reshapes.isEmpty())
        assertTrue(edits.marks.isEmpty())
        assertTrue("A tap on a middle fell through to the image", edits.others.isEmpty())
    }

    /** The polygon fixture selected, with its corners shown when [corners], and the Remove corner clicks it reports. */
    private fun showPolygonRow(corners: Boolean): MutableList<Unit> {
        val history = EditorFixtures.polygonLayer
        val document = history.document
        val removes = mutableListOf<Unit>()
        val selection = EditorFixtures.layerSelection(document, document.layers.last().id, corners = corners)
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection)) { _, _ ->
            EditorActions(layers = LayerActions(onRemoveCornerClick = { removes += Unit }))
        }
        return removes
    }

    @Test
    fun removeCornerShowsOnlyWithTheCorners() {
        showPolygonRow(corners = false)
        compose.onNodeWithContentDescription(context.getString(R.string.layer_remove_corner)).assertDoesNotExist()
    }

    @Test
    fun removeCornerWithNoCornerMarkedShowsItsReason() {
        val removes = showPolygonRow(corners = true)
        compose.onNodeWithContentDescription(context.getString(R.string.layer_remove_corner)).performClick()
        compose.waitForIdle()
        assertTrue("An unavailable Remove corner ran", removes.isEmpty())
        compose.onNodeWithText(context.getString(R.string.reason_no_corner_marked)).assertExists()
    }

    @Test
    fun aTapInsideThePolygonStillReachesTheImage() {
        val edits = showCorners(square)
        tapAt(listOf(source(Point(350f, 500f))))
        assertTrue(edits.reshapes.isEmpty())
        assertEquals(listOf("tap"), edits.others)
    }

    @Test
    fun longPressOnANudgeArrowNudgesTen() {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val nudges = mutableListOf<Point>()
        val selection = EditorFixtures.layerSelection(document, document.layers[2].id, adjustOpen = true)
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection)) { _, _ ->
            EditorActions(layers = LayerActions(onNudge = { nudges += it }))
        }
        val left = compose.onNodeWithContentDescription(context.getString(R.string.adjust_left))
        left.performTouchInput { longClick() }
        left.performClick()
        compose.waitForIdle()
        assertEquals(listOf(Point(-LayerSelection.LONG_NUDGE, 0f), Point(-1f, 0f)), nudges)
    }

    /** The middle of a line in the frames' paper coordinates, as screen dp. */
    private fun onLine(line: Pair<Float, Float>): Pair<Float, Float> {
        val source = EditorFixtures.paper(line.first, line.second)
        return image(source.x / 2 to source.y / 2)
    }

    /** A point in the frames' 358 by 478 image as screen dp. */
    private fun image(point: Pair<Float, Float>) = (IMAGE_LEFT + point.first) to (IMAGE_TOP + point.second)

    private fun dp(point: Pair<Float, Float>) = Offset(point.first * DENSITY, point.second * DENSITY)

    private companion object {
        const val DENSITY = 3f
        const val IMAGE_LEFT = 16f
        const val IMAGE_TOP = 197f

        /** Past the 400 ms long press timeout. */
        const val HOLD_MILLIS = 1000L

        /** More than a tooltip's 1.5 s on screen. */
        const val TOOLTIP_MILLIS = 5000L

        /** 8 dp of snap at the fit's half dp per source pixel. */
        const val SNAP_REACH = 16f

        /** Stroke 3 from x 16 to 128 at y 124 to 136 on the receipt. */
        val STROKE_3 = 72f to 132.5f

        /** The middle of the smart fill region of [EditorFixtures.fourLayers]. */
        val REGION = 82f to 231f
    }
}
