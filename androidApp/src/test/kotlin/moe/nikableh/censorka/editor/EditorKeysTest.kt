package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.withKeysDown
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.SelectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-mdpi")
class EditorKeysTest {
    @get:Rule
    val compose = createComposeRule()

    private val viewState = CanvasViewState()
    private val done = mutableListOf<String>()

    private fun show(state: EditorUiState.Ready) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state,
                    images = null,
                    comparing = false,
                    viewState = viewState,
                    actions =
                        EditorActions(
                            onUndoClick = { done += "undo" },
                            onCompareChange = { done += "compare $it" },
                            onRedoClick = { done += "redo" },
                            onBrushStep = { larger -> done += if (larger) "wider" else "narrower" },
                            ruler = RulerActions(onToggle = { done += "ruler" }),
                            layers =
                                LayerActions(
                                    onNudge = { done += "nudge ${it.x} ${it.y}" },
                                    onDeleteClick = { done += "delete ${it.value}" },
                                    onGroupDeleteClick = { done += "delete group" },
                                ),
                        ),
                    layout = WindowLayout.Wide,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun keysDoWhatTheButtonsDo() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers))
        compose.onRoot().performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) }
            withKeysDown(listOf(Key.CtrlLeft, Key.ShiftLeft)) { pressKey(Key.Z) }
            pressKey(Key.R)
            pressKey(Key.LeftBracket)
            pressKey(Key.RightBracket)
            // Nothing is selected, so there is nothing to move
            pressKey(Key.DirectionLeft)
            pressKey(Key.Delete)
        }
        assertEquals(listOf("undo", "redo", "ruler", "narrower", "wider"), done)
    }

    private fun showSelected(selection: SelectionState) =
        show(EditorFixtures.ready(EditorFixtures.fiveLayers, tool = EditorTool.Pointer, selection = selection))

    @Test
    fun deleteTakesTheSelectedLayer() {
        val document = EditorFixtures.fiveLayers.document
        showSelected(EditorFixtures.layerSelection(document, document.layers[2].id))
        compose.onRoot().performKeyInput { pressKey(Key.Delete) }
        assertEquals(listOf("delete ${document.layers[2].id.value}"), done)
    }

    @Test
    fun deleteOnALockedLayerShowsWhyNot() {
        val document = EditorFixtures.fiveLayers.document
        showSelected(EditorFixtures.layerSelection(document, document.layers[0].id))
        compose.onRoot().performKeyInput { pressKey(Key.Delete) }
        compose.waitForIdle()
        assertTrue(done.isEmpty())
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        compose.onNodeWithText(resources.getString(R.string.reason_layer_locked)).assertExists()
    }

    @Test
    fun arrowsAndDeleteReachAGroup() {
        showSelected(
            SelectionState(
                group =
                    EditorFixtures.fiveLayers.document.layers
                        .drop(2)
                        .map { it.id },
            ),
        )
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        compose.onNodeWithText(resources.getQuantityString(R.plurals.layers_selected, 3, 3)).assertExists()
        compose.onRoot().performKeyInput {
            pressKey(Key.DirectionLeft)
            pressKey(Key.Delete)
        }
        assertEquals(listOf("nudge -1.0 0.0", "delete group"), done)
    }

    @Test
    fun spaceDoesNothingWithTheBrush() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers))
        compose.onRoot().performKeyInput { pressKey(Key.Spacebar) }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun spaceHoldsToCompareWithTheHand() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Hand))
        compose.onRoot().performKeyInput {
            keyDown(Key.Spacebar)
            keyUp(Key.Spacebar)
        }
        compose.waitForIdle()
        assertEquals(listOf("compare true", "compare false"), done)
    }

    @Test
    fun keysWaitForADialog() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers, dialog = EditorDialog.RulerAngle("0", Availability.Available)))
        compose
            .onAllNodes(
                androidx.compose.ui.test
                    .isRoot(),
            )[0]
            .performKeyInput { pressKey(Key.R) }
        assertTrue(done.isEmpty())
    }

    @Test
    fun theWheelZoomsAboutThePointer() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        val at = Offset(300f, 300f)
        compose.onRoot().performMouseInput {
            moveTo(at)
            scroll(-4f)
        }
        compose.waitForIdle()
        assertEquals(2f, viewState.zoom, 0.01f)
        compose.onRoot().performMouseInput { scroll(4f) }
        compose.waitForIdle()
        assertEquals(1f, viewState.zoom, 0.01f)
        assertEquals(0f, viewState.pan.getDistance(), 0.1f)
    }

    @Test
    fun drawingLeavesTheKeysWorking() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        compose.onRoot().performTouchInput {
            down(Offset(400f, 400f))
            moveTo(Offset(500f, 420f))
            up()
        }
        compose.onRoot().performKeyInput { pressKey(Key.RightBracket) }
        assertEquals(listOf("wider"), done)
    }

    @Test
    fun aMouseOverAnUnavailableControlShowsItsReason() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        val reason = resources.getString(R.string.reason_nothing_to_redo)
        compose.onNodeWithText(reason).assertDoesNotExist()
        compose.onNodeWithContentDescription(resources.getString(R.string.editor_redo)).performMouseInput { moveTo(center) }
        compose.waitForIdle()
        compose.onNodeWithText(reason).assertExists()
    }
}
