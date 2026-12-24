package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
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
 * With the ruler on, the Select and pointer rows on a 360 dp phone keep the snap switch and the ruler button inside the
 * right margin. The pointer hint and the group row fit left of them. The Select shapes and the current layer's row scroll
 * under the two pinned buttons instead, so their last control is reachable. [EditorPanelTest] has the brush row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class OptionsRowFitTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theSelectShapesScrollUnderThePinnedButton() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerOn, tool = EditorTool.Select))
        assertReachable(shapes().onLast())
    }

    @Test
    fun aPickedShapeScrollsIntoView() = pickedShapesShowWhole()

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianAPickedShapeScrollsIntoView() = pickedShapesShowWhole()

    @Test
    fun theRowOpensWithThePickedShapeInView() {
        val selection = SelectionState(shape = SelectionShape.Polygon)
        show(EditorFixtures.ready(EditorFixtures.empty, tool = EditorTool.Select, selection = selection))
        assertWhole(shapes().onLast())
    }

    @Test
    fun theSelectButtonsStand4DpApart() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerOn, tool = EditorTool.Select))
        assert4DpApart(R.string.style_title, R.string.settings_snap_to_layers, R.string.ruler_actions)
    }

    @Test
    fun theBrushButtonsStand4DpApart() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerOn, tool = EditorTool.Brush))
        assert4DpApart(R.string.style_title, R.string.ruler_actions)
    }

    @Test
    fun thePointerHintFits() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers, ruler = RulerOn, tool = EditorTool.Pointer))
        assertFits(listOf(node(text(R.string.editor_pointer_hint))))
    }

    @Test
    fun theSelectedLayerRowScrollsUnderThePinnedButtons() {
        val document = EditorFixtures.fiveLayers.document
        show(
            EditorFixtures.ready(
                EditorFixtures.fiveLayers,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = EditorFixtures.layerSelection(document, document.layers.last().id),
            ),
        )
        assertReachable(compose.onNodeWithContentDescription(text(R.string.layer_delete)))
    }

    @Test
    fun onlyAShapesRowHasChangeStyle() {
        val document = EditorFixtures.fourLayers.document
        var layer by mutableStateOf(document.layers.last())
        var clicks = 0
        show(
            {
                EditorFixtures.ready(
                    EditorFixtures.fourLayers,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(document, layer.id),
                )
            },
            EditorActions(layers = LayerActions(onStyleClick = { clicks++ })),
        )
        val button = compose.onNodeWithContentDescription(text(R.string.layer_change_style))
        button.performClick()
        compose.runOnIdle { assertEquals(1, clicks) }

        layer = document.layers.first()
        button.assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianTheSelectShapesScroll() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerOn, tool = EditorTool.Select))
        assertReachable(shapes().onLast())
    }

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianThePointerHintFits() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers, ruler = RulerOn, tool = EditorTool.Pointer))
        assertFits(listOf(node(text(R.string.editor_pointer_hint))))
    }

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianTheSelectedLayerRowScrolls() {
        val document = EditorFixtures.fiveLayers.document
        show(
            EditorFixtures.ready(
                EditorFixtures.fiveLayers,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = EditorFixtures.layerSelection(document, document.layers.last().id),
            ),
        )
        assertReachable(compose.onNodeWithContentDescription(text(R.string.layer_delete)))
    }

    @Test
    fun theGroupRowFits() {
        val layers = EditorFixtures.fourLines.document.layers
        show(
            EditorFixtures.ready(
                EditorFixtures.fourLines,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = SelectionState(group = layers.map { it.id }),
            ),
        )
        assertFits(listOf(compose.onNodeWithContentDescription(text(R.string.group_delete)).fetchSemanticsNode()))
    }

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianTheGroupRowFits() {
        val layers = EditorFixtures.fourLines.document.layers
        show(
            EditorFixtures.ready(
                EditorFixtures.fourLines,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = SelectionState(group = layers.map { it.id }),
            ),
        )
        assertFits(listOf(compose.onNodeWithContentDescription(text(R.string.group_delete)).fetchSemanticsNode()))
    }

    /** Both layer tools show it with the ruler off too, since they are the ones that snap. */
    @Test
    fun theSnapSwitchStandsInTheLayerToolsRows() {
        var state by mutableStateOf(EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Select).copy(snapToLayers = true))
        show(
            { state },
            EditorActions(
                selection =
                    SelectionActions(onSnapToLayersClick = {
                        state =
                            state.copy(snapToLayers = !state.snapToLayers)
                    }),
            ),
        )
        snapSwitch().assertIsOn().performClick().assertIsOff()
        state = state.copy(tool = EditorTool.Pointer)
        snapSwitch().assertIsOff().performClick().assertIsOn()
        state = state.copy(tool = EditorTool.Brush)
        snapSwitch().assertDoesNotExist()
        state = state.copy(tool = EditorTool.Hand)
        snapSwitch().assertDoesNotExist()
    }

    private fun show(state: EditorUiState.Ready) = show({ state }, EditorActions())

    private fun show(
        state: () -> EditorUiState.Ready,
        actions: EditorActions,
    ) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state(),
                    images = remember { EditorFixtures.images(state().document) },
                    comparing = false,
                    viewState = remember { CanvasViewState() },
                    actions = actions,
                )
            }
        }
        compose.waitForIdle()
    }

    /** The ruler button inside the right margin and the snap switch beside it, whose bounds are returned. */
    private fun pinnedButtons(): androidx.compose.ui.geometry.Rect {
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val ruler = compose.onNodeWithContentDescription(text(R.string.ruler_actions)).fetchSemanticsNode().boundsInRoot
        val margin = px(Layout.screenMargin.value)
        assertTrue("The ruler button ends at ${ruler.right.dp} of ${width.dp}", ruler.right <= width - margin + 1f)
        assertTrue("The ruler button is ${ruler.width.dp} wide", ruler.width >= px(44f) - 1f)
        val snap = snapSwitch().fetchSemanticsNode().boundsInRoot
        assertTrue("The snap switch ends at ${snap.right.dp}, the ruler button starts at ${ruler.left.dp}", snap.right <= ruler.left)
        assertTrue("The snap switch is ${snap.width.dp} wide", snap.width >= px(44f) - 1f)
        return snap
    }

    private fun snapSwitch() = compose.onNodeWithContentDescription(text(R.string.settings_snap_to_layers))

    /** The pinned buttons are inside the margin, and [last] scrolls into view left of it. */
    private fun assertReachable(last: SemanticsNodeInteraction) {
        val pinned = pinnedButtons()
        last.performScrollTo()
        compose.waitForIdle()
        val right = last.fetchSemanticsNode().right()
        assertTrue("The last control ends at ${right.dp}, the snap switch starts at ${pinned.left.dp}", right <= pinned.left + 1f)
    }

    /** The last shape and then the first, each of which is out of view when it is tapped. */
    private fun pickedShapesShowWhole() {
        var state by mutableStateOf(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerOn, tool = EditorTool.Select))
        show(
            { state },
            EditorActions(
                selection = SelectionActions(onShapeSelect = { state = state.copy(selection = state.selection.copy(shape = it)) }),
            ),
        )
        listOf(shapes().onLast(), shapes().onFirst()).forEach { chip ->
            chip.performSemanticsAction(SemanticsActions.OnClick)
            compose.waitForIdle()
            assertWhole(chip.assertIsSelected())
        }
    }

    private fun assertWhole(chip: SemanticsNodeInteraction) {
        val node = chip.fetchSemanticsNode()
        assertEquals("The chip is cut", node.size.width.toFloat(), node.boundsInRoot.width, 1f)
    }

    private fun shapes() = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

    private fun assertFits(controls: List<SemanticsNode>) {
        assertTrue("No controls found", controls.isNotEmpty())
        val pinned = pinnedButtons()
        val left = controls.minOf { it.positionInRoot.x }
        val right = controls.maxOf { it.right() }
        val margin = px(Layout.screenMargin.value)
        val gap = px(Spacing.s8.value)
        assertTrue("The row starts at ${left.dp}", left >= margin - 1f)
        assertTrue("The row ends at ${right.dp}, the snap switch starts at ${pinned.left.dp}", right <= pinned.left - gap + 1f)
    }

    /** The buttons are 44 dp wide, so 4 dp between them puts their middles 48 dp apart. */
    private fun assert4DpApart(vararg labels: Int) {
        val middles =
            labels.map {
                compose
                    .onNodeWithContentDescription(text(it), substring = true)
                    .fetchSemanticsNode()
                    .boundsInRoot.center.x
            }
        middles.zipWithNext { a, b -> assertEquals(48f, (b - a) / compose.density.density, 0.5f) }
    }

    private fun node(text: String) = compose.onNodeWithText(text).fetchSemanticsNode()

    private fun SemanticsNode.right() = positionInRoot.x + size.width

    private fun px(dp: Float) = dp * compose.density.density

    private val Float.dp get() = "${this / compose.density.density} dp"

    private fun text(id: Int): String = context.getString(id)

    private companion object {
        val RulerOn = RulerState(isOn = true)
    }
}
