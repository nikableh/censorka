package moe.nikableh.censorka.domain.document

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrushAndColoursTest {
    @Test
    fun aBrushWithoutAFixedSizeIsAlreadyInImagePixels() {
        assertEquals(24f, Brush(width = 24f).imageWidth(viewScale = 8f))
    }

    @Test
    fun aFixedSizeBrushDividesByTheViewScaleAndNeverGoesUnderOnePixel() {
        val brush = Brush(width = 24f, fixedSizeOnScreen = true)
        assertEquals(12f, brush.imageWidth(2f))
        assertEquals(1f, brush.imageWidth(1000f))
        assertEquals(24f, brush.imageWidth(0f))
        assertEquals(24f, brush.imageWidth(Float.POSITIVE_INFINITY))
    }

    @Test
    fun theWidthSliderRunsFromTheMinimumToTheMaximumAndBack() {
        assertEquals(Brush.MIN_WIDTH, Brush.widthScale.valueAt(0f))
        assertTrue(abs(Brush.widthScale.valueAt(1f) - Brush.MAX_WIDTH) < 0.01f)
        for (width in listOf(1f, 3f, 24f, 150f, 400f)) {
            assertTrue(abs(Brush.widthScale.valueAt(Brush.widthScale.position(width)) - width) < width * 1e-4f, "$width")
        }
        assertEquals(Brush.MAX_WIDTH, Brush.widthScale.valueAt(7f), 0.01f)
    }

    @Test
    fun recentColoursPutTheNewestFirstAndSkipTheFixedSwatches() {
        assertEquals(listOf(0x123456), RecentColours.add(emptyList(), 0x123456))
        assertEquals(listOf(0x654321, 0x123456), RecentColours.add(listOf(0x123456), 0x654321))
        assertEquals(listOf(0x123456, 0x654321), RecentColours.add(listOf(0x654321, 0x123456), 0x123456))
        assertEquals(listOf(0x3, 0x2), RecentColours.add(listOf(0x2, 0x1), 0x3))
        assertEquals(listOf(0x123456), RecentColours.add(listOf(0x123456), PaletteColour.Grey.rgb))
        assertEquals(listOf(0x123456), RecentColours.add(emptyList(), 0xFF123456.toInt()))
    }

    @Test
    fun aKeyStepIsATenthAndAtLeastOne() {
        assertEquals(26f, Brush(24f).stepped(larger = true).width)
        assertEquals(22f, Brush(24f).stepped(larger = false).width)
        assertEquals(3f, Brush(2f).stepped(larger = true).width)
        assertEquals(1f, Brush(1f).stepped(larger = false).width)
        assertEquals(400f, Brush(390f).stepped(larger = true).width)
    }
}
