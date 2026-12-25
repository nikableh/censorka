package moe.nikableh.censorka.render

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.Coverage
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RedactionStrength
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.domain.render.blur
import moe.nikableh.censorka.domain.render.pixelate
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** The patch round the brush size preview against the effect of the whole preview it stands in for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class BrushPatchTest {
    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val rendering =
        PreviewRendering(
            RedactionRenderer(AndroidMaskRasterizer(), dispatchers),
            SourceSamplers(AndroidSourceRegionReaders(dispatchers), { it.value }, AndroidMaskRasterizer(), TextPainter.None, dispatchers),
            TextPainter.None,
            AndroidPhotoDecoder(dispatchers),
            Dispatchers.Unconfined,
        )

    @Test
    fun aPatchAtFullResolutionMatchesTheWholeEffect() {
        val preview = noise(400, 300)
        for (style in listOf(RedactionStyle.Blur(0.3f), RedactionStyle.Pixelate(0.3f))) {
            val whole = effect(preview, style, 40f, 1f)
            for (area in listOf(PixelRect(150, 100, 70, 60), PixelRect(0, 0, 50, 45), PixelRect(360, 250, 70, 70))) {
                val patch = runBlocking { rendering.brushPatch(preview, style, 40f, 1f, area, screenStep = 1f) }
                assertNotNull(patch)
                patch!!
                assertEquals(area.intersect(PixelRect(0, 0, 400, 300)), patch.area)
                val tolerance = if (style is RedactionStyle.Blur) 1 else 0
                assertTrue("$style at $area", largestDifference(whole, patch) <= tolerance)
            }
        }
    }

    @Test
    fun aPatchAtScreenResolutionStaysCloseToTheWholeEffect() {
        val preview = photo(1800, 1350)
        val area = PixelRect(700, 400, 500, 500)
        for (style in listOf(
            RedactionStyle.Blur(0f),
            RedactionStyle.Blur(0.75f),
            RedactionStyle.Pixelate(0f),
            RedactionStyle.Pixelate(0.75f),
        )) {
            val whole = effect(preview, style, 300f, 1.5f)
            val patch = runBlocking { rendering.brushPatch(preview, style, 300f, 1.5f, area, screenStep = 2.5f) }!!
            if (style is RedactionStyle.Blur) {
                assertTrue("$style", largestDifference(whole, patch) <= 4)
            } else {
                // A block edge may move by part of a patch pixel, so a thin line takes the next block's colour
                assertTrue("$style", meanDifference(whole, patch) <= 4f)
            }
        }
    }

    @Test
    fun aMarkLargerThanThePreviewReadsABoundedPatch() {
        val preview = photo(1800, 1350)
        val patch =
            runBlocking {
                rendering.brushPatch(preview, RedactionStyle.Blur(0f), 1500f, 1f, PixelRect(-200, -200, 2400, 1800), screenStep = 0.5f)
            }!!
        assertEquals(PixelRect(0, 0, 1800, 1350), patch.area.intersect(PixelRect(0, 0, 1800, 1350)))
        assertTrue(max(patch.bitmap.width, patch.bitmap.height) <= 384)
    }

    /** The whole [preview] in the effect a stroke [width] source pixels wide takes, by the renderer's own effects. */
    private fun effect(
        preview: Bitmap,
        style: RedactionStyle,
        width: Float,
        previewScale: Float,
    ): Bitmap {
        val stroke = LayerShape.Stroke.single(listOf(Point(0f, 0f)), width, EndCaps.Round)
        val pixels = Pixels(preview.width, preview.height)
        preview.getPixels(pixels.argb, 0, preview.width, 0, 0, preview.width, preview.height)
        val all = Mask(0, 0, pixels.width, pixels.height, ByteArray(pixels.width * pixels.height) { -1 })
        if (style is RedactionStyle.Blur) {
            blur(pixels, Coverage(all, RedactionStrength.blurSigma(stroke, style.strength) * previewScale))
        } else {
            pixelate(
                pixels,
                Coverage(all, RedactionStrength.pixelateBlock(stroke, (style as RedactionStyle.Pixelate).strength) * previewScale),
                0f,
                0f,
            )
        }
        return Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
    }

    private fun largestDifference(
        whole: Bitmap,
        patch: RenderedPatch,
    ): Int {
        var largest = 0
        compare(whole, patch) { a, b -> largest = max(largest, channelDifference(a, b)) }
        return largest
    }

    private fun meanDifference(
        whole: Bitmap,
        patch: RenderedPatch,
    ): Float {
        var sum = 0L
        var count = 0
        compare(whole, patch) { a, b ->
            sum += channelDifference(a, b)
            count++
        }
        return sum / count.toFloat()
    }

    private fun compare(
        whole: Bitmap,
        patch: RenderedPatch,
        each: (Int, Int) -> Unit,
    ) {
        val stepX = patch.area.width / patch.bitmap.width
        val stepY = patch.area.height / patch.bitmap.height
        for (y in patch.area.top until minOf(patch.area.bottom, whole.height)) {
            for (x in patch.area.left until minOf(patch.area.right, whole.width)) {
                each(whole.getPixel(x, y), patch.bitmap.getPixel((x - patch.area.left) / stepX, (y - patch.area.top) / stepY))
            }
        }
    }

    private fun channelDifference(
        a: Int,
        b: Int,
    ): Int = (0 until 32 step 8).maxOf { abs((a shr it and 0xFF) - (b shr it and 0xFF)) }

    private fun noise(
        width: Int,
        height: Int,
    ): Bitmap {
        val random = Random(3)
        val argb = IntArray(width * height) { random.nextInt() or OPAQUE }
        return Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
    }

    /** Smooth shapes with a little grain, closer to a photo than noise. */
    private fun photo(
        width: Int,
        height: Int,
    ): Bitmap {
        val random = Random(5)
        val argb =
            IntArray(width * height) { index ->
                val x = index % width
                val y = index / width

                fun level(phase: Float) =
                    (128 + 100 * sin(x / 37f + phase) * sin(y / 53f - phase) + random.nextInt(-12, 13)).toInt().coerceIn(0, 255)
                OPAQUE or (level(0f) shl 16) or (level(1f) shl 8) or level(2f)
            }
        return Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
