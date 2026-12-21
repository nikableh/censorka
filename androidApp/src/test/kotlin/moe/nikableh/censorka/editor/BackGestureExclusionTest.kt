package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import moe.nikableh.censorka.domain.geometry.CropGrab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The areas where system back gives way to a drag, and what that drag takes on a small crop frame. */
class BackGestureExclusionTest {
    @Test
    fun aTallCropFrameExcludesItsHandlesWithinAndroidsLimit() {
        val frame = Rect(16f, 100f, 396f, 700f)
        val rects = cropExclusions(frame, reach = 24f, maxHeight = 200f)
        for (handle in listOf(frame.topLeft, frame.centerLeft, frame.bottomLeft, frame.topRight, frame.centerRight, frame.bottomRight)) {
            assertEquals(1, rects.count { it.contains(handle) })
        }
        assertTrue(rects.filter { it.contains(Offset(frame.left, it.center.y)) }.sumOf { it.height.toDouble() } <= 200.0)
    }

    @Test
    fun aShortCropFrameExcludesItsWholeSides() {
        val rects = cropExclusions(Rect(16f, 100f, 396f, 250f), reach = 24f, maxHeight = 200f)
        assertEquals(listOf(Rect(-8f, 76f, 40f, 274f), Rect(372f, 76f, 420f, 274f)), rects)
    }

    @Test
    fun anImageExcludesTheMiddleOfItsVisiblePart() {
        val area = Rect(16f, 100f, 396f, 700f)
        assertEquals(Rect(-8f, 300f, 420f, 450f), imageExclusion(Rect(16f, 300f, 396f, 450f), area, 24f, 200f))
        assertEquals(Rect(-1024f, 300f, 1024f, 500f), imageExclusion(Rect(-1000f, -900f, 1000f, 2000f), area, 24f, 200f))
    }

    @Test
    fun everyHandleOfASmallCropFrameCanBeGrabbed() {
        val frame = Rect(100f, 100f, 165f, 146f)
        val at = { x: Float, y: Float -> cropGrab(frame, Offset(x, y), reach = 24f) }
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
