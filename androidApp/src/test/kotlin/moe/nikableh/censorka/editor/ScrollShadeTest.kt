package moe.nikableh.censorka.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A 100 dp wide, 40 dp high row over red, with one blue control 20 dp high in its middle. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-mdpi")
class ScrollShadeTest {
    @get:Rule
    val compose = createComposeRule()

    private val scroll = ScrollState(0)
    private lateinit var scope: CoroutineScope

    @Test
    fun onlyTheEndThatHidesSomethingIsShaded() {
        show(control = 200.dp)
        assertEquals(Color.Blue, pixel(LEFT, CONTROL))
        assertNotEquals(Color.Blue, pixel(RIGHT, CONTROL))

        compose.runOnIdle { scope.launch { scroll.scrollTo(scroll.maxValue) } }
        compose.waitForIdle()
        assertNotEquals(Color.Blue, pixel(LEFT, CONTROL))
        assertEquals(Color.Blue, pixel(RIGHT, CONTROL))
    }

    @Test
    fun aRowThatFitsHasNoShade() {
        show(control = 100.dp)
        assertEquals(Color.Blue, pixel(LEFT, CONTROL))
        assertEquals(Color.Blue, pixel(RIGHT, CONTROL))
    }

    @Test
    fun theShadeOnControlsLeavesWhatIsBehindThemAlone() {
        show(control = 200.dp)
        assertEquals(Color.Red, pixel(RIGHT, BEHIND))
    }

    private fun show(control: Dp) {
        compose.setContent {
            scope = rememberCoroutineScope()
            CensorkaTheme(darkTheme = false) {
                Row(
                    modifier =
                        Modifier
                            .testTag(ROW)
                            .background(Color.Red)
                            .width(100.dp)
                            .height(40.dp)
                            .shadedScroll(scroll, vertical = false, onControls = true),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.requiredWidth(control).height(20.dp).background(Color.Blue))
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pixel(
        x: Int,
        y: Int,
    ): Color = compose.onNodeWithTag(ROW).captureToImage().toPixelMap()[x, y]

    private companion object {
        const val ROW = "row"
        const val LEFT = 1
        const val RIGHT = 98
        const val CONTROL = 20
        const val BEHIND = 4
    }
}
