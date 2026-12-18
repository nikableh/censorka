package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Snap chip opens one menu with the Layers switch, and with the ruler on a Step row that leads to the steps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class SnapMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private var snapToLayers by mutableStateOf(false)
    private val steps = mutableListOf<Int?>()

    private fun show(ruler: RulerOptions?) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    BrushOptionsRow(
                        snapToLayers = snapToLayers,
                        onSnapToLayersClick = { snapToLayers = !snapToLayers },
                        ruler = ruler,
                        rulerActions = RulerActions(onSnapStepSelect = { steps += it }),
                    )
                }
            }
        }
    }

    private fun openMenu() {
        compose.onNodeWithContentDescription(text(R.string.editor_snap_options)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun theSwitchTogglesSnapToLayersAndTheMenuStaysOpen() {
        show(ruler = null)
        compose.onNodeWithContentDescription(text(R.string.editor_snap_options)).assertIsNotSelected()
        openMenu()
        val layers = compose.onNodeWithText(text(R.string.editor_snap_layers))
        layers.assertIsOff()
        layers.performClick()
        compose.waitForIdle()
        layers.assertIsOn()
        compose.onNodeWithContentDescription(text(R.string.editor_snap_options)).assertIsSelected()
    }

    @Test
    fun withTheRulerOffTheMenuHasNoStepRow() {
        show(ruler = null)
        openMenu()
        compose.onNodeWithText(text(R.string.editor_snap_layers)).assertExists()
        compose.onNodeWithText(text(R.string.editor_snap_step)).assertDoesNotExist()
    }

    @Test
    fun withTheRulerOnTheStepRowLeadsToTheSteps() {
        show(ruler = RulerOptions(snapStep = 15))
        compose.onNodeWithContentDescription(text(R.string.editor_snap_options)).assertIsSelected()
        openMenu()
        compose.onNodeWithText("15°").assertExists()
        compose.onNodeWithText(text(R.string.editor_snap_step)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.editor_snap_layers)).assertDoesNotExist()
        compose.onNodeWithText("45°").performClick()
        compose.waitForIdle()
        assertEquals(listOf<Int?>(45), steps)
        compose.onNodeWithText(text(R.string.snap_off)).assertDoesNotExist()
    }

    @Test
    fun withTheRulerOnAndBothOffTheChipIsNotSelected() {
        show(ruler = RulerOptions(snapStep = null))
        compose.onNodeWithContentDescription(text(R.string.editor_snap_options)).assertIsNotSelected()
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
