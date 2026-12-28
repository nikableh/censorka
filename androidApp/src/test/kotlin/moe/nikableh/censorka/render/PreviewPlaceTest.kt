package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.domain.render.LayerSources
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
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
            for (corners in listOf(null, PageCorners.whole(size))) assertPlace(size, corners, ImageTransform())
        }
    }

    @Test
    fun aLayerStaysInPlaceOnceTheImageIsCroppedOrTurned() {
        val size = ImageSize(144, 2400)
        val end = Rect(0f, 2100f, 144f, 2400f)
        for (transform in listOf(
            ImageTransform(quarterTurns = 1),
            ImageTransform(quarterTurns = 3, flipHorizontal = true),
            ImageTransform(crop = end),
            ImageTransform(quarterTurns = 2, crop = Rect(20f, 0f, 124f, 300f)),
            ImageTransform(straightenDegrees = 1f),
            ImageTransform(straightenDegrees = -1f, crop = end),
        )) {
            assertPlace(size, corners = null, transform)
        }
    }

    /** Draws a band across a white image of [size] near its end and looks for it in the preview, stretched over the output. */
    private fun assertPlace(
        size: ImageSize,
        corners: PageCorners?,
        transform: ImageTransform,
    ) {
        val file = folder.newFile()
        val blank = createBitmap(size.width, size.height).apply { eraseColor(Color.WHITE) }
        file.outputStream().use { blank.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val middle = size.width / 2f
        val band = RegionPrimitive.Rectangle(Point(middle, 2310f), size.width * 2f, 40f)
        val document =
            Document(size)
                .copy(transform = transform)
                .let { if (corners == null) it else it.withCorners(corners) }
                .addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, band)), RedactionStyle.Solid()))
                .first
        val shown =
            runBlocking {
                val decoded = checkNotNull(decoder.decode(file.path, 360))
                val page = if (corners == null) decoded else decoded.flattened(size, corners)
                renderer.renderPreview(document, page, LayerSources { null }, dispatchers.compute).redacted
            }
        val output = outputSize(size, transform)
        val (from, to) = listOf(2290f, 2330f).map { sourceToOutput(Point(middle, it), size, transform) }
        val sideways = transform.quarterTurns % 2 != 0
        val step = if (sideways) output.width / shown.width.toFloat() else output.height / shown.height.toFloat()
        val covered =
            if (sideways) {
                val y = (from.y / output.height * shown.height).toInt()
                (0 until shown.width).filter { Color.red(shown.getPixel(it, y)) < 128 }
            } else {
                val x = (from.x / output.width * shown.width).toInt()
                (0 until shown.height).filter { Color.red(shown.getPixel(x, it)) < 128 }
            }
        val edges = if (sideways) listOf(from.x, to.x) else listOf(from.y, to.y)
        val case = "$size as ${shown.width} by ${shown.height}, corners $corners, $transform"
        assertTrue(case, covered.isNotEmpty())
        assertEquals(case, edges.min(), covered.first() * step, step)
        assertEquals(case, edges.max(), (covered.last() + 1) * step, step)
    }
}
