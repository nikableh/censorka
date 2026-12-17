package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.geometry.strokeWidthScale
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.BrushControls
import moe.nikableh.censorka.ui.editor.StrokeWidth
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

    private val layer = EditorFixtures.fourLayers.document.layers[0]
    private val newLayers = EditorFixtures.newLayersSheet(RedactionStyle.Solid())
    private val stroke =
        StyleSheetState(
            StyleTarget.Layer(layer.id, layer.ref),
            RedactionStyle.Solid(),
            strokeWidth = StrokeWidth(24f, strokeWidthScale(EditorFixtures.fourLayers.document.imageSize)),
        )

    @Test
    fun newLayerStylesStayInPlace() = assertStylesStay(newLayers)

    @Test
    fun layerStylesStayInPlace() = assertStylesStay(stroke)

    @Test
    fun panelStylesStayInPlace() = assertStylesStay(newLayers, inPanel = true)

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun stylesStayInPlaceInAShortWindow() = assertStylesStay(newLayers)

    @Test
    fun theBrushSizeReadsInImagePixelsInTheEditorAndAsAShareInSettings() {
        var state by mutableStateOf(newLayers)
        val caps = mutableListOf<EndCaps>()
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StyleSheet(
                    state = state,
                    recentColours = emptyList(),
                    showHint = false,
                    actions = StyleSheetActions(onBrushCapsSelect = { caps += it }),
                )
            }
        }
        // 5% of the fixture's 716 px shorter side
        compose.onNodeWithText(string(R.string.editor_pixels, 36)).assertExists()
        compose.onNodeWithText(string(R.string.brush_caps_flat)).performClick()
        assertEquals(listOf(EndCaps.Flat), caps)

        state = StyleSheetState(StyleTarget.NewLayers, RedactionStyle.Solid(), brush = BrushControls(Brush()))
        compose.onNodeWithText(string(R.string.brush_size_of_image, 5)).assertExists()
        compose.onNodeWithText(string(R.string.editor_pixels, 36)).assertDoesNotExist()
    }

    @Test
    fun aLayersSheetHasNoBrush() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StyleSheet(state = stroke, recentColours = emptyList(), showHint = false, actions = StyleSheetActions())
            }
        }
        compose.onNodeWithText(string(R.string.brush_size)).assertDoesNotExist()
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
