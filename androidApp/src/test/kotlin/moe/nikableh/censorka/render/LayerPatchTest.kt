package moe.nikableh.censorka.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RedactionStrength
import moe.nikableh.censorka.domain.render.SmartFillColours
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max

/**
 * The patch a dragged layer shows against the preview the renderer makes once it lands. A bright disc on a dark sky
 * under a strong blur stays a bright disc, because the renderer reads only the pixels inside the layer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LayerPatchTest {
    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val renderer = RedactionRenderer(AndroidMaskRasterizer(), dispatchers)
    private val rendering =
        PreviewRendering(
            renderer,
            SourceSamplers(AndroidSourceRegionReaders(dispatchers), AndroidMaskRasterizer(), dispatchers),
            AndroidPhotoDecoder(dispatchers),
            AndroidMaskRasterizer(),
            Dispatchers.Unconfined,
        )
    private val small = ImageSize(240, 200)

    @Test
    fun aBlurPatchMatchesThePreviewInsideTheLayer() {
        val disc = ellipse(Point(90f, 110f), 90f, 90f)
        for (transform in listOf(ImageTransform(), ImageTransform(quarterTurns = 1, flipHorizontal = true))) {
            for (style in listOf(RedactionStyle.Blur(1f), RedactionStyle.Blur(0.3f))) {
                assertMatches(small, disc, style, transform, screenStep = 1f, tolerance = 12)
            }
        }
        // The patch's pixelate grid starts at the preview's corner, which is the image's only when nothing turns it
        assertMatches(small, disc, RedactionStyle.Pixelate(0.3f), ImageTransform(), screenStep = 1f, tolerance = 40)
    }

    /** A phone's preview, where the patch works at several preview pixels to one of its own. */
    @Test
    fun aCoarsePatchStaysCloseToThePreviewInsideTheLayer() {
        val size = ImageSize(1800, 1350)
        val disc = ellipse(Point(800f, 700f), 500f, 500f)
        for (style in listOf(RedactionStyle.Blur(1f), RedactionStyle.Blur(0.3f))) {
            assertMatches(size, disc, style, ImageTransform(), screenStep = 2.5f, tolerance = 16)
        }
    }

    @Test
    fun aLongThinStrokeKeepsItsBlur() {
        val size = ImageSize(1800, 1350)
        val stroke = LayerShape.Stroke.single(listOf(Point(200f, 200f), Point(1600f, 1150f)), 50f, EndCaps.Round)
        assertMatches(size, stroke, RedactionStyle.Blur(1f), ImageTransform(), screenStep = 2.5f, tolerance = 16)
    }

    /** The bug this replaced: the whole preview blurred and cut to the layer lets the sky in, so the disc fades. */
    @Test
    fun theWholePreviewBlurredDoesNotMatchTheLayer() {
        val shape = ellipse(Point(90f, 110f), 90f, 90f)
        val (document, _) = Document(small).addLayer(shape.withStyle(RedactionStyle.Blur(1f)))
        val expected = render(document, shape)
        val without = render(Document(small), shape)
        val whole = runBlocking { rendering.effect(without, RedactionStyle.Blur(1f), RedactionStrength.referenceSize(shape), 1f) }!!
        assertTrue(difference(expected.getPixel(90, 110), whole.getPixel(90, 110)) > 40)
    }

    private fun assertMatches(
        size: ImageSize,
        shape: LayerShape,
        style: RedactionStyle,
        transform: ImageTransform,
        screenStep: Float,
        tolerance: Int,
    ) {
        val blank = Document(size, transform)
        val (document, layer) = blank.addLayer(shape.withStyle(style))
        val expected = render(document, shape)
        val without = render(blank, shape)
        val patch = runBlocking { rendering.layerPatch(without, style, layer.shape, size, transform, screenStep) }
        assertNotNull("$style $transform", patch)
        patch!!
        // Compared inside the layer, away from its edge, where the patch's coarse pixels and the renderer's agree
        val inside = render(blank.addLayer(shape.shrunk().withStyle(RedactionStyle.Solid(0xFFFFFF))).first, shape)
        var largest = 0
        var compared = 0
        for (y in 0 until patch.area.height) {
            for (x in 0 until patch.area.width) {
                val px = patch.area.left + x
                val py = patch.area.top + y
                if (px !in 0 until expected.width || py !in 0 until expected.height) continue
                if (inside.getPixel(px, py) != Color.WHITE) continue
                val sx = x * patch.bitmap.width / patch.area.width
                val sy = y * patch.bitmap.height / patch.area.height
                largest = max(largest, difference(expected.getPixel(px, py), patch.bitmap.getPixel(sx, sy)))
                compared++
            }
        }
        assertTrue("$style $transform compared nothing", compared > 500)
        assertTrue("$style $transform differs by $largest", largest <= tolerance)
    }

    private fun render(
        document: Document,
        subject: LayerShape,
    ): Bitmap =
        runBlocking {
            renderer.renderPreview(document, sky(document.imageSize, subject), SmartFillColours { null }, Dispatchers.Unconfined)
        }.redacted

    /** A dark sky with a bright subject under the middle of [subject], so a blur that lets the sky in shows. */
    private fun sky(
        size: ImageSize,
        subject: LayerShape,
    ): Bitmap =
        Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(60, 70, 90))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 190, 120) }
            when (subject) {
                is LayerShape.Stroke -> {
                    val path = subject.paths.single()
                    paint.strokeWidth = path.width * 0.6f
                    val (a, b) = path.points
                    Canvas(this).drawLine(a.x, a.y, b.x, b.y, paint)
                }

                is LayerShape.Region -> {
                    val box = subject.bounds()!!
                    Canvas(this).drawCircle(box.center.x, box.center.y, box.width * 0.42f, paint)
                }
            }
        }

    private fun ellipse(
        center: Point,
        width: Float,
        height: Float,
    ): LayerShape.Region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Ellipse(center, width, height))))

    private fun LayerShape.shrunk(): LayerShape =
        when (this) {
            is LayerShape.Stroke -> {
                copy(paths = paths.map { it.copy(width = it.width - EDGE * 2) })
            }

            is LayerShape.Region -> {
                val box = bounds()!!
                ellipse(box.center, box.width - EDGE * 2, box.height - EDGE * 2)
            }
        }

    private fun difference(
        a: Int,
        b: Int,
    ): Int = (0 until 3).maxOf { shift -> abs(((a ushr (shift * 8)) and 0xFF) - ((b ushr (shift * 8)) and 0xFF)) }

    private companion object {
        const val EDGE = 8f
    }
}
