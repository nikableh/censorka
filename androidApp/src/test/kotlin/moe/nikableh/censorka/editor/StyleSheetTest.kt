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
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.geometry.strokeWidthScale
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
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
    private val newLayers = StyleSheetState(StyleTarget.NewLayers, RedactionStyle.Solid())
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
