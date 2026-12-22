package moe.nikableh.censorka.render

import android.graphics.Bitmap
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/** The pixels export writes and the preview shows after a crop, a turn, a flip and straighten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OutputFrameTest {
    private val turnsAndFlips =
        (0..3).flatMap { turns ->
            listOf(false, true).flatMap { h ->
                listOf(false, true).map { v -> ImageTransform(quarterTurns = turns, flipHorizontal = h, flipVertical = v) }
            }
        }

    /** Neighbours differ by far more than rounding does, so a blend of two reads as neither. */
    private fun image(size: ImageSize): Bitmap =
        bitmap(size) { x, y -> OPAQUE or ((x * 83 and 0xFF) shl 16) or ((y * 151 and 0xFF) shl 8) or ((x * 31 + y * 97) and 0xFF) }

    private fun bitmap(
        size: ImageSize,
        colour: (Int, Int) -> Int,
    ): Bitmap {
        val argb = IntArray(size.width * size.height) { colour(it % size.width, it / size.width) }
        return Bitmap.createBitmap(argb, size.width, size.height, Bitmap.Config.ARGB_8888)
    }

    private fun crops(size: ImageSize): List<Rect?> {
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        return listOf(null, Rect(1f, 1f, w - 1f, h - 1f), Rect(0f, 1f, 1f, h), Rect(w - 1f, 0f, w, h - 1f), Rect(1f, h - 1f, w, h))
    }

    @Test
    fun withoutStraightenEveryOutputPixelIsItsSourcePixel() {
        for (size in listOf(ImageSize(3, 3), ImageSize(3, 5), ImageSize(641, 479), ImageSize(4099, 17))) {
            val image = image(size)
            for (turn in turnsAndFlips) {
                val oriented = outputSize(size, turn)
                for (crop in crops(oriented)) {
                    val transform = turn.copy(crop = crop)
                    val output = image.toOutputFrame(size, transform)
                    val expected = outputSize(size, transform)
                    assertEquals("$transform", expected, ImageSize(output.width, output.height))
                    for (y in 0 until output.height) {
                        for (x in 0 until output.width) {
                            val at = outputToSource(Point(x + 0.5f, y + 0.5f), size, transform)
                            val source = image.getPixel(floor(at.x).toInt(), floor(at.y).toInt())
                            if (source !=
                                output.getPixel(x, y)
                            ) {
                                assertEquals("($x, $y) of $size through $transform", hex(source), hex(output.getPixel(x, y)))
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun aShrunkPreviewShowsNothingOfThePixelsCutAway() {
        val size = ImageSize(400, 300)
        for (scale in listOf(0.35f, 0.61f, 0.93f)) {
            for (turn in turnsAndFlips) {
                val oriented = outputSize(size, turn)
                val crop = Rect(37f, 41f, oriented.width - 59f, oriented.height - 43f)
                val transform = turn.copy(crop = crop)
                val source =
                    bitmap(size) { x, y ->
                        val at = sourceToOutput(Point(x + 0.5f, y + 0.5f), size, transform)
                        if (at.x in 0f..crop.width && at.y in 0f..crop.height) KEPT else SECRET
                    }
                val preview = Bitmap.createScaledBitmap(source, (size.width * scale).toInt(), (size.height * scale).toInt(), true)
                val output = preview.toOutputFrame(size, transform)
                val seen = (0 until output.height).flatMap { y -> (0 until output.width).map { x -> output.getPixel(x, y) } }.toSet()
                assertEquals("at $scale through $transform", setOf(hex(KEPT)), seen.map(::hex).toSet())
            }
        }
    }

    /** Straighten blends neighbours, so an edge pixel holds a little of the row past the crop, and nothing from further out. */
    @Test
    fun aStraightenedPixelReadsNoFurtherThanItsNeighbours() {
        val size = ImageSize(400, 300)
        for (degrees in listOf(-45f, -20f, -3f, 0.5f, 10f, 45f)) {
            val transform = ImageTransform(straightenDegrees = degrees, crop = Rect(140f, 100f, 260f, 200f))
            val angle = abs(degrees) * PI / 180
            val reach = 1.5 * (cos(angle) + sin(angle)) - 0.5
            val source =
                bitmap(size) { x, y ->
                    // How far the whole source pixel lies past the crop's edge
                    val corners =
                        listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f).map { (dx, dy) ->
                            sourceToOutput(Point(x + dx, y + dy), size, transform)
                        }
                    val past = corners.maxOf { max(max(-it.x, it.x - 120f), max(-it.y, it.y - 100f)) }
                    if (past <= reach + 1e-3) KEPT else SECRET
                }
            val output = source.toOutputFrame(size, transform)
            for (y in 0 until output.height) {
                for (x in 0 until output.width) assertEquals("($x, $y) at $degrees", hex(KEPT), hex(output.getPixel(x, y)))
            }
        }
    }

    @Test
    fun aStraightenedCropHasNoClearPixels() {
        val size = ImageSize(301, 203)
        for (degrees in listOf(-45f, -7.3f, 0.5f, 31f)) {
            val transform = CropEdit(size).straightened(degrees).transform
            val output = image(size).toOutputFrame(size, transform)
            val clear = (0 until output.height).sumOf { y -> (0 until output.width).count { x -> output.getPixel(x, y) ushr 24 < 0xFF } }
            assertTrue("$clear pixels of $transform", clear == 0)
        }
    }

    private fun hex(argb: Int) = argb.toUInt().toString(16)

    private companion object {
        const val OPAQUE = 0xFF000000.toInt()
        const val KEPT = 0xFFFFFFFF.toInt()
        const val SECRET = 0xFF000000.toInt()
    }
}
