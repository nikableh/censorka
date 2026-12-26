package moe.nikableh.censorka.start

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import org.junit.Assert.assertTrue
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
    private val felt = mutableListOf<HapticFeedbackType>()
    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                felt += hapticFeedbackType
            }
        }
    private var onScreen by mutableStateOf(true)
    private val owner =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
    private val lifecycle get() = owner.lifecycle
    private var state by mutableStateOf(StartUiState())

    private fun show(shown: StartUiState) {
        state = shown
        lifecycle.currentState = Lifecycle.State.RESUMED
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val actions = StartActions(onDraftClick = opened::add, onDraftDelete = deleted::add)
                CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalHapticFeedback provides haptics) {
                    if (onScreen) StartScreen(state, actions, now = StartFixtures.NOW)
                }
            }
        }
    }

    @Test
    fun aRowOpensItsDraftExceptADamagedOne() {
        show(StartUiState(drafts = StartFixtures.several))
        compose.onNodeWithText("1 redaction layer", substring = true).performClick()
        assertEquals(listOf(DraftId("landscape")), opened)
        compose.onNodeWithText(text(R.string.start_draft_damaged)).assertHasNoClickAction()
    }

    @Test
    fun talkBackDeletesEveryRowWithoutASwipe() {
        show(StartUiState(drafts = StartFixtures.several))
        for (row in listOf("1 redaction layer", text(R.string.start_draft_damaged))) {
            val action =
                compose
                    .onNodeWithText(row, substring = true)
                    .fetchSemanticsNode()
                    .config[SemanticsActions.CustomActions]
                    .single()
            assertEquals(text(R.string.start_delete_draft), action.label)
            compose.runOnUiThread { action.action() }
        }
        assertEquals(listOf(DraftId("landscape"), DraftId("damaged")), deleted)
    }

    /** Drags the second row by each of [moves] in dp, past the touch slop first, and leaves the finger down. */
    private fun dragSecondRow(vararg moves: Int) {
        compose.onNodeWithText("1 redaction layer", substring = true).performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop * moves.first().compareTo(0), 0f))
            for (dp in moves) repeat(10) { moveBy(Offset(dp.dp.toPx() / 10, 0f)) }
        }
    }

    private val secondRow get() = compose.onNodeWithText("1 redaction layer", substring = true)

    private val SemanticsNodeInteraction.left get() = getUnclippedBoundsInRoot().left.value

    private fun dragSecondRowOn(dp: Int) {
        compose.onRoot().performTouchInput { repeat(10) { moveBy(Offset(dp.dp.toPx() / 10, 0f)) } }
    }

    private fun letGo() {
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
    }

    @Test
    fun aSwipeDeletesOnlyOnceTheRowIsLooseAndTheFingerLifts() {
        show(StartUiState(drafts = StartFixtures.several))
        dragSecondRow(150)
        letGo()
        assertEquals("Let go while the red is pale", emptyList<DraftId>(), deleted)

        dragSecondRow(170, -60)
        letGo()
        assertEquals("Moved back before letting go", emptyList<DraftId>(), deleted)

        dragSecondRow(-170)
        compose.waitForIdle()
        assertEquals("Still held", emptyList<DraftId>(), deleted)
        letGo()
        assertEquals(listOf(DraftId("landscape")), deleted)
        assertEquals("No tap", emptyList<DraftId>(), opened)
    }

    @Test
    fun aHeldRowIsHeavyAndDragsTheRowsBesideItUntilItIsLoose() {
        show(StartUiState(drafts = StartFixtures.several))
        val beside = compose.onNodeWithText("3 redaction layers")
        val afterThat = compose.onNodeWithText("12 redaction layers")
        val before = listOf(secondRow, beside, afterThat).map { it.left }
        for (way in listOf(50, 100, 150)) {
            if (way == 50) dragSecondRow(50) else dragSecondRowOn(50)
            compose.waitForIdle()
            assertEquals("The row at $way", way * 0.75f, secondRow.left - before[0], 1f)
            assertEquals("The row beside it at $way", way * 0.12f, beside.left - before[1], 1f)
            assertEquals("The one after that at $way", way * 0.04f, afterThat.left - before[2], 1f)
        }
        dragSecondRowOn(20)
        compose.waitForIdle()
        assertEquals("Beside a loose row", before[1], beside.left, 1f)
        assertEquals("After that", before[2], afterThat.left, 1f)
    }

    @Test
    fun theRowsBesideATornRowStayUntilItIsHomeAgain() {
        show(StartUiState(drafts = StartFixtures.several))
        val beside = compose.onNodeWithText("3 redaction layers")
        val afterThat = compose.onNodeWithText("12 redaction layers")
        val before = listOf(beside, afterThat).map { it.left }

        fun assertBeside(
            message: String,
            pull: Float,
        ) {
            compose.waitForIdle()
            assertEquals(message, pull * 0.12f, beside.left - before[0], 1f)
            assertEquals("$message, the one after that", pull * 0.04f, afterThat.left - before[1], 1f)
        }
        dragSecondRow(170)
        assertBeside("Loose", 0f)
        dragSecondRowOn(-60)
        assertBeside("Held again", 0f)
        dragSecondRowOn(-80)
        assertBeside("Nearly home", 0f)
        dragSecondRowOn(-130)
        assertBeside("Past home on the other side", -100f)
        letGo()
        assertBeside("Let go", 0f)

        dragSecondRow(170, -60)
        letGo()
        dragSecondRow(100)
        assertBeside("A new swipe", 100f)
    }

    @Test
    fun aLooseRowSlidesWithTheFingerAndNeverJumps() {
        show(StartUiState(drafts = StartFixtures.several))
        val before = secondRow.left
        dragSecondRow(150)
        var last = secondRow.left - before
        val steps =
            List(12) {
                compose.onRoot().performTouchInput { moveBy(Offset(10.dp.toPx(), 0f)) }
                compose.waitForIdle()
                val way = secondRow.left - before
                (way - last).also { last = way }
            }
        assertEquals("Heavy up to 160", 7.5f, steps[0], 1f)
        assertTrue("$steps", steps.drop(1).all { it in 9f..11f })
        dragSecondRowOn(-120)
        compose.waitForIdle()
        assertEquals("Back where it was", 112.5f, secondRow.left - before, 1f)
    }

    @Test
    fun aRowClicksHardAsItComesLooseAndTicksAsItIsHeldAgain() {
        show(StartUiState(drafts = StartFixtures.several))
        dragSecondRow(150)
        assertEquals("Held", emptyList<HapticFeedbackType>(), felt)
        dragSecondRowOn(20)
        assertEquals("Loose", listOf(HapticFeedbackType.LongPress), felt)
        dragSecondRowOn(-60)
        assertEquals("Held again", listOf(HapticFeedbackType.LongPress, HapticFeedbackType.SegmentFrequentTick), felt)
        letGo()
        assertEquals("Let go", 2, felt.size)
    }

    @Test
    fun theDraftGoesAsSoonAsItsRowIsOut() {
        show(StartUiState(drafts = StartFixtures.several))
        dragSecondRow(170)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(300)
        assertEquals(listOf(DraftId("landscape")), deleted)
    }

    @Test
    fun aRowOnItsWayOutIsDeletedEvenIfTheScreenGoes() {
        show(StartUiState(drafts = StartFixtures.several))
        dragSecondRow(170)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(50)
        assertEquals("Still on its way", emptyList<DraftId>(), deleted)
        onScreen = false
        compose.mainClock.advanceTimeBy(50)
        assertEquals(listOf(DraftId("landscape")), deleted)
    }

    @Test
    fun aRowOnItsWayOutIsDeletedAsTheAppIsLeft() {
        show(StartUiState(drafts = StartFixtures.several))
        dragSecondRow(170)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(50)
        assertEquals("Still on its way", emptyList<DraftId>(), deleted)
        compose.runOnUiThread { lifecycle.currentState = Lifecycle.State.CREATED }
        assertEquals("No frame runs once the app is left", listOf(DraftId("landscape")), deleted)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("Only once", listOf(DraftId("landscape")), deleted)
    }

    @Test
    fun aFastFlickThatStopsShortDeletesNothing() {
        show(StartUiState(drafts = StartFixtures.several))
        compose.onNodeWithText("1 redaction layer", substring = true).performTouchInput {
            swipe(center, center + Offset(viewConfiguration.touchSlop + 140.dp.toPx(), 0f), durationMillis = 40)
        }
        compose.waitForIdle()
        assertEquals(emptyList<DraftId>(), deleted)
    }

    @Test
    fun aSwipeTakenOverOrCutOffByAnOpeningImageDeletesNothing() {
        show(StartUiState(drafts = StartFixtures.several))
        dragSecondRow(170)
        compose.onRoot().performTouchInput { cancel() }
        compose.waitForIdle()
        assertEquals("Cancelled", emptyList<DraftId>(), deleted)

        dragSecondRow(170)
        val opening = Availability.Unavailable(UnavailableReason.ImageOpening)
        state = state.copy(openImage = opening, pasteImage = opening)
        compose.waitForIdle()
        letGo()
        dragSecondRow(170)
        letGo()
        assertEquals("An image opens", emptyList<DraftId>(), deleted)
    }

    @Test
    fun whileAnImageOpensTheRowsAreOff() {
        val opening = Availability.Unavailable(UnavailableReason.ImageOpening)
        show(StartUiState(drafts = StartFixtures.one, openImage = opening, pasteImage = opening))
        val row = compose.onNodeWithText("3 redaction layers").assertHasClickAction().assertIsNotEnabled()
        assertEquals(emptyList<Any>(), row.fetchSemanticsNode().config[SemanticsActions.CustomActions])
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
    fun aRowSaysWhenItsDraftWasSaved() {
        val now = StartFixtures.NOW
        val hour = 60 * 60_000L

        // Newer Android versions put a narrow space before AM and PM
        fun saved(ago: Long) = savedTime(ApplicationProvider.getApplicationContext(), now - ago, now).replace('\u202f', ' ')
        assertEquals("Today, 12:00 PM", saved(0))
        assertEquals("Today, 12:00 AM", saved(12 * hour))
        assertEquals("Yesterday, 11:00 PM", saved(13 * hour))
        assertEquals("Dec 23, 11:00 PM", saved(37 * hour))
        assertEquals("Dec 25, 2025, 12:00 PM", saved(365 * 24 * hour))
    }

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
