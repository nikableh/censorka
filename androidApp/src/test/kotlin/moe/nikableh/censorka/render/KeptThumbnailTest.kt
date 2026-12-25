package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.ui.start.DraftPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer

/** The last thumbnail drawn of each draft is kept, and never stands in for another image or an older step. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class KeptThumbnailTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val rendering =
        PreviewRendering(
            RedactionRenderer(AndroidMaskRasterizer(), dispatchers),
            SourceSamplers(AndroidSourceRegionReaders(dispatchers), AndroidMaskRasterizer(), TextPainter.None, dispatchers),
            TextPainter.None,
            AndroidPhotoDecoder(dispatchers) { ImageDecoder.createSource(ByteBuffer.wrap(File(it).readBytes())) },
            Dispatchers.Unconfined,
        )
    private val files: DraftFiles by lazy { DraftFiles(folder.newFolder("draft").path) }

    @Test
    fun theSameStepOfTheSameImageIsKept() {
        write(Color.Red, files.sourcePath)
        val preview = DraftPreview(Document(SIZE), files)
        assertNull("Nothing drawn yet", rendering.keptThumbnail(preview))
        val drawn = draw(preview)
        assertSame(drawn, rendering.keptThumbnail(DraftPreview(Document(SIZE), files)))
    }

    @Test
    fun anEditIsNotShownWithTheOldThumbnail() {
        write(Color.Red, files.sourcePath)
        val document = Document(SIZE)
        draw(DraftPreview(document, files))
        val shape = LayerShape.Stroke.single(listOf(Point(5f, 5f), Point(30f, 5f)), 4f, EndCaps.Round)
        assertNull(rendering.keptThumbnail(DraftPreview(document.addLayer(shape).first, files)))
    }

    // Two unedited images of one size have equal documents
    @Test
    fun anotherImageOfTheSameSizeNeverShowsTheOldOne() {
        write(Color.Red, files.sourcePath)
        val other = DraftFiles(folder.newFolder("other").path)
        write(Color.Blue, other.sourcePath)
        assertEquals(Color.Red.toArgb(), draw(DraftPreview(Document(SIZE), files)).asAndroidBitmap()[20, 15])
        val preview = DraftPreview(Document(SIZE), other)
        assertNull(rendering.keptThumbnail(preview))
        assertEquals(Color.Blue.toArgb(), draw(preview).asAndroidBitmap()[20, 15])
    }

    @Test
    fun everyDraftInTheListKeepsItsOwn() {
        write(Color.Red, files.sourcePath)
        val other = DraftFiles(folder.newFolder("other").path)
        write(Color.Blue, other.sourcePath)
        val previews = listOf(files, other).map { DraftPreview(Document(SIZE), it) }
        val drawn = previews.map(::draw)
        assertEquals(drawn, previews.map(rendering::keptThumbnail))
    }

    @Test
    fun anAddedImageIsInTheThumbnail() {
        write(Color.Red, files.sourcePath)
        val added = ImageId("added")
        write(Color.Blue, files.imagePath(added))
        val document = Document(SIZE).let { it.addLayer(it.placedImage(added, SIZE)).first }
        assertEquals(Color.Blue.toArgb(), draw(DraftPreview(document, files)).asAndroidBitmap()[20, 15])
    }

    private fun draw(preview: DraftPreview): ImageBitmap {
        val drawn = runBlocking { rendering.thumbnail(preview) }
        assertNotNull(drawn)
        return drawn!!
    }

    private fun write(
        colour: Color,
        path: String,
    ) {
        val image = createBitmap(SIZE.width, SIZE.height).apply { eraseColor(colour.toArgb()) }
        File(path).apply { parentFile!!.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        val SIZE = ImageSize(40, 30)
    }
}
