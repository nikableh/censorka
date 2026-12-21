package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * With the Hand picked, the options row's Original button shows the original only while a finger holds it, and TalkBack
 * turns it on and off with a double tap.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class OriginalButtonTest {
    @get:Rule
    val compose = createComposeRule()

    private val changes = mutableListOf<Boolean>()
    private var tool by mutableStateOf(EditorTool.Hand)

    private fun show() {
        compose.setContent {
            var comparing by remember { mutableStateOf(false) }
            CensorkaTheme(darkTheme = false) {
                val state = remember(tool) { EditorFixtures.ready(EditorFixtures.fourLayers, tool = tool) }
                EditorScreen(
                    state = state,
                    images = remember { EditorFixtures.images(state.document) },
                    comparing = comparing,
                    viewState = remember { CanvasViewState() },
                    actions =
                        EditorActions(
                            onCompareChange = {
                                changes += it
                                comparing = it
                            },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    // The Original pill at the top shows the same word while compare is held
    private fun button() = compose.onNode(hasText(text(R.string.editor_original)) and hasClickAction())

    @Test
    fun aHeldFingerShowsTheOriginalUntilItLifts() {
        show()
        button().performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        assertEquals(listOf(true), changes)
        button().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.editor_original_shown)))
        button().performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun aTapIsNoToggle() {
        show()
        button().performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun pickingAToolWhileHeldShowsTheResultAgain() {
        show()
        button().performTouchInput { down(center) }
        compose.waitForIdle()
        tool = EditorTool.Brush
        compose.waitForIdle()
        assertEquals(false, changes.last())
    }

    @Test
    fun talkBackTurnsItOnAndOff() {
        show()
        button().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        button().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(listOf(true, false), changes)
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private companion object {
        const val HOLD_MILLIS = 1000L
    }
}
