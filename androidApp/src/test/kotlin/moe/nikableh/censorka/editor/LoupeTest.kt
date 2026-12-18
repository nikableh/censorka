package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the loupes of frames 16 and 34 go, in dp: a reach of 69, the eyedropper with 38 for its readout. */
class LoupeTest {
    private val portrait = Size(390f, 844f)
    private val landscape = Size(844f, 390f)

    @Test
    fun itSitsAboveTheFingerAndBelowItNearTheTop() {
        assertEquals(Offset(190f, 215f), loupeCentre(Offset(190f, 319f), BRUSH, REACH, TOP, portrait))
        assertEquals(Offset(190f, 264f), loupeCentre(Offset(190f, 160f), BRUSH, REACH, TOP, portrait))
    }

    @Test
    fun itStaysWholeWithTheFingerAnywhereUnderTheStatusBar() {
        for (canvas in listOf(portrait, landscape)) {
            for (x in 0..canvas.width.toInt() step 5) {
                for (y in TOP.toInt()..canvas.height.toInt() step 5) {
                    val touch = Offset(x.toFloat(), y.toFloat())
                    assertWhole(touch, canvas, loupeCentre(touch, BRUSH, REACH, TOP, canvas), readout = 0f)
                    assertWhole(touch, canvas, loupeCentre(touch, EYEDROPPER, REACH, TOP, canvas, READOUT), READOUT)
                }
            }
        }
    }

    @Test
    fun theBrushLoupeMagnifiesASmallBrushTwoAndAHalfTimes() {
        assertEquals(2.5f, brushLoupeZoom(brushScreenWidth = 10f, radius = RADIUS, inset = INSET), 0f)
        assertEquals(2.5f, brushLoupeZoom(brushScreenWidth = 0f, radius = RADIUS, inset = INSET), 0f)
    }

    @Test
    fun theBrushLoupeZoomsOutBelowOneForAHugeBrush() {
        assertEquals(104f / 600f, brushLoupeZoom(brushScreenWidth = 600f, radius = RADIUS, inset = INSET), 1e-6f)
    }

    @Test
    fun theWholeBrushOutlineStaysInsideTheBrushLoupe() {
        for (width in 1..3000) {
            val zoom = brushLoupeZoom(width.toFloat(), RADIUS, INSET)
            assertTrue("width $width at $zoom", zoom <= 2.5f && width * zoom / 2 + INSET <= RADIUS + 1e-3f)
        }
    }

    private fun assertWhole(
        touch: Offset,
        canvas: Size,
        centre: Offset,
        readout: Float,
    ) {
        val shown = Rect(centre.x - REACH, centre.y - REACH, centre.x + REACH, centre.y + REACH + readout)
        val at = "finger $touch, loupe $shown in $canvas"
        assertTrue(at, shown.left >= 0f && shown.top >= TOP && shown.right <= canvas.width && shown.bottom <= canvas.height)
        assertTrue(at, (centre - touch).getDistance() > REACH)
    }

    private companion object {
        const val REACH = 69f
        const val READOUT = 38f
        const val BRUSH = 104f
        const val EYEDROPPER = 120f
        const val TOP = 44f
        const val RADIUS = 64f
        const val INSET = 12f
    }
}
