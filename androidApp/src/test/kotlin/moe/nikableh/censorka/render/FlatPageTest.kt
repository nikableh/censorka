package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pixels of a page flattened out of a photo, which every preview and export starts from. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class FlatPageTest {
    private val size = ImageSize(60, 40)

    private fun noise(): Bitmap {
        val argb = IntArray(size.width * size.height) { OPAQUE or (it * 7919 and 0xFFFFFF) }
        return Bitmap.createBitmap(argb, size.width, size.height, Bitmap.Config.ARGB_8888)
    }

    @Test
    fun anUprightPageKeepsItsPixelsAsTheyAre() {
        val photo = noise()
        val page = photo.flattened(size, PageCorners(Point(10f, 5f), Point(50f, 5f), Point(50f, 35f), Point(10f, 35f)))
        assertEquals(ImageSize(40, 30), ImageSize(page.width, page.height))
        for (y in 0 until page.height) for (x in 0 until page.width) assertEquals("($x, $y)", photo[x + 10, y + 5], page[x, y])
    }

    @Test
    fun aTiltedPageFillsTheWholeImageAndNothingElseShows() {
        val corners = PageCorners(Point(120f, 60f), Point(480f, 100f), Point(560f, 360f), Point(40f, 320f))
        val photoSize = ImageSize(600, 400)
        // Half the photo's size, as a preview of a large photo is
        val photo = createBitmap(300, 200)
        val canvas = Canvas(photo)
        canvas.drawColor(DESK)
        val outline = Path()
        corners.points.forEachIndexed { i, (x, y) -> if (i == 0) outline.moveTo(x / 2, y / 2) else outline.lineTo(x / 2, y / 2) }
        canvas.drawPath(outline, Paint().apply { color = PAPER })
        val page = photo.flattened(photoSize, corners)
        assertEquals((corners.flatSize(photoSize).width / 2f).toDouble(), page.width.toDouble(), 1.0)
        assertEquals((corners.flatSize(photoSize).height / 2f).toDouble(), page.height.toDouble(), 1.0)
        // The outermost pixels blend with the desk, as they do in the photo
        for (y in 3 until page.height - 3) for (x in 3 until page.width - 3) assertEquals("($x, $y)", PAPER, page[x, y])
    }

    private companion object {
        const val OPAQUE = 0xFF shl 24
        const val DESK = 0xFF776B5C.toInt()
        const val PAPER = 0xFFEDEBE3.toInt()
    }
}
