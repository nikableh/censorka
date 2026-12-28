package moe.nikableh.censorka.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import moe.nikableh.censorka.export.ExportActions
import moe.nikableh.censorka.export.ExportScreen
import moe.nikableh.censorka.screens.ExportFixtures
import moe.nikableh.censorka.screens.StartFixtures
import moe.nikableh.censorka.start.StartActions
import moe.nikableh.censorka.start.StartScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.start.DraftRow
import moe.nikableh.censorka.ui.start.StartUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Export's header and the buttons of both screens are filled while content is under them, out to the window's edge. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w800dp-h700dp-mdpi")
class DockedBarTest {
    @get:Rule
    val compose = createComposeRule()

    private var page = Color.Unspecified
    private var fill = Color.Unspecified

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                page = MaterialTheme.colorScheme.background
                fill = MaterialTheme.colorScheme.surfaceContainerHigh
                content()
            }
        }
        compose.waitForIdle()
        assertNotEquals(page, fill)
    }

    private fun assertFilled(
        top: Boolean,
        bottom: Boolean,
    ) {
        compose.waitForIdle()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        for (x in listOf(0, pixels.width - 1)) {
            assertEquals("top at $x", if (top) fill else page, pixels[x, 0])
            assertEquals("bottom at $x", if (bottom) fill else page, pixels[x, pixels.height - 1])
        }
    }

    private fun showStart(drafts: List<DraftRow>) =
        show { StartScreen(StartUiState(drafts = drafts), StartActions(), now = StartFixtures.NOW) }

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-mdpi")
    fun aPageThatFitsHasNoFill() {
        show { ExportScreen(ExportFixtures.ready(), thumbnail = null, actions = ExportActions()) }
        assertFilled(top = false, bottom = false)
    }

    @Test
    fun exportFillsTheEndThatHidesSomething() {
        show { ExportScreen(ExportFixtures.ready(metadataRemovedOpen = true), thumbnail = null, actions = ExportActions()) }
        assertFilled(top = false, bottom = true)
        // A short way, so both ends still hide something
        compose.onRoot().performTouchInput { swipe(Offset(centerX, 200f), Offset(centerX, 140f), durationMillis = 1_000) }
        assertFilled(top = true, bottom = true)
        repeat(3) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp() } }
        assertFilled(top = true, bottom = false)
    }

    @Test
    fun startFillsItsButtonsUntilTheLastDraft() {
        showStart(StartFixtures.many)
        assertFilled(top = false, bottom = true)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(StartFixtures.many.size + 1)
        assertFilled(top = false, bottom = false)
    }

    @Test
    fun startWithAFewDraftsHasNoFill() {
        showStart(StartFixtures.one)
        assertFilled(top = false, bottom = false)
    }
}
