package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Two fingers twist the ruler and snap it, a stroke locks to it, and match angle measures a drag. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorRulerTest {
    @get:Rule
    val compose = createComposeRule()

    private val toolState = CanvasToolState()
    private val viewState = CanvasViewState()
    private val strokes = mutableListOf<List<Point>>()
    private val rotations = mutableListOf<Float>()
    private val matches = mutableListOf<Pair<Point, Point>>()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private var angleClicks = 0

    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

    private fun show(state: EditorUiState.Ready) = show({ state })

    private fun show(
        state: () -> EditorUiState.Ready,
        onRotate: (Float) -> Unit = {},
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                CensorkaTheme(darkTheme = false) {
                    EditorScreen(
                        state = state(),
                        images = null,
                        comparing = false,
                        viewState = viewState,
                        actions =
                            EditorActions(
                                onStrokeDrawn = { points, _, _ -> strokes += points },
                                ruler =
                                    RulerActions(
                                        onRotate = {
                                            rotations += it
                                            onRotate(it)
                                        },
                                        onAngleClick = { angleClicks++ },
                                        onMatchAngleFinish = { from, to, _ -> matches += from to to },
                                    ),
                            ),
                        toolState = toolState,
                    )
                }
            }
        }
    }

    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    private fun twist(reach: Float = 200f) {
        compose.onRoot().performTouchInput {
            down(0, center - Offset(reach, 0f))
            down(1, center + Offset(reach, 0f))
        }
        // A frame between moves, as on a device, so each step the twist crosses reaches the state
        for (step in 1..8) {
            val radians = Math.toRadians(32.0 * step / 8)
            compose.onRoot().performTouchInput {
                val turn = Offset(reach * cos(radians).toFloat(), -reach * sin(radians).toFloat())
                moveTo(0, center - turn)
                moveTo(1, center + turn)
            }
            compose.waitForIdle()
        }
        compose.onRoot().performTouchInput {
            up(1)
            up(0)
        }
        compose.waitForIdle()
    }

    private fun ready(ruler: RulerState) = EditorFixtures.ready(EditorFixtures.idleHistory, ruler = ruler).copy(snapToLayers = false)

    @Test
    fun twistSnapsTheRulerAndLeavesTheView() {
        show(ready(RulerState(isOn = true)))
        // The ruler starts at the image centre, which the editor puts near the screen centre
        twist()
        assertEquals(listOf(30f), rotations)
        assertEquals(0f, viewState.rotationDegrees, 0f)
        assertEquals(1f, viewState.zoom, 0f)
        assertTrue(strokes.isEmpty())
        // 0 to 15 and 15 to 30, each at the 15 degree step's tick
        assertEquals(listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentTick), ticks)
    }

    @Test
    fun twistWithHapticsOffTicksNothing() {
        show(ready(RulerState(isOn = true)).copy(hapticTickOnSnap = false))
        twist()
        assertEquals(listOf(30f), rotations)
        assertTrue(ticks.isEmpty())
    }

    @Test
    fun handleDragTurnsTheRulerAboutItsCentre() {
        show(ready(RulerState(isOn = true)))
        val handle =
            compose
                .onNodeWithContentDescription(
                    resources.getString(R.string.ruler_rotate),
                ).fetchSemanticsNode()
                .boundsInRoot.center
        val grip =
            compose
                .onNodeWithContentDescription(resources.getString(R.string.ruler_move))
                .fetchSemanticsNode()
                .boundsInRoot.center
        // The ruler turns about its centre, halfway between the grip and the handle
        val pivot = (grip + handle) / 2f
        val reach = handle.x - pivot.x
        compose.onRoot().performTouchInput {
            down(0, handle)
            for (step in 1..8) {
                val radians = Math.toRadians(47.0 * step / 8)
                moveTo(0, pivot + Offset(reach * cos(radians).toFloat(), -reach * sin(radians).toFloat()))
            }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(listOf(45f), rotations)
        assertTrue(strokes.isEmpty())
    }

    @Test
    fun turningPastZeroLeavesTheHandleUnderTheFinger() {
        var state by mutableStateOf(ready(RulerState(isOn = true)))
        show({ state }) { state = state.copy(ruler = state.ruler.copy(angleDegrees = it)) }
        val grip = controlCentre(R.string.ruler_move)
        val handle = controlCentre(R.string.ruler_rotate)
        val pivot = (grip + handle) / 2f
        val reach = handle.x - pivot.x

        fun clockwise(degrees: Double): Offset {
            val radians = Math.toRadians(degrees)
            return pivot + Offset(reach * cos(radians).toFloat(), reach * sin(radians).toFloat())
        }

        fun turn(
            from: Double,
            to: Double,
        ) {
            compose.onRoot().performTouchInput {
                down(0, clockwise(from))
                for (step in 1..8) moveTo(0, clockwise(from + (to - from) * step / 8))
                up(0)
            }
            compose.waitForIdle()
        }
        turn(0.0, 15.0)
        assertEquals(listOf(165f), rotations)
        // The chip's text got wider and pushed the handle out along the ruler, so the finger is on it but off its centre
        val reachPx = Sizes.control.value / 2 * resources.displayMetrics.density
        assertTrue((controlCentre(R.string.ruler_rotate) - clockwise(15.0)).getDistance() < reachPx)
        // The handle still takes the finger where it is drawn, and turning back ends where it began
        turn(15.0, 0.0)
        assertEquals(listOf(165f, 0f), rotations)
        assertTrue((controlCentre(R.string.ruler_rotate) - handle).getDistance() < 3f)
        assertTrue(strokes.isEmpty())
    }

    private fun controlCentre(id: Int) =
        compose
            .onNodeWithContentDescription(resources.getString(id))
            .fetchSemanticsNode()
            .boundsInRoot.center

    @Test
    fun tapOnTheHandleKeepsATypedAngle() {
        show(ready(RulerState(isOn = true, angleDegrees = 37f)))
        compose.onNodeWithContentDescription(resources.getString(R.string.ruler_rotate)).performTouchInput {
            down(0, center)
            up(0)
        }
        compose.waitForIdle()
        assertTrue(rotations.isEmpty())
        assertTrue(ticks.isEmpty())
        assertTrue(strokes.isEmpty())
    }

    @Test
    fun twoFingersRestingOnTheBandKeepAMatchedAngle() {
        show(ready(RulerState(isOn = true, angleDegrees = 3.2f)))
        compose.onRoot().performTouchInput {
            down(0, center - Offset(200f, 0f))
            down(1, center + Offset(200f, 0f))
            // A pinch without a turn moves the ruler but leaves its angle
            moveTo(0, center - Offset(180f, 0f))
            moveTo(1, center + Offset(180f, 0f))
            up(1)
            up(0)
        }
        compose.waitForIdle()
        assertTrue(rotations.isEmpty())
        assertTrue(ticks.isEmpty())
    }

    @Test
    fun angleChipOpensTheDialog() {
        show(ready(RulerState(isOn = true)))
        compose.onNodeWithContentDescription(resources.getQuantityString(R.plurals.ruler_angle_description, 0, 0)).performClick()
        compose.waitForIdle()
        assertEquals(1, angleClicks)
        assertTrue(strokes.isEmpty())
    }

    @Test
    fun lockedStrokeRunsAlongTheRuler() {
        show(ready(RulerState(isOn = true, angleDegrees = 30f)))
        compose.onRoot().performTouchInput {
            val start = center - Offset(150f, 400f)
            down(0, start)
            listOf(Offset(60f, -10f), Offset(120f, 30f), Offset(200f, 10f), Offset(300f, 60f)).forEach { moveTo(0, start + it) }
            up(0)
        }
        compose.waitForIdle()
        assertEquals(1, strokes.size)
        val locked = toolState.committed!!.points
        assertEquals(2, locked.size)
        val (from, to) = locked
        val degrees = Math.toDegrees(atan2((from.y - to.y).toDouble(), (to.x - from.x).toDouble()))
        assertEquals(30.0, degrees, 0.01)
    }

    @Test
    fun matchAngleDragMeasuresTheLineAndDrawsNothing() {
        show(ready(RulerState(isOn = true, matchingAngle = true)))
        compose.onRoot().performTouchInput {
            val start = center - Offset(200f, 0f)
            val radians = Math.toRadians(30.0)
            down(0, start)
            for (step in 1..8) {
                val length = 400f * step / 8
                moveTo(0, start + Offset(length * cos(radians).toFloat(), -length * sin(radians).toFloat()))
            }
            up(0)
        }
        compose.waitForIdle()
        assertTrue(strokes.isEmpty())
        val (from, to) = matches.single()
        assertEquals(30.0, Math.toDegrees(atan2((from.y - to.y).toDouble(), (to.x - from.x).toDouble())), 0.5)
    }
}
