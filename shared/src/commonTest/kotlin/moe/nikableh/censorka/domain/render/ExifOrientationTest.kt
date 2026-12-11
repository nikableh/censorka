package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.test.Test
import kotlin.test.assertEquals

class ExifOrientationTest {
    private val stored = Pixels(5, 3, IntArray(15) { it })

    private fun crop(
        pixels: Pixels,
        rect: PixelRect,
    ) = Pixels(
        rect.width,
        rect.height,
        IntArray(rect.width * rect.height) { i ->
            pixels[
                rect.left + i % rect.width, rect.top +
                    i / rect.width,
            ]
        },
    )

    @Test
    fun turnsTheStoredGridTheWayViewersShowIt() {
        // Stored top left is 0 and top right is 4
        val rotate90 = ExifOrientation.Rotate90.toOriented(stored)
        assertEquals(ImageSize(3, 5), ImageSize(rotate90.width, rotate90.height))
        assertEquals(0, rotate90[2, 0])
        assertEquals(4, rotate90[2, 4])
        val rotate270 = ExifOrientation.Rotate270.toOriented(stored)
        assertEquals(0, rotate270[0, 4])
        assertEquals(4, ExifOrientation.FlipHorizontal.toOriented(stored)[0, 0])
        assertEquals(14, ExifOrientation.Rotate180.toOriented(stored)[0, 0])
        assertEquals(10, ExifOrientation.FlipVertical.toOriented(stored)[0, 0])
        assertEquals(4, ExifOrientation.Transpose.toOriented(stored)[0, 4])
        assertEquals(14, ExifOrientation.Transverse.toOriented(stored)[0, 0])
    }

    @Test
    fun aStoredRegionTurnsIntoTheSameRegionOfTheTurnedImage() {
        for (orientation in ExifOrientation.entries) {
            val whole = orientation.toOriented(stored)
            val size = orientation.orientedSize(ImageSize(stored.width, stored.height))
            assertEquals(size, ImageSize(whole.width, whole.height))
            for (rect in listOf(PixelRect(1, 1, 2, 2), PixelRect(0, 2, size.width, 1), PixelRect(size.width - 1, 0, 1, size.height))) {
                val storedRect = orientation.storedRect(rect, ImageSize(stored.width, stored.height))
                val region = orientation.toOriented(crop(stored, storedRect))
                assertEquals(crop(whole, rect).argb.toList(), region.argb.toList(), "$orientation $rect")
            }
        }
    }

    @Test
    fun unknownExifValuesReadAsNormal() {
        assertEquals(ExifOrientation.Rotate90, ExifOrientation.fromExif(6))
        assertEquals(ExifOrientation.Normal, ExifOrientation.fromExif(0))
        assertEquals(ExifOrientation.Normal, ExifOrientation.fromExif(9))
    }
}
