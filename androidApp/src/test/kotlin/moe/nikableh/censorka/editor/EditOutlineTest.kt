package moe.nikableh.censorka.editor

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import org.junit.Assert.assertEquals
import org.junit.Test

/** Frame 10's outline on a freehand stroke, which holds the same box as the numbers of the adjust panel. */
class EditOutlineTest {
    private val size = ImageSize(400, 300)
    private val curve = listOf(Point(100f, 100f), Point(150f, 130f), Point(200f, 130f), Point(250f, 100f))

    @Test
    fun aCurvedStrokeIsOutlinedAtItsAdjustBox() {
        val transforms = listOf(ImageTransform(), ImageTransform(straightenDegrees = 20f), ImageTransform(quarterTurns = 1))
        for (transform in transforms) {
            for (caps in EndCaps.entries) {
                val stroke = LayerShape.Stroke(curve, width = 40f, tip = TipShape.Square, caps = caps)
                val corners = editOutline(stroke, Document(size, transform), gap = 0f)!!.corners
                assertSame(stroke.shownBounds(size, transform)!!, Rect.of(corners.map { sourceToOutput(it, size, transform) }))
            }
        }
    }

    @Test
    fun flatCapsEndTheOutlineAtTheStrokesEnds() {
        val level = listOf(Point(100f, 100f), Point(150f, 100f), Point(200f, 140f), Point(250f, 140f))
        val stroke = LayerShape.Stroke(level, width = 40f, tip = TipShape.Square, caps = EndCaps.Flat)
        assertSame(Rect(100f, 80f, 250f, 160f), Rect.of(editOutline(stroke, Document(size), gap = 0f)!!.corners))
    }

    private fun assertSame(
        expected: Rect,
        actual: Rect,
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE)
        assertEquals(expected.top, actual.top, TOLERANCE)
        assertEquals(expected.right, actual.right, TOLERANCE)
        assertEquals(expected.bottom, actual.bottom, TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
