package moe.nikableh.censorka.domain.geometry

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
