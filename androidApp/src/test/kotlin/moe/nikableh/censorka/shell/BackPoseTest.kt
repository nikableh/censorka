package moe.nikableh.censorka.shell

import androidx.compose.ui.geometry.Size
import androidx.navigationevent.NavigationEvent
import moe.nikableh.censorka.theme.ScreenMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The back gesture places screens where WM Shell's cross-activity animation does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackPoseTest {
    private val size = Size(1080f, 2400f)
    private val margin = 24f
    private val shift = 288f

    private fun BackPose.right() = size.width / 2 + x + size.width * scale / 2

    @Test
    fun nothingMovesAtTheStart() {
        assertEquals(BackPose(), leavingPose(0f, NavigationEvent.EDGE_LEFT, 0f, size, margin))
        assertEquals(BackPose(x = -shift), arrivingPose(0f, 0f, size, shift, margin))
    }

    @Test
    fun aSwipeFromTheLeftEndsMarginFromTheRightEdge() {
        val pose = leavingPose(1f, NavigationEvent.EDGE_LEFT, 0f, size, margin)
        assertEquals(ScreenMotion.BACK_SCALE, pose.scale, 1e-4f)
        assertEquals(size.width - margin, pose.right(), 0.5f)
    }

    @Test
    fun aSwipeFromTheRightStaysCentred() {
        val pose = leavingPose(1f, NavigationEvent.EDGE_RIGHT, 0f, size, margin)
        assertEquals(ScreenMotion.BACK_SCALE, pose.scale, 1e-4f)
        assertEquals(0f, pose.x, 0f)
    }

    @Test
    fun progressMovesOnTheBackGestureCurve() {
        // BackGestureInterpolator, a cubic of (0.1, 0.1) and (0, 1), is at 0.895 half way
        val pose = leavingPose(0.5f, NavigationEvent.EDGE_RIGHT, 0f, size, margin)
        val eased = (1 - pose.scale) / (1 - ScreenMotion.BACK_SCALE)
        assertTrue("$eased", eased in 0.89f..0.9f)
    }

    @Test
    fun theScreenUnderShrinksInStep() {
        val leaving = leavingPose(0.6f, NavigationEvent.EDGE_LEFT, 0f, size, margin)
        val arriving = arrivingPose(0.6f, 0f, size, shift, margin)
        assertEquals(leaving.scale, arriving.scale, 0f)
        assertEquals(-shift, arriving.x, 0f)
    }

    @Test
    fun aDragUpOrDownNeverPassesTheMargin() {
        val pose = leavingPose(1f, NavigationEvent.EDGE_LEFT, -5000f, size, margin)
        val top = size.height / 2 + pose.y - size.height * pose.scale / 2
        assertEquals(margin, top, 0.5f)
        assertEquals(0f, leavingPose(1f, NavigationEvent.EDGE_LEFT, 0f, size, margin).y, 0f)
    }

    @Test
    fun afterReleaseTheLeavingScreenFadesIn90MsAndMovesOn() {
        val from = leavingPose(0.6f, NavigationEvent.EDGE_LEFT, 0f, size, margin)
        assertEquals(1f, leavingAfterRelease(from, 0f, size, shift).alpha, 0f)
        assertEquals(0f, leavingAfterRelease(from, 90f / ScreenMotion.BACK_RELEASE_MILLIS, size, shift).alpha, 1e-4f)
        val end = leavingAfterRelease(from, 1f, size, shift)
        val left = from.x + size.width * (1 - from.scale) / 2
        assertEquals(1f, end.scale, 1e-4f)
        assertEquals(left + shift, end.x, 0.5f)
    }

    @Test
    fun afterReleaseTheScreenUnderFillsTheDisplay() {
        val from = arrivingPose(0.6f, 300f, size, shift, margin)
        assertEquals(from, arrivingAfterRelease(from, 0f))
        val end = arrivingAfterRelease(from, 1f)
        assertEquals(1f, end.scale, 1e-4f)
        assertEquals(0f, end.x, 1e-3f)
        assertEquals(0f, end.y, 1e-3f)
    }
}
