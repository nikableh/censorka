package moe.nikableh.censorka.start

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.screens.StartFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.start.DraftRow
import moe.nikableh.censorka.ui.start.StartUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xhdpi")
class DraftListTest {
    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<DraftId>()
    private val deleted = mutableListOf<DraftId>()
    private var state by mutableStateOf(StartUiState())

    private fun show(shown: StartUiState) {
        state = shown
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                StartScreen(state, StartActions(onDraftClick = opened::add, onDeleteDraftClick = deleted::add), now = StartFixtures.NOW)
            }
        }
    }

    @Test
    fun aRowOpensItsDraftAndItsBinAsksAboutIt() {
        show(StartUiState(drafts = StartFixtures.several))
        compose.onNodeWithText("1 redaction layer").performClick()
        compose.onAllNodesWithContentDescription(text(R.string.start_delete_draft))[2].performClick()
        assertEquals(listOf(DraftId("landscape")), opened)
        assertEquals(listOf(DraftId("damaged")), deleted)
        compose.onNodeWithText(text(R.string.start_draft_damaged)).assertHasNoClickAction()
    }

    @Test
    fun whileAnImageOpensTheRowsAndBinsAreOff() {
        val opening = Availability.Unavailable(UnavailableReason.ImageOpening)
        show(StartUiState(drafts = StartFixtures.one, openImage = opening, pasteImage = opening))
        compose.onNodeWithText("3 redaction layers").assertHasClickAction().assertIsNotEnabled()
        compose.onAllNodesWithContentDescription(text(R.string.start_delete_draft))[0].assertIsNotEnabled()
    }

    @Test
    fun thePromptShowsOnlyOnceTheDraftsWereReadAndThereAreNone() {
        show(StartUiState())
        compose.onNodeWithText(text(R.string.start_title)).assertDoesNotExist()
        state = StartUiState(drafts = StartFixtures.one)
        compose.onNodeWithText(text(R.string.start_title)).assertDoesNotExist()
        state = StartUiState(drafts = emptyList())
        compose.onNodeWithText(text(R.string.start_title)).assertIsDisplayed()
    }

    @Test
    fun aDraftThatBecomesTheFirstIsScrolledTo() {
        show(StartUiState(drafts = StartFixtures.many))
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(StartFixtures.many.size + 1)
        val last = StartFixtures.many.last() as DraftRow.Restorable
        state = StartUiState(drafts = listOf(last.copy(savedAt = StartFixtures.NOW)) + StartFixtures.many.dropLast(1))
        compose.onNodeWithText("11 redaction layers").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.start_drafts)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xhdpi")
    fun inLandscapeTheButtonsComeBeforeALongList() {
        show(StartUiState(drafts = StartFixtures.many))
        compose.onNodeWithText(text(R.string.start_open_image)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.start_drafts)).assertIsDisplayed()
    }

    @Test
    fun timesReadAsWords() {
        val now = StartFixtures.NOW
        val minute = 60_000L
        assertEquals("Now", savedAgo(now, now))
        assertEquals("Now", savedAgo(now + 60 * minute, now))
        assertEquals("1 minute ago", savedAgo(now - minute, now))
        assertEquals("3 hours ago", savedAgo(now - 180 * minute, now))
        assertEquals("Yesterday", savedAgo(now - 24 * 60 * minute, now))
        assertEquals("Dec 5, 2026", savedAgo(now - 20 * 24 * 60 * minute, now))
    }

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
