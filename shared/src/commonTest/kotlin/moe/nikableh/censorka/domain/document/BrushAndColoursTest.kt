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
        val scale = Brush.widthScale(ImageSize(3000, 4000))
        assertEquals(1f, scale.valueAt(0f))
        assertEquals(1500f, scale.valueAt(1f), 0.01f)
        assertEquals(1500f, scale.valueAt(7f), 0.01f)
        assertEquals(1f, scale.valueAt(Float.NaN))
        for (pixels in listOf(1f, 2f, 30f, 150f, 1500f)) {
            assertTrue(abs(scale.valueAt(scale.position(pixels)) - pixels) < pixels * 1e-4f, "$pixels")
        }
    }

    @Test
    fun theSizeSliderOfAnImageWithOneSizeStaysAtItsStart() {
        val scale = Brush.widthScale(ImageSize(2, 2))
        assertEquals(0f, scale.position(1f))
        assertEquals(1f, scale.valueAt(1f))
    }

    @Test
    fun theSliderAndTheTypedSizeWorkInWholeImagePixels() {
        val image = ImageSize(1080, 1920)
        assertEquals(1..540, Brush.imageWidths(image))
        assertEquals(1..6000, Brush.imageWidths(ImageSize(12000, 16000)))
        for (pixels in listOf(
            1,
            2,
            11,
            37,
            540,
        )) {
            assertEquals(pixels.toFloat(), Brush().withImageWidth(pixels, image).imageWidth(image), 0.001f)
        }
        assertEquals(50f, Brush().withImageWidth(5000, image).sizePercent)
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
    fun aKeyStepIsATenthAndAtLeastOnePixel() {
        val image = ImageSize(1080, 1920)

        fun step(
            from: Int,
            larger: Boolean,
        ) = Brush().withImageWidth(from, image).stepped(larger, image).imageWidth(image)
        assertEquals(220f, step(200, larger = true), 0.001f)
        assertEquals(180f, step(200, larger = false), 0.001f)
        assertEquals(2f, step(1, larger = true), 0.001f)
        assertEquals(1f, step(2, larger = false), 0.001f)
        assertEquals(1f, step(1, larger = false), 0.001f)
        assertEquals(540f, step(530, larger = true), 0.001f)
    }
}
