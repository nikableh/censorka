package moe.nikableh.censorka.render

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.render.FileImages
import moe.nikableh.censorka.domain.render.LayerPictures
import moe.nikableh.censorka.domain.render.LazySourceSampler
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PreviewPageTest {
    private val size = ImageSize(60, 40)
    private val photo =
        Bitmap.createBitmap(
            IntArray(size.width * size.height) { (0xFF shl 24) or it * 7919 },
            size.width,
            size.height,
            Bitmap.Config.ARGB_8888,
        )
    private val images =
        FileImages(
            { _, _ -> error("No image is read") },
            DraftFiles("none"),
            AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined),
        )
    private val page = PreviewPage(null, photo, LazySourceSampler(images, LayerPictures()) { null })

    private fun shown(transform: ImageTransform) = page.original(Document(size).copy(transform = transform))

    @Test
    fun theOriginalFollowsTheFrame() {
        val crop = ImageTransform(crop = Rect(5f, 5f, 45f, 35f))
        for (transform in listOf(crop, crop.copy(quarterTurns = 1), crop.copy(straightenDegrees = 3f), ImageTransform(), crop)) {
            assertTrue("$transform", shown(transform).sameAs(photo.toOutputFrame(size, transform)))
        }
    }

    @Test
    fun anUnchangedFrameIsMadeOnce() {
        val turned = ImageTransform(quarterTurns = 1)
        val first = shown(turned)
        // Crop renders the page with no transform beside the preview, which must not cost the preview its frame
        assertSame(photo, shown(ImageTransform()))
        assertSame(first, shown(turned))
    }
}
