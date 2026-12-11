package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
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

/** Two fingers move the view, one finger leaves it alone, and a tap on the zoom chip resets it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val viewState = CanvasViewState()
    private var comparing = false

    private fun show() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = EditorFixtures.ready(EditorFixtures.idleHistory),
                    images = null,
                    comparing = false,
                    viewState = viewState,
                    actions = EditorActions(onCompareChange = { comparing = it }),
                )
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

    @Test
    fun twoFingerTwistTurnsTheView() {
        show()
        compose.onRoot().performTouchInput {
            val c = center
            down(0, c - Offset(150f, 0f))
            down(1, c + Offset(150f, 0f))
            repeat(9) { step ->
                val radians = Math.toRadians((step + 1) * 5.0)
                val offset = Offset((150 * cos(radians)).toFloat(), (150 * sin(radians)).toFloat())
                moveTo(0, c - offset)
                moveTo(1, c + offset)
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
        assertEquals(45, viewState.rotationShown)
        assertEquals(100, viewState.zoomPercent)
        compose.onNodeWithText("45°").assertExists()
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
    fun zoomChipResetsTheView() {
        show()
        compose.runOnIdle { viewState.transformBy(Offset.Zero, Offset(40f, 0f), zoomChange = 2f, rotationChange = 30f) }
        assertNotEquals(true, viewState.isReset)
        compose.onNodeWithText("200%").performClick()
        compose.waitForIdle()
        assertTrue(viewState.isReset)
    }
}
