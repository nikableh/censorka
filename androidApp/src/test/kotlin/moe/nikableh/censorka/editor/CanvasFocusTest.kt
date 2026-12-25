package moe.nikableh.censorka.editor

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.geometry.ImageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Locate's target view and the glide to it. */
class CanvasFocusTest {
    private val area = Rect(48f, 300f, 1032f, 1900f)
    private val fit = CanvasFit.of(area, ImageSize(3000, 4000))

    private fun CanvasViewState.applied(target: ViewTarget): CanvasViewState =
        apply { runBlocking { withContext(frames()) { glideTo(target) } } }

    @Test
    fun theBoxLandsInTheMiddleAtTwoThirdsOfTheTighterSide() {
        for (rotation in listOf(0f, 30f, -115f)) {
            val view = CanvasViewState()
            view.transformBy(Offset.Zero, Offset(-70f, 120f), zoomChange = 1.4f, rotationChange = rotation)
            val box = Rect(2100f, 600f, 2500f, 700f)
            view.applied(view.focusTarget(box, fit, area))

            val centre = view.outputToScreen(box.center, fit)
            assertEquals("$rotation x", area.center.x, centre.x, 0.5f)
            assertEquals("$rotation y", area.center.y, centre.y, 0.5f)
            assertEquals(rotation, view.rotationDegrees, 0f)
            val corners = listOf(box.topLeft, box.topRight, box.bottomLeft, box.bottomRight).map { view.outputToScreen(it, fit) }
            val across = corners.maxOf { it.x } - corners.minOf { it.x }
            val down = corners.maxOf { it.y } - corners.minOf { it.y }
            assertTrue("$rotation leaves the area", corners.all { area.inflate(0.5f).contains(it) })
            // One side fills exactly two thirds of the area, the other no more
            val filled = maxOf(across / area.width, down / area.height)
            assertEquals("$rotation fill", CanvasViewState.FOCUS_FILL, filled, 0.001f)
        }
    }

    /** Change style's view, which aims above the sheet and not at the middle of the canvas. */
    @Test
    fun theBoxLandsInTheMiddleOfAnAreaOffTheFitsCentre() {
        val above = area.copy(bottom = 800f)
        for (rotation in listOf(0f, 30f, -115f)) {
            val view = CanvasViewState()
            view.transformBy(Offset.Zero, Offset(-70f, 120f), zoomChange = 1.4f, rotationChange = rotation)
            val box = Rect(2100f, 3600f, 2500f, 3900f)
            view.applied(view.focusTarget(box, fit, above))

            val centre = view.outputToScreen(box.center, fit)
            assertEquals("$rotation x", above.center.x, centre.x, 0.5f)
            assertEquals("$rotation y", above.center.y, centre.y, 0.5f)
            val corners = listOf(box.topLeft, box.topRight, box.bottomLeft, box.bottomRight).map { view.outputToScreen(it, fit) }
            assertTrue("$rotation leaves the area", corners.all { above.contains(it) })
        }
    }

    /** Typing moves the view no further than the keyboard makes it. */
    @Test
    fun aSpotIsBroughtInWithTheLeastPan() {
        val clear = area.copy(bottom = 1000f)
        for (rotation in listOf(0f, 30f)) {
            val view = CanvasViewState()
            view.transformBy(Offset.Zero, Offset(-20f, 60f), zoomChange = 1.2f, rotationChange = rotation)
            val under = Rect(400f, 1500f, 500f, 1600f)
            val point = view.screenToOutput(under.center, fit)
            val before = view.target
            view.applied(view.revealTarget(under, fit, clear, zoomChange = 1f))
            assertEquals("$rotation x", under.center.x, view.outputToScreen(point, fit).x, 0.5f)
            assertEquals("$rotation y", clear.bottom - under.height / 2, view.outputToScreen(point, fit).y, 0.5f)
            assertEquals(before.zoom, view.zoom, 0f)

            assertEquals("A spot in the clear moves nothing", view.target, view.revealTarget(under.translate(0f, -600f), fit, clear, 1f))
        }
    }

    @Test
    fun aSpotLargerThanTheAreaSitsInItsMiddleAndZoomsAboutItself() {
        val view = CanvasViewState()
        val spot = Rect(100f, 1200f, 900f, 1700f)
        val point = view.screenToOutput(spot.center, fit)
        val clear = area.copy(bottom = 1000f)
        view.applied(view.revealTarget(spot, fit, clear, zoomChange = 2f))
        assertEquals(2f, view.zoom, 0.001f)
        assertEquals(clear.center.x, view.outputToScreen(point, fit).x, 0.5f)
        assertEquals(clear.center.y, view.outputToScreen(point, fit).y, 0.5f)
    }

    @Test
    fun aGlideToAnUprightViewTurnsTheShorterWay() {
        for ((from, between) in listOf(30f to 0f..30f, -115f to -115f..0f, 350f to 350f..360f, -350f to -360f..-350f)) {
            val view = CanvasViewState()
            view.transformBy(Offset.Zero, Offset(-70f, 120f), zoomChange = 1.4f, rotationChange = from)
            val box = Rect(2100f, 600f, 2500f, 700f)
            val seen = mutableListOf<Float>()
            runBlocking {
                withContext(frames { seen += view.rotationDegrees }) {
                    view.glideTo(view.focusTarget(box, fit, area, rotation = 0f))
                }
            }
            assertTrue("$from went through $seen", seen.all { it in between })
            assertEquals(0f, view.rotationDegrees, 0f)
            assertEquals(area.center.x, view.outputToScreen(box.center, fit).x, 0.5f)
            assertEquals(area.center.y, view.outputToScreen(box.center, fit).y, 0.5f)
        }
    }

    @Test
    fun zoomStaysWithinItsLimits() {
        val view = CanvasViewState()
        assertEquals(CanvasViewState.MAX_ZOOM, view.focusTarget(Rect(10f, 10f, 10.5f, 10.5f), fit, area).zoom, 0f)
        assertEquals(CanvasViewState.MIN_ZOOM, view.focusTarget(Rect(0f, 0f, 90_000f, 120_000f), fit, area).zoom, 0f)
    }

    @Test
    fun aFingerDuringTheGlideTakesOver() {
        val view = CanvasViewState()
        val target = view.focusTarget(Rect(100f, 100f, 200f, 200f), fit, area)
        var afterFinger = 0f
        runBlocking {
            withContext(
                frames { frame ->
                    if (frame == 4) {
                        view.transformBy(Offset.Zero, Offset(10f, 0f), zoomChange = 1.1f, rotationChange = 0f)
                        afterFinger = view.zoom
                    }
                },
            ) { view.glideTo(target) }
        }
        assertTrue(afterFinger > 1f)
        assertEquals(afterFinger, view.zoom, 0f)
        assertTrue(view.zoom < target.zoom)
    }

    /** A frame every 16 ms, calling [onFrame] with the frame's number before the animation sees it. */
    private fun frames(before: (Int) -> Unit = {}): MonotonicFrameClock =
        object : MonotonicFrameClock {
            private var frame = 0

            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                frame++
                before(frame)
                return onFrame(frame * FRAME_NANOS)
            }
        }

    private companion object {
        const val FRAME_NANOS = 16_000_000L
    }
}
