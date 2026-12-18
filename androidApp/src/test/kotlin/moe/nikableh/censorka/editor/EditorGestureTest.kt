package moe.nikableh.censorka.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin

/**
 * Two fingers move the view, one finger leaves it alone unless no tool or the pointer is picked, when it pans and,
 * with no tool, held still past the long press timeout, holds to compare, and a tap on the zoom chip resets it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val viewState = CanvasViewState()
    private val holds = mutableListOf<Boolean>()
    private var touchSlop = 0f
    private val ticks = mutableListOf<HapticFeedbackType>()

    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

    private fun show(
        tool: EditorTool = EditorTool.Brush,
        hapticTick: Boolean = true,
    ) {
        compose.setContent {
            touchSlop = LocalViewConfiguration.current.touchSlop
            CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                CensorkaTheme(darkTheme = false) {
                    EditorScreen(
                        state = EditorFixtures.ready(EditorFixtures.idleHistory, tool = tool).copy(hapticTickOnSnap = hapticTick),
                        images = null,
                        comparing = false,
                        viewState = viewState,
                        actions = EditorActions(onCompareChange = { holds += it }),
                    )
                }
            }
        }
    }

    @Test
    fun pinchZoomsAboutTheFingers() {
        show()
        compose.onRoot().performTouchInput {
            val c = center
            down(0, c - Offset(100f, 0f))
            down(1, c + Offset(100f, 0f))
            repeat(10) { step ->
                val half = 100f + (step + 1) * 10f
                moveTo(0, c - Offset(half, 0f))
                moveTo(1, c + Offset(half, 0f))
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
        assertEquals(200, viewState.zoomPercent)
        assertEquals(0, viewState.rotationShown)
        compose.onNodeWithText("200%").assertExists()
    }

    /** Two fingers turned clockwise by [degrees] in [steps] equal moves. */
    private fun twist(
        degrees: Double,
        steps: Int,
    ) = twistThrough(List(steps) { step -> (step + 1) * degrees / steps })

    /** Two fingers turned clockwise to each of [angles] in turn, in degrees from where they went down. */
    private fun twistThrough(angles: List<Double>) {
        compose.onRoot().performTouchInput {
            val c = center
            down(0, c - Offset(150f, 0f))
            down(1, c + Offset(150f, 0f))
            angles.forEach { angle ->
                val radians = Math.toRadians(angle)
                val offset = Offset((150 * cos(radians)).toFloat(), (150 * sin(radians)).toFloat())
                moveTo(0, c - offset)
                moveTo(1, c + offset)
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
    }

    @Test
    fun twoFingerTwistTurnsTheView() {
        show()
        twist(45.0, steps = 9)
        // The first 5 degrees only pull the view off 0
        assertEquals(40, viewState.rotationShown)
        assertEquals(100, viewState.zoomPercent)
        compose.onNodeWithText("40°").assertExists()
    }

    @Test
    fun aSmallTwistTowardsZeroLandsOnIt() {
        show()
        compose.runOnIdle { viewState.transformBy(Offset.Zero, Offset.Zero, 1.2f, -3f) }
        twist(1.0, steps = 2)
        assertEquals(0f, viewState.rotationDegrees)
        compose.onNodeWithText("120%").assertExists()
        assertEquals(listOf(HapticFeedbackType.SegmentTick), ticks)
    }

    @Test
    fun aWobbleJustAfterLeavingZeroDoesNotSnapBack() {
        show()
        twistThrough(listOf(3.5, 7.0, 6.7, 7.2))
        assertEquals(2.2f, viewState.rotationDegrees, 0.05f)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    @Test
    fun withHapticsOffLandingOnZeroTicksNothing() {
        show(hapticTick = false)
        compose.runOnIdle { viewState.transformBy(Offset.Zero, Offset.Zero, 1f, -3f) }
        twist(1.0, steps = 2)
        assertEquals(0f, viewState.rotationDegrees)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    @Test
    fun aSmallTwistOffZeroStaysOnIt() {
        show()
        twist(4.0, steps = 4)
        assertEquals(0f, viewState.rotationDegrees)
        twist(-4.0, steps = 4)
        assertEquals(0f, viewState.rotationDegrees)
        // Staying on 0 is no landing
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    @Test
    fun twoFingerDragPans() {
        show()
        compose.onRoot().performTouchInput {
            val c = center
            down(0, c - Offset(100f, 0f))
            down(1, c + Offset(100f, 0f))
            repeat(10) { step ->
                val dy = (step + 1) * 20f
                moveTo(0, c - Offset(100f, -dy))
                moveTo(1, c + Offset(100f, dy))
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
        assertEquals(200f, viewState.pan.y, 1f)
        assertEquals(0f, viewState.pan.x, 1f)
        assertEquals(100, viewState.zoomPercent)
    }

    @Test
    fun oneFingerLeavesTheViewAlone() {
        show()
        compose.onRoot().performTouchInput {
            down(0, center)
            repeat(10) { moveBy(0, Offset(20f, 20f)) }
            up(0)
        }
        compose.waitForIdle()
        assertTrue(viewState.isReset)
    }

    @Test
    fun withThePointerOneFingerPansAndAHoldComparesNothing() {
        show(EditorTool.Pointer)
        compose.onRoot().performTouchInput { down(0, center) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput {
            repeat(10) { moveBy(0, Offset(0f, 20f)) }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(emptyList<Boolean>(), holds)
        assertEquals(200f, viewState.pan.y, touchSlop + 1f)
    }

    @Test
    fun withNoToolAPressWaitsForTheLongPressTimeoutBeforeComparing() {
        show(EditorTool.None)
        compose.onRoot().performTouchInput { down(0, center) }
        compose.mainClock.advanceTimeBy(BEFORE_TIMEOUT_MILLIS)
        assertEquals(emptyList<Boolean>(), holds)
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        assertEquals(listOf(true), holds)
        compose.onRoot().performTouchInput {
            moveBy(0, Offset(5f, 0f))
            up(0)
        }
        compose.waitForIdle()
        assertEquals(listOf(true, false), holds)
        assertTrue(viewState.isReset)
    }

    @Test
    fun withNoToolAMovePastTheSlopBeforeTheTimeoutPansWithoutComparing() {
        show(EditorTool.None)
        val past = touchSlop + 2f
        compose.onRoot().performTouchInput {
            down(0, center)
            advanceEventTime(BEFORE_TIMEOUT_MILLIS)
            moveBy(0, Offset(past, 0f))
        }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput {
            moveBy(0, Offset(0f, 60f))
            up(0)
        }
        compose.waitForIdle()
        assertEquals(emptyList<Boolean>(), holds)
        assertEquals(past, viewState.pan.x, 1f)
        assertEquals(60f, viewState.pan.y, 1f)
    }

    @Test
    fun withNoToolAMoveOf8DpEndsTheHoldAndPans() {
        show(EditorTool.None)
        val slop = 8f * compose.density.density
        compose.onRoot().performTouchInput { down(0, center) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput { moveBy(0, Offset(slop - 2f, 0f)) }
        compose.waitForIdle()
        assertEquals(listOf(true), holds)
        assertTrue(viewState.isReset)
        compose.onRoot().performTouchInput { moveBy(0, Offset(4f, 0f)) }
        compose.waitForIdle()
        assertEquals(listOf(true, false), holds)
        assertEquals(slop + 2f, viewState.pan.x, 1f)
        compose.onRoot().performTouchInput { moveBy(0, Offset(0f, 60f)) }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        assertEquals(listOf(true, false), holds)
        assertEquals(slop + 2f, viewState.pan.x, 1f)
        assertEquals(60f, viewState.pan.y, 1f)
    }

    @Test
    fun aSecondFingerBeforeTheTimeoutCancelsTheHold() {
        show(EditorTool.None)
        compose.onRoot().performTouchInput {
            down(0, center)
            down(1, center + Offset(200f, 0f))
        }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        assertEquals(emptyList<Boolean>(), holds)
        compose.onRoot().performTouchInput {
            up(1)
            up(0)
        }
    }

    @Test
    fun aSecondFingerEndsTheHold() {
        show(EditorTool.None)
        compose.onRoot().performTouchInput { down(0, center) }
        compose.mainClock.advanceTimeBy(HOLD_MILLIS)
        compose.onRoot().performTouchInput { down(1, center + Offset(200f, 0f)) }
        compose.waitForIdle()
        assertEquals(listOf(true, false), holds)
        compose.onRoot().performTouchInput {
            up(1)
            up(0)
        }
    }

    @Test
    fun zoomChipResetsTheView() {
        show()
        compose.runOnIdle { viewState.transformBy(Offset.Zero, Offset(40f, 0f), zoomChange = 2f, rotationChange = 30f) }
        assertNotEquals(true, viewState.isReset)
        compose.onNodeWithText("200%").performClick()
        compose.waitForIdle()
        assertTrue(viewState.isReset)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    private companion object {
        const val BEFORE_TIMEOUT_MILLIS = 100L

        // Past the long press timeout, 400 ms by default
        const val HOLD_MILLIS = 1000L
    }
}
