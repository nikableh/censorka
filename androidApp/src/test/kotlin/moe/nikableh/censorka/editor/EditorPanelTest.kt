package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.SelectionState
import moe.nikableh.censorka.ui.editor.TransformMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The docked panel of a phone: where its rows stand as it changes height, and the brush's size slider in it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var state by mutableStateOf<EditorUiState.Ready?>(null)
    private val sizes = mutableListOf<Float>()
    private var releases = 0
    private var sizeClicks = 0

    @Test
    fun theToolsStayInPlaceWhateverThePanelHolds() {
        show(EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Hand))
        val hand = bounds(R.string.editor_tool_hand)
        val document = EditorFixtures.fiveLayers.document
        val layer = EditorFixtures.layerSelection(document, document.layers[2].id, transform = TransformMenu())
        listOf(
            EditorFixtures.ready(EditorFixtures.empty),
            EditorFixtures.ready(EditorFixtures.empty, ruler = RulerState(isOn = true, matchingAngle = true)),
            EditorFixtures.ready(EditorFixtures.fourLines, tool = EditorTool.Pointer, selection = SelectionState(group = fourBarIds)),
            EditorFixtures.ready(EditorFixtures.fiveLayers, tool = EditorTool.Pointer, selection = layer),
        ).forEach { next ->
            compose.runOnIdle { state = next }
            compose.waitForIdle()
            assertEquals(hand, bounds(R.string.editor_tool_hand))
        }
        // 8 dp from the options row's 44 dp controls to the tools
        val transform = bounds(R.string.layer_transform)
        assertEquals(8f, hand.top - transform.bottom, 0.5f)
        assertTrue(bounds(R.string.transform_left).bottom < transform.top)
    }

    @Test
    fun theBrushRowHasTheSizeItsSliderAndTheStyle() = assertBrushRow(R.string.brush_size)

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun theRowFitsANarrowPhoneWithTheRuler() = assertBrushRow(R.string.brush_size, RulerState(isOn = true))

    @Test
    fun aHeldSliderShowsTheMarkAndKeepsItsSizeOnceLetGo() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        val slider = compose.onNode(slider())
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertDoesNotExist()
        slider.performTouchInput { down(center) }
        compose.waitForIdle()
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertIsDisplayed()
        slider.performTouchInput { moveBy(Offset(width / 4f, 0f)) }
        compose.waitForIdle()
        assertTrue(sizes.isNotEmpty())
        assertEquals(0, releases)
        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, releases)
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertDoesNotExist()
        // Whole image pixels, which the size beside the slider shows
        val pixels = sizes.map { it * 716 / 100 }
        pixels.forEach { assertEquals(it, Math.round(it).toFloat(), 0.01f) }
    }

    @Test
    fun aSliderThatLeavesWhileHeldKeepsItsSize() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        compose.onNode(slider()).performTouchInput { down(center) }
        compose.waitForIdle()
        compose.runOnIdle { state = EditorFixtures.ready(EditorFixtures.empty, tool = EditorTool.Hand) }
        compose.waitForIdle()
        assertTrue(releases > 0)
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertDoesNotExist()
    }

    private fun assertBrushRow(
        name: Int,
        ruler: RulerState = RulerState(),
    ) {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = ruler))
        val value = context.getString(R.string.editor_pixels, 36)
        val number = compose.onNodeWithContentDescription("${context.getString(name)}, $value")
        val style = bounds(R.string.style_title)
        val slider = compose.onNode(slider()).fetchSemanticsNode()
        val left = number.fetchSemanticsNode().positionInRoot.x / compose.density.density
        assertEquals(Layout.screenMargin.value, left, 0.5f)
        assertTrue("The slider is ${slider.size.width / compose.density.density} dp", slider.size.width / compose.density.density >= 120f)
        val last = if (ruler.isOn) bounds(R.string.ruler_actions) else style
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width / compose.density.density
        assertTrue("The row ends at ${last.right} of $width", last.right <= width - Layout.screenMargin.value + 0.5f)
        number.performClick()
        assertEquals(1, sizeClicks)
    }

    private fun slider() = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and sliderRange

    private val sliderRange =
        SemanticsMatcher("a slider from 0 to 1") {
            it.config.getOrElse(SemanticsProperties.ProgressBarRangeInfo) { ProgressBarRangeInfo.Indeterminate }.range == 0f..1f &&
                it.config.contains(SemanticsProperties.StateDescription)
        }

    private val fourBarIds =
        EditorFixtures.fourLines.document.layers
            .map { it.id }

    private fun show(first: EditorUiState.Ready) {
        state = first
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val shown = state ?: return@CensorkaTheme
                EditorScreen(
                    state = shown,
                    images = remember(shown.document) { EditorFixtures.images(shown.document) },
                    comparing = false,
                    viewState = remember { CanvasViewState() },
                    actions =
                        EditorActions(
                            brush =
                                BrushOptionsActions(
                                    onSizeChange = { sizes += it },
                                    onSizeRelease = { releases++ },
                                    onSizeClick = { sizeClicks++ },
                                ),
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    /** In dp. */
    private fun bounds(label: Int): Rect {
        val node =
            compose
                .onNodeWithContentDescription(
                    context.getString(label),
                    substring = label == R.string.style_title,
                ).fetchSemanticsNode()
        val density = compose.density.density
        val size: Size = node.size.toSize() / density
        return Rect(node.positionInRoot / density, size)
    }
}
