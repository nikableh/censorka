package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Strokes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the magnifiers of frames 16 and 34 go, in dp: a reach of 85, the eyedropper with 38 for its readout. */
class MagnifierTest {
    private val portrait = Size(390f, 844f)
    private val landscape = Size(844f, 390f)

    /** What the side panel leaves of the narrowest window that has one. */
    private val besideThePanel = Size(360f, 360f)

    @Test
    fun itSitsAboveTheFingerAndBelowItNearTheTop() {
        assertEquals(Offset(190f, 175f), magnifierCentre(Offset(190f, 319f), BRUSH, REACH, TOP, portrait))
        assertEquals(Offset(190f, 304f), magnifierCentre(Offset(190f, 160f), BRUSH, REACH, TOP, portrait))
    }

    @Test
    fun itStaysWholeWithTheFingerAnywhereUnderTheStatusBar() {
        for (canvas in listOf(portrait, landscape, besideThePanel)) {
            for (x in 0..canvas.width.toInt() step 5) {
                for (y in TOP.toInt()..canvas.height.toInt() step 5) {
                    val touch = Offset(x.toFloat(), y.toFloat())
                    assertWhole(touch, canvas, magnifierCentre(touch, BRUSH, REACH, TOP, canvas), readout = 0f)
                    assertWhole(touch, canvas, magnifierCentre(touch, EYEDROPPER, REACH, TOP, canvas, READOUT), READOUT)
                }
            }
        }
    }

    @Test
    fun theBrushMagnifierEnlargesASmallBrushTwoAndAHalfTimes() {
        assertEquals(2.5f, brushMagnifierZoom(brushScreenWidth = 10f, radius = RADIUS, inset = INSET), 0f)
        assertEquals(2.5f, brushMagnifierZoom(brushScreenWidth = 0f, radius = RADIUS, inset = INSET), 0f)
    }

    @Test
    fun theBrushMagnifierHidesOnceItWouldShowTheBrushNoLarger() {
        with(Density(1f)) {
            // The magnifier can show a brush 75 dp wide, so one that wide on screen gains nothing from it
            val widest = (ComponentSizes.magnifierDiameter - brushMagnifierInset * 2).toPx()
            assertTrue(brushMagnifierShows(0f))
            assertTrue(brushMagnifierShows(widest - 0.1f))
            assertFalse(brushMagnifierShows(widest))
            assertFalse(brushMagnifierShows(widest + 0.1f))
        }
        // The brush width comes in pixels
        with(Density(3f)) {
            assertTrue(brushMagnifierShows(74.9.dp.toPx()))
            assertFalse(brushMagnifierShows(75.1.dp.toPx()))
        }
    }

    @Test
    fun theWholeBrushOutlineStaysInsideTheBrushMagnifier() {
        for (width in 1..3000) {
            val zoom = brushMagnifierZoom(width.toFloat(), RADIUS, INSET)
            assertTrue("width $width at $zoom", zoom <= 2.5f && width * zoom / 2 + INSET <= RADIUS + 1e-3f)
        }
    }

    @Test
    fun aWideBrushOutlineTakesAtMostHalfTheBrushMagnifier() {
        val diameter = ComponentSizes.magnifierDiameter.value
        val inset = brushMagnifierInset.value
        for (width in 1..3000) {
            val zoom = brushMagnifierZoom(width.toFloat(), diameter / 2, inset)
            // The ink ring is the outermost line, centred one keyline outside the brush's edge
            val outline = width * zoom / 2 + Strokes.overlayKeyline.value + Strokes.hairline.value / 2
            assertTrue("width $width at $zoom", zoom <= 2.5f && outline * 2 <= diameter / 2 + 1e-3f)
        }
        // 160 dp less 42.5 dp each side leaves 75 dp for the brush, so 30 dp is the widest shown at the full 2.5
        assertEquals(75f, diameter - inset * 2, 1e-4f)
        assertEquals(2.5f, brushMagnifierZoom(30f, diameter / 2, inset), 1e-4f)
        assertEquals(1f, brushMagnifierZoom(75f, diameter / 2, inset), 1e-4f)
    }

    @Test
    fun theBrushMagnifiersCircleStands64DpAboveTheFinger() {
        assertEquals(64f, ComponentSizes.magnifierOffset.value - ComponentSizes.magnifierDiameter.value / 2, 0f)
        assertEquals(16f, ComponentSizes.magnifierOffsetWithReadout.value - ComponentSizes.magnifierOffset.value, 0f)
    }

    /** The pixel the finger is on lies in the middle of the magnifier, so the patch reaches half a pixel less on one side. */
    @Test
    fun theEyedroppersPatchFillsItsMagnifierAtAnyAngle() {
        val patch = ColourPatch.rectAround(IntOffset(100, 100))
        val reach = ComponentSizes.magnifierDiameter / 2 / ComponentSizes.eyedropperCell
        for (side in listOf(100.5f - patch.left, patch.right - 100.5f, 100.5f - patch.top, patch.bottom - 100.5f)) {
            assertTrue("$side of $reach", side >= reach)
        }
    }

    private fun assertWhole(
        touch: Offset,
        canvas: Size,
        centre: Offset,
        readout: Float,
    ) {
        val shown = Rect(centre.x - REACH, centre.y - REACH, centre.x + REACH, centre.y + REACH + readout)
        val at = "finger $touch, magnifier $shown in $canvas"
        assertTrue(at, shown.left >= 0f && shown.top >= TOP && shown.right <= canvas.width && shown.bottom <= canvas.height)
        assertTrue(at, (centre - touch).getDistance() > REACH)
    }

    private companion object {
        const val REACH = 85f
        const val READOUT = 38f
        const val BRUSH = 144f
        const val EYEDROPPER = 160f
        const val TOP = 44f
        const val RADIUS = 80f
        const val INSET = 12f
    }
}
