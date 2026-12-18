package moe.nikableh.censorka.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpacitySliderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theSliderReportsEachMoveBeforeTheFingerLifts() {
        var opacity by mutableFloatStateOf(1f)
        val moves = mutableListOf<Float>()
        var releases = 0
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                OpacitySlider(
                    opacity = opacity,
                    label = LABEL,
                    onChange = {
                        moves += it
                        opacity = it
                    },
                    onRelease = { releases++ },
                )
            }
        }
        val slider = compose.onNodeWithContentDescription(LABEL)
        slider.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-width / 10f, 0f)) }
        }
        compose.waitForIdle()
        assertTrue("the slider waited for the lift: $moves", moves.size >= 2)
        assertTrue(opacity < 0.1f)
        assertEquals(0, releases)

        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, releases)
    }

    private companion object {
        const val LABEL = "Preview opacity"
    }
}
