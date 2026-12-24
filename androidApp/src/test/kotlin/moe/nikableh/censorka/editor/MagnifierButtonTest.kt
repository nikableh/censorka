package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Magnifier button is one tap away on the zoom chip's line while the brush or the eraser can draw, and gone otherwise. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-w360dp-h800dp-xxhdpi")
class MagnifierButtonTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shapes = EditorFixtures.fourLayers.document
    private var state by mutableStateOf(brush())

    @Test
    fun aTapTurnsTheMagnifier() {
        show()
        button().assertIsOn().performClick()
        button().assertIsOff().performClick()
        button().assertIsOn()
    }

    @Test
    fun theEraserHasItToo() {
        state = brush(erasing = true)
        show()
        button().assertIsDisplayed()
    }

    @Test
    fun theRulerLeavesIt() {
        state = brush(ruler = RulerState(isOn = true))
        show()
        button().assertIsDisplayed()
    }

    @Test
    fun otherToolsAndMatchAngleHaveNone() {
        show()
        for (tool in EditorTool.entries - EditorTool.Brush) {
            state = EditorFixtures.ready(EditorFixtures.paintedHistory, tool = tool)
            button().assertDoesNotExist()
        }
        state = brush(ruler = RulerState(isOn = true, matchingAngle = true))
        button().assertDoesNotExist()
    }

    @Test
    fun aRefusedBrushHidesIt() {
        state = EditorFixtures.ready(History.start(shapes), currentLayer = shapes.layers.last().id)
        show()
        button().assertDoesNotExist()
    }

    @Test
    fun theWidestZoomChipLeavesItRoom() {
        show(CanvasViewState().apply { transformBy(Offset.Zero, Offset.Zero, zoomChange = 40f, rotationChange = -179f) })
        assertClearOfTheZoomChip()
    }

    @Test
    @Config(qualifiers = "ru-w786dp-h360dp-xhdpi")
    fun aPhoneOnItsSideHasRoomForItToo() {
        show(layout = WindowLayout.Wide)
        assertClearOfTheZoomChip()
    }

    private fun assertClearOfTheZoomChip() {
        val chip = compose.onNodeWithContentDescription(context.getString(R.string.editor_reset_view)).getUnclippedBoundsInRoot()
        val label = button().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("The button covers the chip: $chip, $label", label.left >= chip.right + 8.dp)
    }

    private fun brush(
        erasing: Boolean = false,
        ruler: RulerState = RulerState(),
    ): EditorUiState.Ready =
        EditorFixtures.ready(EditorFixtures.paintedHistory, ruler = ruler, erasing = erasing, currentLayer = EditorFixtures.paintedLayer)

    private fun show(
        view: CanvasViewState = CanvasViewState(),
        layout: WindowLayout = WindowLayout.Phone,
    ) = compose.setContent {
        CensorkaTheme(darkTheme = false) {
            EditorScreen(
                state = state,
                images = null,
                comparing = false,
                viewState = view,
                actions = EditorActions(onMagnifierClick = { state = state.copy(magnifier = !state.magnifier) }),
                layout = layout,
            )
        }
    }

    private fun button() = compose.onNodeWithText(context.getString(R.string.editor_magnifier))
}
