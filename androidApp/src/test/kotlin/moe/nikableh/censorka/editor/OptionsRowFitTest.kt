package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.SelectionState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * With the ruler on, every tool's options row on a 360 dp phone keeps the ruler button inside the right margin. The
 * pointer hint and the current layer's row fit left of it. [EditorPanelTest] has the brush row. The Select shapes scroll
 * under the pinned button instead, so the last one is reachable.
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
    fun thePointerHintFits() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers, ruler = RulerOn, tool = EditorTool.Pointer))
        assertFits(listOf(node(text(R.string.editor_pointer_hint))))
    }

    @Test
    fun theSelectedLayerRowFits() {
        val document = EditorFixtures.fiveLayers.document
        show(
            EditorFixtures.ready(
                EditorFixtures.fiveLayers,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = EditorFixtures.layerSelection(document, document.layers[2].id),
            ),
        )
        assertFits(listOf(compose.onNodeWithContentDescription(text(R.string.layer_delete)).fetchSemanticsNode()))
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
    fun inRussianTheSelectedLayerRowFits() {
        val document = EditorFixtures.fiveLayers.document
        show(
            EditorFixtures.ready(
                EditorFixtures.fiveLayers,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = EditorFixtures.layerSelection(document, document.layers[2].id),
            ),
        )
        assertFits(listOf(compose.onNodeWithContentDescription(text(R.string.layer_delete)).fetchSemanticsNode()))
    }

    @Test
    fun theGroupRowFits() {
        val layers = EditorFixtures.fourBars.document.layers
        show(
            EditorFixtures.ready(
                EditorFixtures.fourBars,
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
        val layers = EditorFixtures.fourBars.document.layers
        show(
            EditorFixtures.ready(
                EditorFixtures.fourBars,
                ruler = RulerOn,
                tool = EditorTool.Pointer,
                selection = SelectionState(group = layers.map { it.id }),
            ),
        )
        assertFits(listOf(compose.onNodeWithContentDescription(text(R.string.group_delete)).fetchSemanticsNode()))
    }

    private fun show(state: EditorUiState.Ready) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state,
                    images = remember { EditorFixtures.images(state.document) },
                    comparing = false,
                    viewState = remember { CanvasViewState() },
                    actions = EditorActions(),
                )
            }
        }
        compose.waitForIdle()
    }

    /** The ruler button inside the right margin, its bounds returned. */
    private fun rulerButton(): androidx.compose.ui.geometry.Rect {
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val ruler = compose.onNodeWithContentDescription(text(R.string.ruler_actions)).fetchSemanticsNode().boundsInRoot
        val margin = px(Layout.screenMargin.value)
        assertTrue("The ruler button ends at ${ruler.right.dp} of ${width.dp}", ruler.right <= width - margin + 1f)
        assertTrue("The ruler button is ${ruler.width.dp} wide", ruler.width >= px(44f) - 1f)
        return ruler
    }

    /** The ruler button is inside the margin, and [last] scrolls into view left of it. */
    private fun assertReachable(last: SemanticsNodeInteraction) {
        val ruler = rulerButton()
        last.performScrollTo()
        compose.waitForIdle()
        val right = last.fetchSemanticsNode().right()
        assertTrue("The last control ends at ${right.dp}, the ruler button starts at ${ruler.left.dp}", right <= ruler.left + 1f)
    }

    private fun shapes() = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

    private fun assertFits(controls: List<SemanticsNode>) {
        assertTrue("No controls found", controls.isNotEmpty())
        val ruler = rulerButton()
        val left = controls.minOf { it.positionInRoot.x }
        val right = controls.maxOf { it.right() }
        val margin = px(Layout.screenMargin.value)
        val gap = px(Spacing.s8.value)
        assertTrue("The row starts at ${left.dp}", left >= margin - 1f)
        assertTrue("The row ends at ${right.dp}, the ruler button starts at ${ruler.left.dp}", right <= ruler.left - gap + 1f)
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
