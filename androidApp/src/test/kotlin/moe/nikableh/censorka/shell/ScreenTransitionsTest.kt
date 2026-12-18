package moe.nikableh.censorka.shell

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opening and going back move screens the way Android's own transitions do. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class ScreenTransitionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val backStack = mutableStateListOf<NavKey>(StartKey, SettingsKey)

    private fun show() {
        compose.setContent {
            val density = LocalDensity.current
            val gesture = rememberBackGesture()
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.removeAt(backStack.lastIndex) },
                transitionSpec = { openScreen(density) },
                popTransitionSpec = { closeScreen(density) },
                predictivePopTransitionSpec = { followBackGesture() },
                entryProvider =
                    entryProvider {
                        entry<StartKey> { key -> ScreenFrame(gesture, backStack, key) { Box(Modifier.fillMaxSize().testTag("start")) } }
                        entry<SettingsKey> { key ->
                            ScreenFrame(gesture, backStack, key) { Box(Modifier.fillMaxSize().testTag("settings")) }
                        }
                        entry<AboutKey> { key -> ScreenFrame(gesture, backStack, key) { Box(Modifier.fillMaxSize().testTag("about")) } }
                    },
            )
        }
        compose.waitForIdle()
    }

    private fun bounds(tag: String): DpRect = compose.onNode(hasTestTag(tag)).getUnclippedBoundsInRoot()

    // The bounds keep the unscaled size, so a scale about the centre shows only as a moved top left corner
    private fun DpRect.shrunk() = top.value > 0f

    private fun DpRect.shift() = left.value - top.value * width.value / height.value

    @Test
    fun aNewScreenComesIn96dpNotTheFullWidth() {
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { backStack.add(AboutKey) }
        repeat(FRAMES_TO_FIRST_DRAW) {
            if (compose.onAllNodes(hasTestTag("about")).fetchSemanticsNodes().isEmpty()) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
        }
        assertTrue("entering ${bounds("about").left}", bounds("about").left.value in 1f..96f)
        assertTrue("leaving ${bounds("settings").left}", bounds("settings").left.value in -96f..0f)
        compose.mainClock.advanceTimeBy(500)
        assertEquals(0f, bounds("about").left.value, 0.5f)
    }

    @Test
    fun theBackButtonMovesTheScreenOut96dpToTheEnd() {
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(150)
        assertTrue("leaving ${bounds("settings").left}", bounds("settings").left.value in 1f..96f)
        assertTrue("under ${bounds("start").left}", bounds("start").left.value in -96f..-1f)
        assertTrue(!bounds("settings").shrunk())
    }

    @Test
    fun aSwipeFromTheRightEdgeShrinksTheScreenInPlace() {
        show()
        swipe(BackEventCompat.EDGE_RIGHT)
        val screen = bounds("settings")
        assertTrue("$screen", screen.shrunk())
        assertEquals(0f, screen.shift(), 0.5f)
    }

    @Test
    fun aSwipeFromTheLeftEdgeShrinksTheScreenTowardTheRight() {
        show()
        swipe(BackEventCompat.EDGE_LEFT)
        val screen = bounds("settings")
        assertTrue("$screen", screen.shrunk() && screen.shift() > 0f)
    }

    @Test
    fun theScreenUnderASwipeShowsShifted96dpAndShrinks() {
        show()
        swipe(BackEventCompat.EDGE_LEFT)
        val under = bounds("start")
        assertTrue("$under", under.shrunk())
        assertEquals(-96f, under.shift(), 0.5f)
    }

    @Test
    fun aReleasedSwipeEndsOnTheScreenUnder() {
        show()
        swipe(BackEventCompat.EDGE_LEFT)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag("settings")).assertCountEquals(0)
        val screen = bounds("start")
        assertEquals(0f, screen.left.value, 0.5f)
        assertEquals(0f, screen.top.value, 0.5f)
    }

    @Test
    fun aShortSwipeLetsGoOfTheScreenOnceItFades() {
        show()
        swipe(BackEventCompat.EDGE_LEFT, progress = 0.2f)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(48)
        compose.onAllNodes(hasTestTag("settings")).assertCountEquals(1)
        assertTrue("under ${bounds("start")}", bounds("start").shrunk())
        // The transition runs on for most of the seek timeline, so the faded screen must not keep the taps
        compose.mainClock.advanceTimeBy(250)
        compose.onAllNodes(hasTestTag("settings")).assertCountEquals(0)
    }

    @Test
    fun aCancelledSwipePutsTheScreenBack() {
        show()
        swipe(BackEventCompat.EDGE_LEFT)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag("start")).assertCountEquals(0)
        val screen = bounds("settings")
        assertEquals(0f, screen.left.value, 0.5f)
        assertEquals(0f, screen.top.value, 0.5f)
    }

    private fun swipe(
        edge: Int,
        progress: Float = 0.6f,
    ) {
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, edge)) }
        compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 400f, progress, edge)) }
        compose.waitForIdle()
    }

    private companion object {
        const val FRAMES_TO_FIRST_DRAW = 10
    }
}
