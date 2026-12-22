package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The ruler menu's Step row leads to the angle steps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class SnapMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private val steps = mutableListOf<Int?>()

    private fun show(snapStep: Int?) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    BrushOptionsRow(
                        brush = Brush(),
                        imageSize = ImageSize(1000, 1000),
                        draw = Availability.Available,
                        actions = BrushOptionsActions(),
                        onSizeHold = {},
                        options = {},
                        end = {
                            RulerMenuButton(
                                snapStep = snapStep,
                                actions = RulerActions(onSnapStepSelect = { steps += it }),
                            )
                        },
                    )
                }
            }
        }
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

    /** Rows swapped inside one popup move its window, and Android slides a window that moves in from where it was. */
    @Test
    fun theStepsOpenInAMenuOfTheirOwn() {
        show(snapStep = 15)
        compose.onNodeWithContentDescription(text(R.string.ruler_actions)).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(text(R.string.editor_snap_step)).performClick()
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        // One fades out while the other grows
        compose.onNodeWithText(text(R.string.ruler_type_angle)).assertExists()
        compose.onNodeWithText(text(R.string.snap_off)).assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.ruler_type_angle)).assertDoesNotExist()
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
