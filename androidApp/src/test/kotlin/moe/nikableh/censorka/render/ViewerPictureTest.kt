package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The preview opens an encoded file sampled to the screen, decodes parts of it sharper, and stops once closed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ViewerPictureTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val screen = IntSize(500, 400)

    private fun file(format: Bitmap.CompressFormat): File {
        val bitmap = Bitmap.createBitmap(2000, 1500, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            drawRect(1000f, 0f, 2000f, 1500f, android.graphics.Paint().apply { color = Color.BLACK })
        }
        return folder.newFile("preview.${format.name.lowercase()}").also { file ->
            file.outputStream().use { bitmap.compress(format, 90, it) }
        }
    }

    @Test
    fun aJpegOpensSampledToTheScreenAndDecodesPartsSharper() = opensAndDecodesParts(Bitmap.CompressFormat.JPEG)

    @Test
    fun aPngOpensSampledToTheScreenAndDecodesPartsSharper() = opensAndDecodesParts(Bitmap.CompressFormat.PNG)

    private fun opensAndDecodesParts(format: Bitmap.CompressFormat) =
        runBlocking {
            val picture = required(openViewerPicture(file(format).path, screen, Dispatchers.Unconfined))
            assertEquals(IntSize(2000, 1500), picture.size)
            assertEquals(4, picture.baseSample)
            assertEquals(500, picture.base.width)
            assertEquals(375, picture.base.height)

            val patches = required(picture.patches)
            val part = IntRect(1200, 300, 1600, 700)
            val patch = required(patches.decode(part, 1))
            assertEquals(part, patch.rect)
            assertEquals(1, patch.sample)
            assertEquals(400, patch.bitmap.width)
            assertEquals(400, patch.bitmap.height)

            picture.close()
            assertNull("Nothing decodes once the preview let go of the file", patches.decode(part, 1))
        }

    @Test
    fun aFileThatDoesNotDecodeOpensNothing() =
        runBlocking {
            val broken = folder.newFile("broken.jpg").apply { writeText("not an image") }
            assertNull(openViewerPicture(broken.path, screen, Dispatchers.Unconfined))
        }

    private fun <T> required(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
