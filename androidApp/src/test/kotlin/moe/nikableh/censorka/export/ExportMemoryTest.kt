package moe.nikableh.censorka.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.MaskRasterizer
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.platform.AndroidExportFlattener
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.BitmapImage
import moe.nikableh.censorka.render.AndroidMaskRasterizer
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
import java.nio.ByteBuffer

/** What the flattener does when drawing runs out of memory, which a rasterizer that throws stands in for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ExportMemoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private var decodes = 0

    /** Black on the left half and white on the right, with a layer of [style] over the middle. */
    private fun flatten(
        style: RedactionStyle,
        failures: Int,
    ): FlattenResult {
        val files = DraftFiles(folder.newFolder().path)
        val photo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        for (y in 0 until 100) for (x in 0 until 200) photo.setPixel(x, y, if (x < 100) Color.BLACK else Color.WHITE)
        File(files.sourcePath).outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val frame = RegionPrimitive.Rectangle(Point(100f, 50f), 80f, 60f, 0f)
        val document = Document(ImageSize(200, 100)).addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, frame)), style)).first
        val real = AndroidMaskRasterizer()
        var left = failures
        val rasterizer =
            MaskRasterizer { shape, scale, width, height ->
                if (left-- > 0) throw OutOfMemoryError()
                real.rasterize(shape, scale, width, height)
            }
        decodes = 0
        val flattener =
            AndroidExportFlattener(
                RedactionRenderer(rasterizer, dispatchers),
                SourceSamplers(AndroidSourceRegionReaders(dispatchers), real, TextPainter.None, dispatchers),
                dispatchers,
                openSource = {
                    decodes++
                    ImageDecoder.createSource(ByteBuffer.wrap(File(it).readBytes()))
                },
            )
        return runBlocking { flattener.flatten(document, files, keepHdr = false) }
    }

    @Test
    fun aBlurThatRanOutOfMemoryIsDrawnAgainOnAFreshPhoto() {
        val result = flatten(RedactionStyle.Blur(0.6f), failures = 1)
        val bitmap = ((result as FlattenResult.Flattened).image as BitmapImage).bitmap
        assertEquals(2, decodes)
        assertTrue("The edge shows through", Color.red(bitmap.getPixel(99, 50)) > 60 && Color.red(bitmap.getPixel(100, 50)) < 195)
        assertEquals(Color.BLACK, bitmap.getPixel(59, 50))
        assertEquals(Color.WHITE, bitmap.getPixel(140, 50))
    }

    @Test
    fun aSecondFailureIsReported() {
        assertEquals(FlattenResult.Failed(ExportFailure.NotEnoughMemory), flatten(RedactionStyle.Blur(0.6f), failures = 2))
        assertEquals(2, decodes)
    }

    @Test
    fun anExportWithNoBlurIsNotTriedAgain() {
        assertEquals(FlattenResult.Failed(ExportFailure.NotEnoughMemory), flatten(RedactionStyle.Solid(), failures = 1))
        assertEquals(1, decodes)
    }
}
