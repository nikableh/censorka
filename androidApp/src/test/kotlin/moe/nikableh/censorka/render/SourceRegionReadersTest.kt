package moe.nikableh.censorka.render

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.ExifOrientation
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** The region reader with every EXIF orientation. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SourceRegionReadersTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)

    /** Four flat quadrants of different colours on a 64 by 40 image, so every turn and mirror reads differently. */
    @SuppressLint("ExifInterface")
    private fun jpeg(orientation: Int): File {
        val file = folder.newFile("source-$orientation.jpg")
        file.outputStream().use { quadrantBitmap().compress(Bitmap.CompressFormat.JPEG, 100, it) }
        android.media.ExifInterface(file.path).apply {
            setAttribute(android.media.ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return file
    }

    private fun quadrantBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(64, 40, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).forEachIndexed { i, colour ->
            paint.color = colour
            val left = (i % 2) * 32f
            val top = (i / 2) * 20f
            canvas.drawRect(left, top, left + 32f, top + 20f, paint)
        }
        return bitmap
    }

    private fun close(
        a: Int,
        b: Int,
    ): Boolean = (0..16 step 8).all { shift -> abs(((a shr shift) and 0xFF) - ((b shr shift) and 0xFF)) <= 24 }

    // ImageDecoder does not decode files under Robolectric, so the expected quadrants are written out by hand from
    // the EXIF meaning of each value rather than taken from ExifOrientation, the code under test
    @Test
    fun everyOrientationReadsTurnedTheWayExifSays() =
        runBlocking {
            val stored = ImageSize(64, 40)
            for (value in 1..8) {
                val orientation = ExifOrientation.fromExif(value)
                val path = jpeg(value).path
                val size = orientation.orientedSize(stored)
                val reader = AndroidSourceRegionReaders(dispatchers).open(path, size)!!
                assertEquals(size, reader.imageSize)

                val whole = reader.read(PixelRect(0, 0, size.width, size.height))
                val corners = listOf(0.25f to 0.25f, 0.75f to 0.25f, 0.25f to 0.75f, 0.75f to 0.75f)
                corners.zip(SHOWN.getValue(value)).forEach { (at, expected) ->
                    val px = (at.first * size.width).toInt()
                    val py = (at.second * size.height).toInt()
                    assertTrue("Orientation $value at $px, $py", close(expected, whole[px, py]))
                }
                val rect = PixelRect(size.width / 2, 2, size.width / 2 - 2, size.height / 3)
                val part = reader.read(rect)
                assertEquals(rect.width, part.width)
                assertTrue("Orientation $value part", close(whole[rect.left + 3, rect.top + 2], part[3, 2]))
                reader.close()
            }
        }

    @Test
    fun pngWithoutOrientationReadsThroughTheRegionDecoder() =
        runBlocking {
            val file = folder.newFile("source.png")
            file.outputStream().use { quadrantBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            val reader = AndroidSourceRegionReaders(dispatchers).open(file.path, ImageSize(64, 40))!!
            val part = reader.read(PixelRect(40, 25, 10, 10))
            assertEquals(10, part.width)
            assertTrue(close(Y, part[5, 5]))
            reader.close()
        }

    private companion object {
        const val R = Color.RED
        const val G = Color.GREEN
        const val B = Color.BLUE
        const val Y = Color.YELLOW

        /**
         * Stored top left red, top right green, bottom left blue, bottom right yellow. Per EXIF value, the colours a
         * viewer shows at the top left, top right, bottom left and bottom right.
         */
        val SHOWN =
            mapOf(
                1 to listOf(R, G, B, Y),
                2 to listOf(G, R, Y, B),
                3 to listOf(Y, B, G, R),
                4 to listOf(B, Y, R, G),
                5 to listOf(R, B, G, Y),
                6 to listOf(B, R, Y, G),
                7 to listOf(Y, G, B, R),
                8 to listOf(G, Y, R, B),
            )
    }
}
