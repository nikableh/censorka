package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.HIT_SLOP_DP
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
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

/**
 * The Select and Pointer tools against a stand-in for the ViewModel that keeps the state the way it does: a drawn
 * selection, Fill, a tap on a layer, a drag of the selected layer, the brush and Select leaving layers alone and a long
 * press on a nudge arrow.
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
        actions: (get: () -> EditorUiState.Ready, set: (EditorUiState.Ready) -> Unit) -> EditorActions,
    ) {
        var state by mutableStateOf(initial)
        val editorActions = actions({ state }, { state = it })
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                // The frames' status bar, so the image sits where the screenshot tests and frames put it
                Column {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    EditorScreen(state = state, images = null, comparing = false, viewState = viewState, actions = editorActions)
                }
            }
        }
    }

    @Test
    fun drawnSelectionFillsOneLayer() {
        val drawn = mutableListOf<RegionPrimitive>()
        var fills = 0
        show(EditorFixtures.ready(EditorFixtures.empty, tool = EditorTool.Select)) { get, set ->
            EditorActions(
                selection =
                    SelectionActions(
                        onSelectionDraw = { primitive ->
                            drawn += primitive
                            val selection = get().selection
                            set(
                                get().copy(
                                    selection =
                                        selection.copy(
                                            parts = listOf(RegionPart(CombineOp.Add, primitive)),
                                            fill = Availability.Available,
                                        ),
                                ),
                            )
                        },
                        onFillClick = {
                            fills++
                            set(get().copy(selection = SelectionState()))
                        },
                    ),
            )
        }
        compose.onRoot().performTouchInput {
            down(0, dp(image(60f to 200f)))
            repeat(10) { moveBy(0, Offset(30f, 20f)) }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(1, drawn.size)
        val rectangle = drawn.single() as RegionPrimitive.Rectangle
        // 300 by 200 px at xxhdpi is 100 by 67 dp, 200 by 133 source pixels at the fit's half dp per pixel
        assertEquals(200f, rectangle.width, 2f)
        assertEquals(133f, rectangle.height, 2f)
        compose.onNodeWithText(context.getString(R.string.selection_fill)).performClick()
        compose.waitForIdle()
        assertEquals(1, fills)
    }

    @Test
    fun aLiveSelectionHidesTheShapesUntilItIsDropped() {
        val rectangle = context.getString(R.string.shape_rectangle).capitalized()
        val deselect = context.getString(R.string.selection_deselect)
        var deselects = 0
        show(EditorFixtures.ready(EditorFixtures.empty, tool = EditorTool.Select)) { get, set ->
            EditorActions(
                selection =
                    SelectionActions(
                        onSelectionDraw = { primitive ->
                            val parts = listOf(RegionPart(CombineOp.Add, primitive))
                            set(get().copy(selection = get().selection.copy(parts = parts, fill = Availability.Available)))
                        },
                        onDeselectClick = {
                            deselects++
                            set(get().copy(selection = SelectionState()))
                        },
                    ),
            )
        }
        compose.onNodeWithContentDescription(rectangle).assertExists()
        compose.onNodeWithContentDescription(deselect).assertDoesNotExist()
        compose.onRoot().performTouchInput {
            down(0, dp(image(60f to 200f)))
            repeat(10) { moveBy(0, Offset(30f, 20f)) }
            up(0)
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(rectangle).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.selection_fill)).assertExists()
        compose.onNodeWithContentDescription(deselect).performClick()
        compose.waitForIdle()
        assertEquals(1, deselects)
        compose.onNodeWithContentDescription(rectangle).assertExists()
    }

    @Test
    fun tapWithThePointerReachesTheLayerUnderIt() {
        val history = EditorFixtures.fiveLayers
        val taps = mutableListOf<Pair<Point, Float>>()
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer)) { _, _ ->
            EditorActions(selection = SelectionActions(onImageTap = { point, scale -> taps += point to scale }))
        }
        compose.onRoot().performTouchInput { click(dp(onBar(STROKE_3))) }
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
            down(0, dp(onBar(STROKE_3)))
            repeat(10) { moveBy(0, Offset(0f, 15f)) }
            assertTrue(changes.isEmpty())
            up(0)
        }
        compose.waitForIdle()
        val (layer, shape) = changes.single()
        assertEquals(id, layer)
        val before = (document.layer(id)!!.shape as LayerShape.Stroke).points.first()
        val after = (shape as LayerShape.Stroke).points.first()
        // 150 px down at xxhdpi is 50 dp, 100 source pixels, give or take a snap to the bars around it
        assertEquals(100f, after.distanceTo(before), SNAP_REACH)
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
        show(EditorFixtures.ready(history, tool = tool, selection = selection)) { _, _ ->
            EditorActions(
                onStrokeDrawn = { _, _ -> edits += "stroke" },
                selection =
                    SelectionActions(
                        onSelectionDraw = { edits += "selection" },
                        onLayerChange = { _, _ -> edits += "layer" },
                    ),
            )
        }
        compose.onRoot().performTouchInput {
            down(0, dp(onBar(STROKE_3)))
            repeat(10) { moveBy(0, Offset(15f, 15f)) }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(listOf(if (tool == EditorTool.Brush) "stroke" else "selection"), edits)
        edits.clear()

        holdThenDrag(onBar(STROKE_3), step = Offset(15f, 15f))
        assertEquals(listOf(if (tool == EditorTool.Brush) "stroke" else "selection"), edits)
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
                        onSelectionDraw = { edits += "selection" },
                        onLayerChange = { _, _ -> edits += "layer" },
                        onImageTap = { _, _ -> edits += "tap" },
                    ),
            )
        }
        val text = context.getString(R.string.reason_layer_locked)
        compose.onRoot().performTouchInput { click(dp(onBar(STROKE_3))) }
        compose.waitForIdle()
        compose.onNodeWithText(text).assertDoesNotExist()
        assertEquals(listOf("tap"), edits)
        edits.clear()

        repeat(2) {
            compose.onRoot().performTouchInput {
                down(0, dp(onBar(STROKE_3)))
                repeat(10) { moveBy(0, Offset(15f, 15f)) }
                up(0)
            }
            compose.waitUntil(TOOLTIP_MILLIS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(TOOLTIP_MILLIS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
        }
        assertTrue(edits.isEmpty())
    }

    @Test
    fun holdingBeforeDraggingTheSelectedLayerStillMovesIt() {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val id = document.layers[2].id
        val changes = mutableListOf<LayerId>()
        show(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = EditorFixtures.layerSelection(document, id))) { _, _ ->
            EditorActions(selection = SelectionActions(onLayerChange = { layer, _ -> changes += layer }))
        }
        holdThenDrag(onBar(STROKE_3))
        assertEquals(listOf(id), changes)
    }

    @Test
    fun holdingBeforeDraggingTheLiveSelectionStillMovesIt() {
        val history = EditorFixtures.fiveLayers
        val centre = EditorFixtures.paper(STROKE_3.first, STROKE_3.second)
        val parts = listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(centre, 120f, 60f, 0f)))
        val changes = mutableListOf<List<RegionPart>>()
        show(EditorFixtures.ready(history, tool = EditorTool.Select, selection = SelectionState(parts = parts))) { _, _ ->
            EditorActions(selection = SelectionActions(onSelectionChange = { changes += it }))
        }
        holdThenDrag(onBar(STROKE_3))
        assertEquals(1, changes.size)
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

    /** The middle of a bar in the frames' paper coordinates, as screen dp. */
    private fun onBar(bar: Pair<Float, Float>): Pair<Float, Float> {
        val source = EditorFixtures.paper(bar.first, bar.second)
        return image(source.x / 2 to source.y / 2)
    }

    /** A point in the frames' 358 by 478 image as screen dp. */
    private fun image(point: Pair<Float, Float>) = (IMAGE_LEFT + point.first) to (IMAGE_TOP + point.second)

    private fun dp(point: Pair<Float, Float>) = Offset(point.first * DENSITY, point.second * DENSITY)

    private companion object {
        const val DENSITY = 3f
        const val IMAGE_LEFT = 16f
        const val IMAGE_TOP = 181f

        /** Past the 400 ms long press timeout. */
        const val HOLD_MILLIS = 1000L

        /** More than a tooltip's 1.5 s on screen. */
        const val TOOLTIP_MILLIS = 5000L

        /** 8 dp of snap at the fit's half dp per source pixel. */
        const val SNAP_REACH = 16f

        /** Stroke 3, the bar from x 16 to 128 at y 124 to 136 on the receipt. */
        val STROKE_3 = 72f to 132.5f
    }
}
