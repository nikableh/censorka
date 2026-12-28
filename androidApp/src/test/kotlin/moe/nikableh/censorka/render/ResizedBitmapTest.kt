package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import moe.nikableh.censorka.domain.geometry.ImageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ResizedBitmapTest {
    private fun bitmap(
        width: Int,
        height: Int,
        colour: (Int, Int) -> Int,
    ): Bitmap {
        val pixels = IntArray(width * height) { colour(it % width, it / width) }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun Bitmap.greys(): List<Int> = List(width * height) { Color.red(getPixel(it % width, it / width)) }

    /** Every tenth column is black. One step of the filter would read 2 columns in 10 and miss most of them. */
    @Test
    fun shrinkingCountsEveryPixel() {
        val lines = bitmap(1000, 1000) { x, _ -> if (x % 10 == 0) Color.BLACK else Color.WHITE }
        for (size in listOf(ImageSize(100, 100), ImageSize(70, 130), ImageSize(33, 1000))) {
            val greys = lines.resizedTo(size).greys()
            assertEquals("$size", 229.5, greys.average(), 4.0)
            assertTrue("$size: ${greys.min()} to ${greys.max()}", greys.min() > 150)
        }
    }

    @Test
    fun enlargingIsSmooth() {
        val edge = bitmap(20, 10) { x, _ -> if (x < 10) Color.BLACK else Color.WHITE }
        val large = edge.resizedTo(ImageSize(80, 40))
        val row = List(80) { Color.red(large.getPixel(it, 20)) }
        assertEquals(row.sorted(), row)
        assertTrue("$row", row.count { it in 1..254 } in 3..5)
    }

    /** Neither a bleed of the edge into nothing nor a lost row, which would show as a border. */
    @Test
    fun theEdgesKeepTheirColour() {
        val red = bitmap(301, 207) { _, _ -> Color.RED }
        for (size in listOf(ImageSize(40, 11), ImageSize(1, 1), ImageSize(700, 100), ImageSize(301, 90))) {
            val resized = red.resizedTo(size)
            assertEquals(size, ImageSize(resized.width, resized.height))
            for (x in listOf(
                0,
                size.width - 1,
            )) {
                for (y in listOf(0, size.height - 1)) assertEquals("$size", Color.RED, resized.getPixel(x, y))
            }
        }
        assertFalse(red.isRecycled)
    }

    /** What a layer covers is gone before the resize, so nothing of it can come back at its edge. */
    @Test
    fun aSolidAreaStaysSolid() {
        val page = bitmap(1200, 900) { x, y -> if ((x + y) % 2 == 0) Color.WHITE else Color.GREEN }.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(page).drawRect(300f, 300f, 900f, 600f, Paint().apply { color = Color.BLACK })
        val small = page.resizedTo(ImageSize(120, 90))
        for (y in 31 until 59) for (x in 31 until 89) assertEquals(Color.BLACK, small.getPixel(x, y))
    }

    @Test
    fun transparentPixelsStayTransparent() {
        val clear = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        assertTrue(clear.resizedTo(ImageSize(30, 30)).hasAlpha())
        assertEquals(0, clear.resizedTo(ImageSize(30, 30)).getPixel(15, 15))
    }
}
