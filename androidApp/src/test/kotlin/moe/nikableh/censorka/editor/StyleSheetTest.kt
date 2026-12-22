package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.StyleSheetState
import moe.nikableh.censorka.ui.editor.StyleTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The four styles stay under the finger while the controls of each one come and go. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class StyleSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val newLayers = EditorFixtures.newLayersSheet(RedactionStyle.Solid())

    @Test
    fun newLayerStylesStayInPlace() = assertStylesStay(newLayers)

    @Test
    fun panelStylesStayInPlace() = assertStylesStay(newLayers, inPanel = true)

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun stylesStayInPlaceInAShortWindow() = assertStylesStay(newLayers)

    @Test
    fun theBrushSizeIsInTheSheetOfSettingsAlone() {
        var onSizeChange by mutableStateOf<((Float) -> Unit)?>(null)
        val caps = mutableListOf<EndCaps>()
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StyleSheet(
                    state = newLayers,
                    recentColours = emptyList(),
                    showHint = false,
                    actions = StyleSheetActions(onBrushSizeChange = onSizeChange, onBrushCapsSelect = { caps += it }),
                )
            }
        }
        compose.onNodeWithText(string(R.string.brush_size)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.brush_caps_flat)).performClick()
        assertEquals(listOf(EndCaps.Flat), caps)

        onSizeChange = {}
        compose.onNodeWithText(string(R.string.brush_size)).assertExists()
        compose.onNodeWithText(string(R.string.brush_size_of_image, 5)).assertExists()
    }

    @Test
    fun theStrengthPickerIsLeftOutOfSettingsAndSaysWhyItIsUnavailable() {
        var actions by mutableStateOf(StyleSheetActions(onStrengthPickClick = null))
        var clicks = 0
        var pick by mutableStateOf<Availability>(Availability.Unavailable(UnavailableReason.NoStrengthOnImage))
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StyleSheet(
                    state = StyleSheetState(RedactionStyle.Blur(), Brush(), StyleTarget.Brush, pick),
                    recentColours = emptyList(),
                    showHint = false,
                    actions = actions,
                )
            }
        }
        val button = compose.onNodeWithContentDescription(string(R.string.strength_pick))
        button.assertDoesNotExist()

        actions = StyleSheetActions(onStrengthPickClick = { clicks++ })
        button.performClick()
        compose.onNodeWithText(string(R.string.reason_no_strength_on_image)).assertExists()
        assertEquals(0, clicks)

        pick = Availability.Available
        button.performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun theBrushHasTheStyleAndTheCaps() {
        show(StyleTarget.Brush)
        assertSheet(R.string.editor_tool_brush, style = true, brush = true)
    }

    @Test
    fun theEraserHasTheCapsAlone() {
        show(StyleTarget.Eraser)
        assertSheet(R.string.editor_tool_eraser, style = false, brush = true)
    }

    @Test
    fun shapesHaveTheStyleAlone() {
        show(StyleTarget.Shapes)
        assertSheet(R.string.style_title, style = true, brush = false)
    }

    private fun show(target: StyleTarget) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StyleSheet(
                    state = newLayers.copy(target = target),
                    recentColours = emptyList(),
                    showHint = true,
                    actions = StyleSheetActions(),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun assertSheet(
        title: Int,
        style: Boolean,
        brush: Boolean,
    ) {
        compose.onNodeWithText(string(title)).assertExists()
        listOf(
            R.string.style_name_solid to style,
            R.string.style_colour to style,
            R.string.brush_caps to brush,
        ).forEach { (label, shows) ->
            val node = compose.onNodeWithText(string(label))
            if (shows) node.assertExists() else node.assertDoesNotExist()
        }
    }

    private fun string(
        id: Int,
        vararg args: Any,
    ): String = ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

    private fun assertStylesStay(
        start: StyleSheetState,
        inPanel: Boolean = false,
    ) {
        var state by mutableStateOf(start)
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StyleSheet(
                    state = state,
                    recentColours = emptyList(),
                    showHint = true,
                    actions = StyleSheetActions(onKindSelect = { state = state.copy(style = it.style()) }),
                    inPanel = inPanel,
                )
            }
        }
        compose.waitForIdle()
        val before = StyleKind.entries.map(::boundsOf)
        assertTrue(before.all { it.height > 0f })
        listOf(StyleKind.Blur, StyleKind.SmartFill, StyleKind.Pixelate, StyleKind.Solid).forEach { kind ->
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText(title(kind)).performClick()
            repeat(FRAMES) {
                compose.mainClock.advanceTimeByFrame()
                assertEquals("$kind, frame $it", before, StyleKind.entries.map(::boundsOf))
            }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertEquals(kind, state.style.kind)
        }
    }

    private fun boundsOf(kind: StyleKind): Rect = compose.onNodeWithText(title(kind)).fetchSemanticsNode().boundsInRoot

    private fun title(kind: StyleKind): String =
        ApplicationProvider.getApplicationContext<Context>().getString(
            when (kind) {
                StyleKind.Solid -> R.string.style_name_solid
                StyleKind.Blur -> R.string.style_name_blur
                StyleKind.Pixelate -> R.string.style_name_pixelate
                StyleKind.SmartFill -> R.string.style_name_smart_fill
            },
        )

    private fun StyleKind.style(): RedactionStyle =
        when (this) {
            StyleKind.Solid -> RedactionStyle.Solid()
            StyleKind.Blur -> RedactionStyle.Blur(strength = 0.6f)
            StyleKind.Pixelate -> RedactionStyle.Pixelate(strength = 0.6f)
            StyleKind.SmartFill -> RedactionStyle.SmartFill
        }

    private companion object {
        /** About half a second, longer than the sheet takes to settle. */
        const val FRAMES = 30
    }
}
