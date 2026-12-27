package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.LayerSources
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer

/**
 * A layer lies on the same part of a long image in the preview as in the file. The decoder rounds each side of a preview
 * to whole pixels, which on a narrow side is a large part of it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PreviewPlaceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val renderer = RedactionRenderer(AndroidMaskRasterizer(), dispatchers)

    // ImageDecoder cannot read a file under Robolectric on Windows, so the test hands it the bytes instead
    private val decoder = AndroidPhotoDecoder(dispatchers) { ImageDecoder.createSource(ByteBuffer.wrap(File(it).readBytes())) }

    @Test
    fun aLayerCoversTheSameRowsInThePreviewAsInTheFile() {
        for (width in listOf(108, 144, 100)) {
            val size = ImageSize(width, 2400)
            for (corners in listOf(null, PageCorners.whole(size))) {
                val file = folder.newFile()
                val blank = createBitmap(size.width, size.height).apply { eraseColor(Color.WHITE) }
                file.outputStream().use { blank.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val frame = RegionPrimitive.Rectangle(Point(width / 2f, 2305f), width.toFloat(), 10f)
                val document =
                    Document(size)
                        .let { if (corners == null) it else it.withCorners(corners) }
                        .addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, frame))))
                        .first
                runBlocking {
                    val decoded = checkNotNull(decoder.decode(file.path, 360))
                    val page = if (corners == null) decoded else decoded.flattened(size, corners)
                    val shown = renderer.renderPreview(document, page, LayerSources { null }, dispatchers.compute).redacted
                    // The canvas stretches the preview over the whole output
                    val step = size.height / shown.height.toFloat()
                    val covered = (0 until shown.height).filter { shown.getPixel(shown.width / 2, it) != Color.WHITE }
                    val case = "$size as ${shown.width} by ${shown.height}, corners $corners"
                    assertEquals(case, 2300f, covered.first() * step, step)
                    assertEquals(case, 2310f, (covered.last() + 1) * step, step)
                }
            }
        }
    }
}
