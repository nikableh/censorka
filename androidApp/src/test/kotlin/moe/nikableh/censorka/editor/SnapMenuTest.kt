package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Snap button toggles snap to layers, the Loupe button the loupe, and the ruler menu's Step row leads to the angle steps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class SnapMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private var snapToLayers by mutableStateOf(false)
    private var loupe by mutableStateOf(true)
    private val steps = mutableListOf<Int?>()

    private fun show(snapStep: Int?) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    BrushOptionsRow(
                        currentLayer = LayerRef(LayerKind.Stroke, 1, null),
                        draw = Availability.Available,
                        newLayer = Availability.Unavailable(UnavailableReason.LayerStillEmpty),
                        loupe = loupe,
                        actions =
                            BrushOptionsActions(onSnapToLayersClick = { snapToLayers = !snapToLayers }, onLoupeClick = {
                                loupe =
                                    !loupe
                            }),
                        snapToLayers = snapToLayers,
                        end = { RulerMenuButton(snapStep, RulerActions(onSnapStepSelect = { steps += it })) },
                    )
                }
            }
        }
    }

    @Test
    fun theSnapButtonTogglesSnapToLayers() {
        show(snapStep = 15)
        val snap = compose.onNodeWithText(text(R.string.editor_snap))
        // A ruler step does not light the button, which is about layers alone
        snap.assertIsOff()
        snap.performClick()
        compose.waitForIdle()
        snap.assertIsOn()
        snap.performClick()
        compose.waitForIdle()
        snap.assertIsOff()
    }

    @Test
    fun theLoupeButtonTogglesTheLoupe() {
        show(snapStep = 15)
        // Loupe is last in the row, which scrolls under the pinned ruler button
        val button = compose.onNodeWithText(text(R.string.editor_loupe)).performScrollTo()
        button.assertIsOn()
        button.performClick()
        compose.waitForIdle()
        button.assertIsOff()
        button.performClick()
        compose.waitForIdle()
        button.assertIsOn()
    }

    @Test
    fun theRulerMenuStepRowLeadsToTheSteps() {
        show(snapStep = 15)
        compose.onNodeWithContentDescription(text(R.string.ruler_actions)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("15°").assertExists()
        compose.onNodeWithText(text(R.string.editor_snap_step)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.ruler_type_angle)).assertDoesNotExist()
        compose.onNodeWithText("45°").performClick()
        compose.waitForIdle()
        assertEquals(listOf<Int?>(45), steps)
        compose.onNodeWithText(text(R.string.snap_off)).assertDoesNotExist()
    }

    @Test
    fun theRulerMenuOpensOnItsActionsAgain() {
        show(snapStep = null)
        val button = compose.onNodeWithContentDescription(text(R.string.ruler_actions))
        button.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.editor_snap_step)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.snap_off)).performClick()
        compose.waitForIdle()
        assertEquals(listOf<Int?>(null), steps)
        button.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.ruler_type_angle)).assertExists()
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
