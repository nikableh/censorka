package moe.nikableh.censorka.domain.export

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.SizeSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResizeTest {
    private val photo = ImageSize(3024, 4032)
    private val cropped = ImageSize(1000, 500)

    private fun Resize?.on(
        image: ImageSize,
        format: ExportFormat = ExportFormat.Jpeg,
    ) = sizeFor(image, format)

    @Test
    fun eachChoiceKeepsWhatWasTypedAfterACrop() {
        assertEquals(photo, null.on(photo))
        assertEquals(cropped, null.on(cropped))
        assertEquals(ImageSize(1512, 2016), Resize.Percent(50).on(photo))
        assertEquals(ImageSize(500, 250), Resize.Percent(50).on(cropped))
        val width = Resize.Side(SizeSide.Width, 1200)
        assertEquals(ImageSize(1200, 1600), width.on(photo))
        assertEquals(ImageSize(1200, 600), width.on(cropped))
        assertEquals(ImageSize(900, 1200), Resize.Side(SizeSide.Height, 1200).on(photo))
        val exact = Resize.Exact(ImageSize(800, 900))
        assertEquals(ImageSize(800, 900), exact.on(photo))
        assertEquals(ImageSize(800, 900), exact.on(cropped))
    }

    @Test
    fun enlargingStopsAtFourTimesAndAtFiftyMegapixels() {
        assertEquals(1..400, ResizeLimits(cropped, ExportFormat.Jpeg).percents)
        assertEquals(1..4000, ResizeLimits(cropped, ExportFormat.Jpeg).range(SizeSide.Width))
        assertEquals(1..202, ResizeLimits(photo, ExportFormat.Jpeg).percents)
        assertEquals(ImageSize(6108, 8145), Resize.Percent(400).on(photo), "202%, the largest whole one")
        assertEquals(ImageSize(4000, 2000), Resize.Side(SizeSide.Width, 9000).on(cropped))
        assertEquals(ImageSize(4000, 2000), Resize.Exact(ImageSize(9000, 9000)).on(cropped))
        assertTrue(Resize.Exact(ImageSize(12_000, 16_000)).on(photo).pixels in 49_900_000..50_000_000)
        assertEquals(1..12_096, ResizeLimits(photo, ExportFormat.Jpeg).range(SizeSide.Width, other = 100))
        assertEquals(1..5000, ResizeLimits(photo, ExportFormat.Jpeg).range(SizeSide.Width, other = 10_000))
    }

    @Test
    fun anImageLargerThanTheLimitsKeepsItsOwnSizeAndCanShrink() {
        val huge = ImageSize(12_000, 9_000)
        assertEquals(1..100, ResizeLimits(huge, ExportFormat.Jpeg).percents)
        assertEquals(1..12_000, ResizeLimits(huge, ExportFormat.Jpeg).range(SizeSide.Width))
        assertEquals(huge, Resize.Percent(100).on(huge))
        assertEquals(ImageSize(6_000, 4_500), Resize.Percent(50).on(huge))
    }

    @Test
    fun aLongScreenshotStopsAtTheLongestSideOfTheFormat() {
        val screenshot = ImageSize(500, 10_000)
        assertEquals(16_300, Resize.Percent(400).on(screenshot, ExportFormat.Webp).height)
        assertEquals(1..163, ResizeLimits(screenshot, ExportFormat.Webp).percents)
        assertEquals(1..316, ResizeLimits(screenshot, ExportFormat.Png).percents)
        assertEquals(1..100, ResizeLimits(ImageSize(500, 20_000), ExportFormat.Webp).percents)
    }

    @Test
    fun nothingShrinksBelowOnePixel() {
        assertEquals(ImageSize(1, 1), Resize.Percent(1).on(ImageSize(3, 40)))
        assertEquals(ImageSize(1, 13), Resize.Side(SizeSide.Width, 1).on(ImageSize(3, 40)))
        assertEquals(ImageSize(1, 5), Resize.Side(SizeSide.Height, 5).on(ImageSize(3, 4000)))
    }

    @Test
    fun aStretchedSizeHasNoPercentage() {
        assertEquals(100, photo.percentOf(photo))
        assertEquals(33, ImageSize(1000, 1333).percentOf(photo))
        assertEquals(1, ImageSize(1, 1).percentOf(photo))
        assertNull(ImageSize(1000, 1000).percentOf(photo))
        for (percent in ResizeLimits(photo, ExportFormat.Jpeg).percents) {
            assertEquals(percent, Resize.Percent(percent).on(photo).percentOf(photo))
        }
    }
}
