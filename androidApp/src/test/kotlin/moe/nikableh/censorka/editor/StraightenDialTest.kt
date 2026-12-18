package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** The straighten ruler turns only by a drag. A tap leaves the angle alone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class StraightenDialTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var crop by mutableStateOf(CropState(CropEdit(ImageSize(400, 300)).straightened(20f)))
    private val reported = mutableListOf<Float>()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private var hapticTick = true

    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                CensorkaTheme(darkTheme = false) {
                    CropContent(
                        crop = crop,
                        imageSize = crop.edit.imageSize,
                        source = null,
                        hapticTick = hapticTick,
                        actions =
                            CropActions(
                                onStraightenChange = {
                                    reported += it
                                    crop = CropState(crop.edit.straightened(it))
                                },
                            ),
                    )
                }
            }
        }
    }

    private fun dial() = compose.onNodeWithContentDescription(context.getString(R.string.crop_straighten))

    private val angle: Float get() = crop.edit.straightenDegrees

    @Test
    fun aTapDoesNotJumpToWhereItLands() {
        show()
        dial().performClick()
        dial().performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        dial().performTouchInput { click(percentOffset(0.95f, 0.5f)) }
        compose.waitForIdle()
        assertEquals(emptyList<Float>(), reported)
        assertEquals(20f, angle)
    }

    @Test
    fun aDragTurnsByTheDistanceMoved() {
        show()
        // From the far left, which a tap would have read as -36 degrees
        dial().performTouchInput { swipeRight(startX = width * 0.1f, endX = width * 0.3f) }
        compose.waitForIdle()
        assertTrue("Turned to $angle", angle > 25f && angle < 40f)
        assertTrue(reported.all { it == (it * 10).roundToInt() / 10f })
    }

    @Test
    fun accessibilityCanSetTheAngle() {
        show()
        dial().performSemanticsAction(SemanticsActions.SetProgress) { it(-2.34f) }
        compose.waitForIdle()
        assertEquals(-2.3f, angle)
    }

    @Test
    fun aDragStepsByATenthOfADegree() {
        show()
        // 13 px past the slop are 1.3 degrees, which half degree steps would make 1.5
        dial().performTouchInput { swipeRight(startX = centerX, endX = centerX + viewConfiguration.touchSlop + 13f) }
        compose.waitForIdle()
        assertEquals(21.3f, angle)
    }

    @Test
    fun anArrowKeyTurnsATenthOfADegree() {
        show()
        dial().requestFocus()
        dial().performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        assertEquals(20.1f, angle)
    }

    @Test
    fun aShortDragTowardsZeroFromAFewDegreesLandsOnIt() {
        crop = CropState(crop.edit.straightened(-3f))
        show()
        // Past the touch slop by about 1.5 degrees
        dial().performTouchInput { swipeRight(startX = centerX, endX = centerX + viewConfiguration.touchSlop + 15f) }
        compose.waitForIdle()
        assertEquals(0f, angle)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), ticks)
    }

    @Test
    fun leavingZeroTakesAClearDragAndThenSmallAnglesAreReachable() {
        crop = CropState(crop.edit.straightened(0f))
        show()
        dial().performTouchInput { swipeRight(startX = centerX, endX = centerX + viewConfiguration.touchSlop + 40f) }
        compose.waitForIdle()
        assertEquals(0f, angle)
        dial().performTouchInput { swipeRight(startX = centerX, endX = centerX + viewConfiguration.touchSlop + 75f) }
        compose.waitForIdle()
        assertTrue("Turned to $angle", angle in 2f..3f)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    @Test
    fun aWobbleJustAfterLeavingZeroKeepsTheSmallAngle() {
        crop = CropState(crop.edit.straightened(0f))
        show()
        dial().performTouchInput {
            down(center)
            // 7 degrees past the slop, 2 of them off 0, then 0.3 back
            moveBy(
                androidx.compose.ui.geometry
                    .Offset(viewConfiguration.touchSlop + 70f, 0f),
            )
            moveBy(
                androidx.compose.ui.geometry
                    .Offset(-3f, 0f),
            )
            up()
        }
        compose.waitForIdle()
        assertEquals(1.7f, angle)
    }

    @Test
    fun aDragTicksAtEachMajorTickItReaches() {
        crop = CropState(crop.edit.straightened(10f))
        show()
        // About 22 degrees, past the ticks at 15 and 30
        dial().performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.2f + viewConfiguration.touchSlop + 220f) }
        compose.waitForIdle()
        assertTrue("Turned to $angle", angle in 31f..33f)
        assertEquals(List(2) { HapticFeedbackType.SegmentTick }, ticks)
    }

    @Test
    fun withHapticsOffADragTicksNothing() {
        hapticTick = false
        crop = CropState(crop.edit.straightened(-3f))
        show()
        dial().performTouchInput { swipeRight(startX = centerX, endX = centerX + viewConfiguration.touchSlop + 15f) }
        compose.waitForIdle()
        assertEquals(0f, angle)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }
}
