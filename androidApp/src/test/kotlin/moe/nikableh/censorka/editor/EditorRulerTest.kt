package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.LightRoles
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    private val editState = CanvasEditState()
    private val viewState = CanvasViewState()
    private val strokes = mutableListOf<List<Point>>()
    private val rotations = mutableListOf<Float>()
    private val matches = mutableListOf<Pair<Point, Point>>()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private var angleClicks = 0
    private var resets = 0
    private val rulerState = RulerViewState()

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
                                onStrokeDrawn = { points, _ -> strokes += points },
                                ruler =
                                    RulerActions(
                                        onRotate = {
                                            rotations += it
                                            onRotate(it)
                                        },
                                        onAngleClick = { angleClicks++ },
                                        onReset = { resets++ },
                                        onMatchAngleFinish = { from, to, _ -> matches += from to to },
                                    ),
                            ),
                        toolState = toolState,
                        editState = editState,
                        rulerState = rulerState,
                    )
                }
            }
        }
    }

    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    /** Two fingers turn 32 degrees counterclockwise about a point [below] pixels under the middle of the screen. */
    private fun twist(
        reach: Float = 200f,
        below: Float = 0f,
    ) {
        compose.onRoot().performTouchInput {
            val middle = center + Offset(0f, below)
            down(0, middle - Offset(reach, 0f))
            down(1, middle + Offset(reach, 0f))
        }
        // A frame between moves, as on a device, so each step the twist crosses reaches the state
        for (step in 1..8) {
            val radians = Math.toRadians(32.0 * step / 8)
            compose.onRoot().performTouchInput {
                val middle = center + Offset(0f, below)
                val turn = Offset(reach * cos(radians).toFloat(), -reach * sin(radians).toFloat())
                moveTo(0, middle - turn)
                moveTo(1, middle + turn)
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

    private fun twistBelowTheMiddle(dp: Float) {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        twist(below = rulerCentre().y - root.center.y + dp * resources.displayMetrics.density)
    }

    @Test
    fun theBandReaches28DpFromItsMiddle() {
        show(ready(RulerState(isOn = true)))
        twistBelowTheMiddle(30f)
        assertTrue(rotations.isEmpty())
        assertTrue(viewState.rotationDegrees != 0f)
    }

    @Test
    fun theReadoutSpeaksItsAngle() {
        show(ready(RulerState(isOn = true, angleDegrees = 30f)))
        compose.onRoot().performTouchInput {
            down(0, center - Offset(200f, 0f))
            down(1, center + Offset(200f, 0f))
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(resources.getQuantityString(R.plurals.editor_angle_description, 30, 30)).assertExists()
        compose.onNodeWithText(resources.getString(R.string.editor_angle, 30)).assertDoesNotExist()
    }

    @Test
    fun aTwistNearTheBandsEdgeStillTurnsTheRuler() {
        show(ready(RulerState(isOn = true)))
        twistBelowTheMiddle(26f)
        assertEquals(listOf(30f), rotations)
        assertEquals(0f, viewState.rotationDegrees, 0f)
    }

    @Test
    fun twistWithHapticsOffTicksNothing() {
        show(ready(RulerState(isOn = true)).copy(hapticTickOnSnap = false))
        twist()
        assertEquals(listOf(30f), rotations)
        assertTrue(ticks.isEmpty())
    }

    @Test
    fun handleDragTurnsTheRulerAboutItsMiddleAndTicksEachStep() {
        show(ready(RulerState(isOn = true)))
        // The ruler turns about its middle, a little above the grip
        val pivot = rulerCentre()
        val handle = controlCentre(R.string.ruler_rotate)
        val reach = handle - pivot
        assertEquals(76f * resources.displayMetrics.density, reach.x, 1f)
        assertEquals(5f * resources.displayMetrics.density, reach.y, 1f)
        compose.onRoot().performTouchInput { down(0, handle) }
        for (step in 1..8) {
            compose.onRoot().performTouchInput { moveTo(0, pivot + reach.turned(-47.0 * step / 8)) }
            compose.waitForIdle()
        }
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        assertEquals(listOf(45f), rotations)
        // 15, 30 and 45
        assertEquals(List(3) { HapticFeedbackType.SegmentTick }, ticks)
        assertTrue(strokes.isEmpty())
    }

    @Test
    fun aFineStepTicksTheFrequentTick() {
        show(ready(RulerState(isOn = true, snapStepDegrees = 1)))
        twist()
        assertEquals(listOf(32f), rotations)
        assertTrue(ticks.isNotEmpty())
        assertTrue(ticks.all { it == HapticFeedbackType.SegmentFrequentTick })
    }

    @Test
    fun twistingLessThanTheSlopTicksNothing() {
        show(ready(RulerState(isOn = true, angleDegrees = 30f)))
        compose.onRoot().performTouchInput {
            down(0, center - Offset(200f, 0f))
            down(1, center + Offset(200f, 0f))
        }
        for (degrees in listOf(0.3, 0.6, 0.9)) {
            val radians = Math.toRadians(degrees)
            compose.onRoot().performTouchInput {
                val turn = Offset(200f * cos(radians).toFloat(), -200f * sin(radians).toFloat())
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
        assertTrue(rotations.isEmpty())
        assertTrue(ticks.isEmpty())
    }

    @Test
    fun aTurnUpFromATypedAngleTicksWhenItSnaps() = turnFromTypedAngle(2.0, 45f)

    @Test
    fun aTurnDownFromATypedAngleTicksWhenItSnaps() = turnFromTypedAngle(-2.0, 30f)

    /** Turns the handle [degrees] counterclockwise from 37, which snaps to [expected] at the 15 degree step. */
    private fun turnFromTypedAngle(
        degrees: Double,
        expected: Float,
    ) {
        show(ready(RulerState(isOn = true, angleDegrees = 37f)))
        val pivot = rulerCentre(angle = 37.0)
        val handle = controlCentre(R.string.ruler_rotate)
        val reach = (handle - pivot).getDistance()
        val start = Math.toDegrees(atan2((pivot.y - handle.y).toDouble(), (handle.x - pivot.x).toDouble()))
        compose.onRoot().performTouchInput { down(0, handle) }
        for (step in 1..4) {
            val radians = Math.toRadians(start + degrees * step / 4)
            compose.onRoot().performTouchInput {
                moveTo(
                    0,
                    pivot + Offset(reach * cos(radians).toFloat(), -reach * sin(radians).toFloat()),
                )
            }
            compose.waitForIdle()
        }
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        assertEquals(listOf(expected), rotations)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), ticks)
    }

    @Test
    fun turningPastZeroGoesOnTo359AndTicksOnTheWay() {
        var state by mutableStateOf(ready(RulerState(isOn = true)))
        show({ state }) { state = state.copy(ruler = state.ruler.copy(angleDegrees = it)) }
        val pivot = rulerCentre()
        val handle = controlCentre(R.string.ruler_rotate)
        val reach = handle - pivot

        fun clockwise(degrees: Double): Offset = pivot + reach.turned(degrees)

        fun turn(
            from: Double,
            to: Double,
        ) {
            compose.onRoot().performTouchInput { down(0, clockwise(from)) }
            for (step in 1..8) {
                compose.onRoot().performTouchInput { moveTo(0, clockwise(from + (to - from) * step / 8)) }
                compose.waitForIdle()
            }
            compose.onRoot().performTouchInput { up(0) }
            compose.waitForIdle()
        }
        turn(0.0, 15.0)
        assertEquals(listOf(345f), rotations)
        assertTrue((controlCentre(R.string.ruler_rotate) - clockwise(15.0)).getDistance() < 3f)
        turn(15.0, 0.0)
        assertEquals(listOf(345f, 0f), rotations)
        assertTrue((controlCentre(R.string.ruler_rotate) - handle).getDistance() < 3f)
        // 0 to 345 and back across the wrap, one tick each way
        assertEquals(List(2) { HapticFeedbackType.SegmentTick }, ticks)
        assertTrue(strokes.isEmpty())
    }

    /** The middle of a ruler at [angle], which it turns about. The grip lies 5 dp below it on a level ruler. */
    private fun rulerCentre(angle: Double = 0.0): Offset =
        controlCentre(R.string.ruler_move) - Offset(0f, 5f * resources.displayMetrics.density).turned(-angle)

    /** This turned clockwise on screen. */
    private fun Offset.turned(degrees: Double): Offset {
        val (sin, cos) = Math.toRadians(degrees).let { sin(it).toFloat() to cos(it).toFloat() }
        return Offset(x * cos - y * sin, x * sin + y * cos)
    }

    @Test
    fun theControlsSitHalfwayBetweenTheTicksAndTheFarEdge() {
        show(ready(RulerState(isOn = true)))
        val density = resources.displayMetrics.density
        val band = bandOnScreen()
        assertEquals(56f, (band.endInclusive - band.start) / density, 0.5f)
        listOf(R.string.ruler_move, R.string.ruler_rotate).forEach { id ->
            val circle = compose.onNodeWithContentDescription(resources.getString(id)).fetchSemanticsNode().boundsInRoot
            assertEquals(32f, circle.height / density, 0.5f)
            // The long ticks end 10 dp from the band's top edge, so 7 dp stay on both sides of a circle
            assertEquals(17f, (circle.top - band.start) / density, 0.5f)
            assertEquals(7f, (band.endInclusive - circle.bottom) / density, 0.5f)
        }
    }

    /** The top and bottom of a level ruler, read off the screen between two ticks left of its controls. */
    private fun bandOnScreen(): ClosedFloatingPointRange<Float> {
        val shown = compose.onRoot().captureToImage().asAndroidBitmap()
        val grip = controlCentre(R.string.ruler_move)
        val x = (grip.x - 105 * resources.displayMetrics.density).toInt()

        fun edge(step: Int) = generateSequence(grip.y.toInt()) { it + step }.first { shown[x, it] == LightRoles.canvas.toArgb() }
        return (edge(-1) + 1f)..edge(1).toFloat()
    }

    @Test
    fun theHandleTakesATouch24DpFromItsMiddle() {
        show(ready(RulerState(isOn = true)))
        val pivot = rulerCentre()
        // On the band, 7 dp outside the handle's circle
        val from = controlCentre(R.string.ruler_rotate) + Offset(0f, 23f * resources.displayMetrics.density)
        compose.onRoot().performTouchInput { down(0, from) }
        for (step in 1..8) {
            compose.onRoot().performTouchInput { moveTo(0, pivot + (from - pivot).turned(-32.0 * step / 8)) }
            compose.waitForIdle()
        }
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        assertEquals(listOf(30f), rotations)
    }

    @Test
    fun theControlsAreHitWhereTheyAreDrawnAtAnyAngle() {
        viewState.transformBy(Offset.Zero, Offset.Zero, 1f, 20f)
        var state by mutableStateOf(ready(RulerState(isOn = true)))
        show({ state })
        for (angle in listOf(0f, 45f, 90f, 180f, 270f)) {
            state = ready(RulerState(isOn = true, angleDegrees = angle))
            compose.waitForIdle()
            // 23 dp towards the ticks and away from them, which a circle on the middle line would miss on one side
            for (side in listOf(-23f, 23f)) {
                val off = Offset(0f, side * resources.displayMetrics.density).turned(viewState.rotationDegrees - angle.toDouble())
                val handle = controlCentre(R.string.ruler_rotate) + off
                compose.onRoot().performTouchInput { down(0, handle) }
                compose.waitForIdle()
                assertNotNull("handle at $angle, $side dp", rulerState.twist)
                compose.onRoot().performTouchInput { up(0) }
                compose.waitForIdle()

                val grip = controlCentre(R.string.ruler_move)
                val before = rulerState.centre
                compose.onRoot().performTouchInput {
                    down(0, grip + off)
                    moveBy(0, Offset(6f, 0f))
                    up(0)
                }
                compose.waitForIdle()
                assertTrue("grip at $angle, $side dp", rulerState.centre != before)
            }
        }
        assertTrue(strokes.isEmpty())
        assertTrue(rotations.isEmpty())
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
    fun theRulerMenuTypesAnAngleAndResetsTheRulerToTheMiddle() {
        show(ready(RulerState(isOn = true)))
        val middle = controlCentre(R.string.ruler_move)
        compose.onNodeWithContentDescription(resources.getString(R.string.ruler_actions)).performClick()
        compose.onNodeWithText(resources.getString(R.string.ruler_type_angle)).performClick()
        compose.waitForIdle()
        assertEquals(1, angleClicks)

        compose.onRoot().performTouchInput {
            down(0, middle)
            moveTo(0, middle + Offset(120f, 260f))
            up(0)
        }
        compose.waitForIdle()
        assertTrue((controlCentre(R.string.ruler_move) - middle).getDistance() > 100f)
        compose.onNodeWithContentDescription(resources.getString(R.string.ruler_actions)).performClick()
        compose.onNodeWithText(resources.getString(R.string.ruler_reset)).performClick()
        compose.waitForIdle()
        assertEquals(1, resets)
        assertTrue((controlCentre(R.string.ruler_move) - middle).getDistance() < 3f)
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
        val locked = editState.drawnStroke()!!.points
        assertEquals(2, locked.size)
        val (from, to) = locked
        val degrees = Math.toDegrees(atan2((from.y - to.y).toDouble(), (to.x - from.x).toDouble()))
        assertEquals(30.0, degrees, 0.01)
    }

    @Test
    fun matchAngleDragMeasuresTheLineAndDrawsNothing() = measureWith(EditorTool.Brush)

    // The ruler menu is in every tool's row, so match angle can start with any tool picked
    @Test
    fun matchAngleMeasuresWithSelectPicked() = measureWith(EditorTool.Select)

    @Test
    fun matchAngleMeasuresWithThePointerPicked() = measureWith(EditorTool.Pointer)

    @Test
    fun matchAngleMeasuresWithTheHandPicked() = measureWith(EditorTool.Hand)

    private fun measureWith(tool: EditorTool) {
        show(ready(RulerState(isOn = true, matchingAngle = true)).copy(tool = tool))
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
