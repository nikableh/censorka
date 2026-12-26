package moe.nikableh.censorka.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MessagesTest {
    @get:Rule
    val compose = createComposeRule()

    private var message by mutableStateOf<UserMessage?>(null)
    private var consumed = 0
    private var undone = 0

    private fun deleted(count: Int) = UserMessage(MessageKey.DraftsDeleted, listOf("$count"), action = MessageAction.Undo)

    private fun show(first: UserMessage) {
        message = first
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val host = remember { SnackbarHostState() }
                MessageEffect(
                    message = message,
                    hostState = host,
                    onConsume = {
                        consumed++
                        message = null
                    },
                    onAction = {
                        undone++
                        message = null
                    },
                )
                MessageHost(host)
            }
        }
        advance(1_000)
    }

    /** In steps, since a new message reaches the snackbar only between two moves of a stopped clock. */
    private fun advance(millis: Long) =
        repeat((millis / STEP).toInt()) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(STEP)
        }

    @Test
    fun aNewCountChangesTheSnackbarInPlaceAndStartsItsTimeAgain() {
        show(deleted(1))
        compose.onNodeWithText("1 draft deleted").assertExists()
        advance(8_000)
        message = deleted(2)
        repeat(20) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithText("Undo").assertCountEquals(1)
            compose.onAllNodesWithText("deleted", substring = true).assertCountEquals(1)
        }
        compose.onNodeWithText("1 draft deleted").assertDoesNotExist()
        compose.onNodeWithText("2 drafts deleted").assertExists()
        advance(9_000)
        assertEquals("The time started again", 0, consumed)
        advance(2_000)
        assertEquals(1, consumed)
        compose.onNodeWithText("2 drafts deleted").assertDoesNotExist()
    }

    @Test
    fun theSnackbarKeepsItsHeightWhileTheCountRolls() {
        show(deleted(1))
        val undo = compose.onNodeWithText("Undo").getBoundsInRoot()
        message = deleted(2)
        repeat(20) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals(undo, compose.onNodeWithText("Undo").getBoundsInRoot())
        }
        advance(1_000)
        assertEquals(undo, compose.onNodeWithText("Undo").getBoundsInRoot())
    }

    @Test
    fun undoAfterANewCountCallsTheActionAlone() {
        show(deleted(1))
        message = deleted(2)
        advance(1_000)
        compose.onNodeWithText("Undo").performClick()
        advance(20_000)
        assertEquals(1, undone)
        assertEquals(0, consumed)
    }

    @Test
    fun aMessageThatEndedShowsAgainTheNextTime() {
        show(deleted(1))
        advance(11_000)
        assertEquals(1, consumed)
        message = deleted(1)
        advance(1_000)
        compose.onNodeWithText("1 draft deleted").assertExists()
    }

    @Test
    fun anotherMessageTakesTheSnackbarAndAStickyOneStays() {
        show(deleted(1))
        message = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        advance(60_000)
        compose.onNodeWithText("1 draft deleted").assertDoesNotExist()
        compose.onNodeWithText("The saved copy could not be deleted").assertExists()
        assertEquals(0, consumed)
    }

    private companion object {
        // A whole number of frames, since the clock rounds up to one
        const val STEP = 80L
    }
}
