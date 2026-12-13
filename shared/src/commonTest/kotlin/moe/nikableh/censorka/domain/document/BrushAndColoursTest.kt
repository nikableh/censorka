package moe.nikableh.censorka.domain.document

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrushAndColoursTest {
    @Test
    fun aBrushCoversTheSameShareOfTheScreenOnEveryImage() {
        val brush = Brush(sizePercent = 10f)
        // A 1080 px screenshot and an 8000 px photo, each fitted to a screen 400 dp wide
        for (imageWidth in listOf(1080f, 8000f)) {
            val viewScale = 400f / imageWidth
            assertEquals(40f, brush.imageWidth(viewScale, screenShortSide = 400f) * viewScale, 0.001f, "$imageWidth")
        }
    }

    @Test
    fun zoomingInGivesAFinerStrokeAndNeverUnderOnePixel() {
        val brush = Brush(sizePercent = 6f)
        assertEquals(12f, brush.imageWidth(2f, screenShortSide = 400f), 0.001f)
        assertEquals(6f, brush.imageWidth(4f, screenShortSide = 400f), 0.001f)
        assertEquals(1f, brush.imageWidth(1000f, screenShortSide = 400f))
        assertEquals(1f, brush.imageWidth(0f, screenShortSide = 400f))
        assertEquals(1f, brush.imageWidth(Float.NaN, screenShortSide = 400f))
    }

    @Test
    fun theSizeSliderRunsFromTheMinimumToTheMaximumAndBack() {
        val scale = Brush.sizeScale
        assertEquals(scale.min, scale.valueAt(0f))
        assertEquals(scale.max, scale.valueAt(1f), 0.01f)
        assertEquals(scale.max, scale.valueAt(7f), 0.01f)
        assertEquals(scale.min, scale.valueAt(Float.NaN))
        for (percent in listOf(1f, 3f, 5f, 20f, 50f)) {
            assertTrue(abs(scale.valueAt(scale.position(percent)) - percent) < percent * 1e-4f, "$percent")
        }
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
        assertEquals(22f, Brush(20f).stepped(larger = true).sizePercent)
        assertEquals(18f, Brush(20f).stepped(larger = false).sizePercent)
        assertEquals(3f, Brush(2f).stepped(larger = true).sizePercent)
        assertEquals(1f, Brush(1f).stepped(larger = false).sizePercent)
        assertEquals(50f, Brush(49f).stepped(larger = true).sizePercent)
    }
}
