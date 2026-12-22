package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FlattenedRegionReaderTest {
    private val size = ImageSize(200, 160)

    /** Red grows to the right and green downwards, so a pixel tells where in the photo it came from. */
    private val photo =
        Pixels(
            size.width,
            size.height,
            IntArray(size.width * size.height) { i ->
                OPAQUE or (i % size.width shl 16) or
                    (i / size.width shl 8)
            },
        )
    private val page = PageCorners(Point(40f, 20f), Point(170f, 30f), Point(190f, 150f), Point(10f, 130f))

    private fun reader(corners: PageCorners) = FlattenedRegionReader(InMemorySourceRegionReader(photo), corners)

    @Test
    fun aPixelOfThePageHasTheColourUnderItInThePhoto() =
        runTest {
            val reader = reader(page)
            assertEquals(page.flatSize(size), reader.imageSize)
            val rect = PixelRect(20, 10, 90, 70)
            val pixels = reader.read(rect)
            for (y in 0 until rect.height step 7) {
                for (x in 0 until rect.width step 7) {
                    val from = page.toPhoto(size).map(Point(rect.left + x + 0.5f, rect.top + y + 0.5f))
                    assertTrue(abs((pixels[x, y] shr 16 and 0xFF) - (from.x - 0.5f)) <= 0.6f, "red at $x, $y")
                    assertTrue(abs((pixels[x, y] shr 8 and 0xFF) - (from.y - 0.5f)) <= 0.6f, "green at $x, $y")
                }
            }
        }

    @Test
    fun anUprightPageIsThePhotosOwnPixels() =
        runTest {
            val upright = PageCorners(Point(30f, 20f), Point(130f, 20f), Point(130f, 100f), Point(30f, 100f))
            val whole = reader(upright).read(PixelRect(0, 0, 100, 80))
            assertContentEquals(InMemorySourceRegionReader(photo).read(PixelRect(30, 20, 100, 80)).argb, whole.argb)
        }

    @Test
    fun aSampledReadIsThatMuchSmaller() =
        runTest {
            val rect = PixelRect.of(page.flatSize(size))
            val pixels = reader(page).read(rect, sampleSize = 4)
            assertEquals((rect.width + 3) / 4, pixels.width)
            assertEquals((rect.height + 3) / 4, pixels.height)
        }

    private companion object {
        const val OPAQUE = 0xFF shl 24
    }
}
