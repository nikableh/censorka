package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * All seven buttons fit a phone, evenly spread. In a narrower window the tools keep their size and scroll, the style
 * button stays in place, and a picked tool scrolls into view. On its side a phone does the same upwards.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ToolbarScrollTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var tool by mutableStateOf(EditorTool.Brush)
    private var erasing by mutableStateOf(false)
    private var styleName = ""

    @Test
    fun everyButtonFitsA390DpPhone() = fits(margin = 16f)

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun everyButtonFitsA360DpPhone() = fits(margin = 6f)

    @Test
    @Config(qualifiers = "w320dp-h740dp-xxhdpi")
    fun theToolsScrollInANarrowerWindow() {
        show()
        val style = bounds(styleLabel())
        assertEquals(root().width - 6f, style.right, 0.5f)
        assertTrue(bounds(text(R.string.editor_crop)).right > style.left)
        compose.onNodeWithContentDescription(text(R.string.editor_crop)).performScrollTo()
        assertWhole(R.string.editor_crop)
        assertTrue(bounds(text(R.string.editor_crop)).right <= style.left)
        assertEquals("The style button moved", style, bounds(styleLabel()))
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun theBarScrollsOnAPhoneOnItsSide() {
        show(WindowLayout.Wide)
        val style = bounds(styleLabel())
        assertEquals(Size(64f, 64f), style.size)
        assertTrue("The style button ends at ${style.bottom} of ${root().height}", style.bottom <= root().height)

        compose.onNodeWithContentDescription(text(R.string.editor_crop)).performScrollTo()
        assertWhole(R.string.editor_crop)
        assertEquals(style, bounds(styleLabel()))
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    fun theWholeBarFitsATablet() {
        show(WindowLayout.Wide)
        ITEMS.forEach(::assertWhole)
        val length = bounds(styleLabel()).bottom - bounds(text(ITEMS.first())).top + 8
        assertEquals(SideToolbarLength.value, length, 0.5f)
    }

    // Narrow enough that a picked tool can be out of view, as in split screen
    @Test
    @Config(qualifiers = "w260dp-h740dp-xxhdpi")
    fun aPickedToolScrollsIntoView() {
        show()
        compose.onNodeWithContentDescription(text(R.string.editor_crop)).performScrollTo()
        compose.runOnIdle { tool = EditorTool.Hand }
        compose.waitForIdle()
        assertWhole(R.string.editor_tool_hand)

        compose.runOnIdle { tool = EditorTool.Pointer }
        compose.waitForIdle()
        assertWhole(R.string.editor_tool_pointer)
    }

    @Test
    fun aTapPicksTheHand() {
        show()
        compose.onNodeWithContentDescription(text(R.string.editor_tool_hand)).performClick()
        compose.runOnIdle { assertEquals(EditorTool.Hand, tool) }
    }

    @Test
    fun theBrushShowsAsTheEraserAndATapReachesIt() {
        erasing = true
        show()
        compose.onNodeWithContentDescription(text(R.string.editor_tool_brush)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.editor_tool_eraser)).assertIsSelected().performClick()
        compose.onNodeWithContentDescription(text(R.string.editor_tool_eraser)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.editor_tool_brush)).assertIsSelected()
    }

    private fun fits(margin: Float) {
        show()
        val items = ITEMS.map { bounds(text(it)) } + bounds(styleLabel())
        items.forEach {
            assertEquals(48f, it.width, 0.1f)
            assertEquals(48f, it.height, 0.1f)
        }
        assertEquals(margin, items.first().left, 0.5f)
        assertEquals(root().width - margin, items.last().right, 0.5f)
        val gaps = items.zipWithNext { a, b -> b.left - a.right }
        gaps.forEach { assertEquals(gaps.first(), it, 0.7f) }
        assertTrue("The gaps are $gaps", gaps.first() >= 1.5f)
        ITEMS.forEach(::assertWhole)
    }

    private fun show(layout: WindowLayout = WindowLayout.Phone) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val state = EditorFixtures.ready(EditorFixtures.fourLayers, tool = tool, erasing = erasing)
                styleName = state.newLayerStyle.text()
                EditorScreen(
                    state = state,
                    images = remember { EditorFixtures.images(state.document) },
                    comparing = false,
                    viewState = remember { CanvasViewState() },
                    actions =
                        EditorActions(onToolSelect = {
                            if (it == tool) erasing = !erasing else tool = it
                        }),
                    layout = layout,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun assertWhole(label: Int) {
        val node = compose.onNodeWithContentDescription(text(label)).fetchSemanticsNode()
        assertEquals("${text(label)} is cut", node.size.toSize(), node.boundsInRoot.size)
    }

    /** In dp, and not cut by the bar's edge as `boundsInRoot` is. */
    private fun bounds(label: String): Rect {
        val node = compose.onNodeWithContentDescription(label).fetchSemanticsNode()
        val density = compose.density.density
        return Rect(node.positionInRoot / density, node.size.toSize() / density)
    }

    private fun root() =
        compose
            .onRoot()
            .fetchSemanticsNode()
            .size
            .toSize() / compose.density.density

    private fun styleLabel() = context.getString(R.string.editor_style_button, styleName)

    private fun text(id: Int): String = context.getString(id)

    private companion object {
        val ITEMS =
            listOf(
                R.string.editor_tool_hand,
                R.string.editor_tool_brush,
                R.string.editor_tool_select,
                R.string.editor_tool_pointer,
                R.string.editor_ruler,
                R.string.editor_crop,
            )
    }
}
