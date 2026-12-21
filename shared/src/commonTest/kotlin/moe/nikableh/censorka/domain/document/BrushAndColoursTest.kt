package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrushAndColoursTest {
    @Test
    fun aBrushIsAShareOfTheImagesShorterSide() {
        val brush = Brush(sizePercent = 10f)
        assertEquals(108f, brush.imageWidth(ImageSize(1080, 1920)), 0.001f)
        assertEquals(600f, brush.imageWidth(ImageSize(8000, 6000)), 0.001f)
    }

    @Test
    fun aStrokeIsNeverUnderOnePixel() {
        assertEquals(1f, Brush(sizePercent = 1f).imageWidth(ImageSize(50, 50)))
        assertEquals(1f, Brush(sizePercent = 5f).imageWidth(ImageSize(0, 0)))
        assertEquals(1f, Brush(sizePercent = Float.NaN).imageWidth(ImageSize(100, 100)))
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
    fun theSliderAndTheTypedSizeWorkInWholeImagePixels() {
        val image = ImageSize(1080, 1920)
        assertEquals(11..540, Brush.imageWidths(image))
        for (pixels in listOf(11, 37, 540)) assertEquals(pixels.toFloat(), Brush().withImageWidth(pixels, image).imageWidth(image), 0.001f)
        assertEquals(37f, Brush(sizePercent = 3.4f).inWholePixels(image).imageWidth(image), 0.001f)
        assertEquals(50f, Brush().withImageWidth(5000, image).sizePercent)
        // Too small an image for a tenth of a pixel to mean anything
        assertEquals(1..1, Brush.imageWidths(ImageSize(2, 2)))
        assertEquals(1..25, Brush.imageWidths(ImageSize(50, 50)))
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
