package moe.nikableh.censorka.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ReasonToastTest {
    @get:Rule
    val compose = createComposeRule()

    private var shows by mutableIntStateOf(0)
    private var covered by mutableStateOf(false)
    private val toast get() = compose.onNodeWithText("Reason")

    @Before
    fun setContent() {
        compose.mainClock.autoAdvance = false
        compose.setContent { CensorkaTheme(darkTheme = false) { ReasonToast(text = "Reason", shows = shows, covered = covered) } }
    }

    // With the clock paused, a state written outside the rule never reaches the composition
    private fun change(write: () -> Unit) {
        compose.runOnIdle(write)
        compose.waitForIdle()
    }

    @Test
    fun showsForTwoSecondsAfterEachShow() {
        change { shows = 1 }
        compose.mainClock.advanceTimeBy(1_500)
        toast.assertExists()
        change { shows = 2 }
        compose.mainClock.advanceTimeBy(1_500)
        toast.assertExists()
        compose.mainClock.advanceTimeBy(1_500)
        toast.assertDoesNotExist()
    }

    @Test
    fun timeUnderTheSplashDoesNotCount() {
        change { shows = 1 }
        compose.mainClock.advanceTimeBy(300)
        change { covered = true }
        compose.mainClock.advanceTimeBy(5_000)
        change { covered = false }
        compose.mainClock.advanceTimeBy(1_500)
        toast.assertExists()
        compose.mainClock.advanceTimeBy(1_500)
        toast.assertDoesNotExist()
    }

    @Test
    fun aSplashThatGoesWithNothingToSayShowsNothing() {
        change { covered = true }
        compose.mainClock.advanceTimeBy(500)
        change { covered = false }
        compose.mainClock.advanceTimeBy(500)
        toast.assertDoesNotExist()
    }
}
