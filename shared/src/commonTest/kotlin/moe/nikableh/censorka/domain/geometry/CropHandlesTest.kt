package moe.nikableh.censorka.domain.geometry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a finger on the crop frame takes. */
class CropHandlesTest {
    @Test
    fun everyHandleOfASmallCropFrameCanBeGrabbed() {
        val frame = Rect(100f, 100f, 165f, 146f)
        val at = { x: Float, y: Float -> cropGrab(frame, Point(x, y), reach = 24f) }
        assertEquals(CropGrab.TopLeft, at(100f, 100f))
        assertEquals(CropGrab.Top, at(132f, 98f))
        assertEquals(CropGrab.TopRight, at(165f, 100f))
        assertEquals(CropGrab.Right, at(167f, 123f))
        assertEquals(CropGrab.BottomRight, at(165f, 146f))
        assertEquals(CropGrab.Bottom, at(132f, 148f))
        assertEquals(CropGrab.BottomLeft, at(100f, 146f))
        assertEquals(CropGrab.Left, at(98f, 123f))
        assertEquals(CropGrab.Move, at(132f, 123f))
        assertEquals(null, at(60f, 123f))
    }

    @Test
    fun aSideCanBeGrabbedAnywhereBetweenItsCorners() {
        val frame = Rect(100f, 100f, 900f, 1300f)
        for (along in listOf(130f, 300f, 700f, 1100f, 1270f)) {
            assertEquals(CropGrab.Left, cropGrab(frame, Point(90f, along), reach = 24f))
            assertEquals(CropGrab.Right, cropGrab(frame, Point(910f, along), reach = 24f))
        }
        for (along in listOf(130f, 300f, 700f, 870f)) {
            assertEquals(CropGrab.Top, cropGrab(frame, Point(along, 90f), reach = 24f))
            assertEquals(CropGrab.Bottom, cropGrab(frame, Point(along, 1310f), reach = 24f))
        }
    }

    @Test
    fun aHandleIsInTheMiddleOfASideThatShowsWhole() {
        assertEquals(386f..414f, cropSideHandle(100f, 700f, 0f, 1000f, reach = 24f, length = 28f))
        // A short side keeps its handle to a third
        assertEquals(20f..40f, cropSideHandle(0f, 60f, 0f, 1000f, reach = 24f, length = 28f))
    }

    @Test
    fun aHandleIsInTheMiddleOfWhatShowsOfItsSide() {
        assertEquals(486f..514f, cropSideHandle(-3000f, 5000f, 0f, 1000f, reach = 24f, length = 28f))
        // One corner shows, and its reach ends at 824
        assertEquals(398f..426f, cropSideHandle(-3000f, 848f, 0f, 1000f, reach = 24f, length = 28f))
    }

    @Test
    fun aHandleNeverLiesWhereACornerIsGrabbed() {
        for (end in 1..2000) {
            val frame = Rect(-500f, 100f, end.toFloat(), 1000f)
            val handle = cropSideHandle(frame.left, frame.right, 0f, 1000f, reach = 24f, length = 28f) ?: continue
            for (x in listOf(handle.start + 0.01f, handle.endInclusive - 0.01f)) {
                assertTrue(x in 0f..1000f, "$end")
                assertEquals(CropGrab.Top, cropGrab(frame, Point(x, 98f), reach = 24f), "$end")
            }
        }
    }

    @Test
    fun aSideOffScreenOrWithOnlyItsCornerShowingHasNoHandle() {
        assertNull(cropSideHandle(1200f, 2000f, 0f, 1000f, reach = 24f, length = 28f))
        assertNull(cropSideHandle(-900f, 20f, 0f, 1000f, reach = 24f, length = 28f))
    }
}
