package moe.nikableh.censorka.render

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.random.Random

/** Two bars that meet inside a pixel, through the antialiased mask rasterizer the app uses. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class GroupSeamTest {
    private val size = ImageSize(200, 80)
    private val renderer = RedactionRenderer(AndroidMaskRasterizer(), AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined))

    @Test
    fun barsThatMeetInsideAPixelLeaveNoSeam() {
        val one = listOf(bar(20f, 180f))
        val two = listOf(bar(20f, 100.5f), bar(100.5f, 180f))
        for (style in listOf(RedactionStyle.Blur(1f), RedactionStyle.Pixelate(1f))) {
            val alone = render(one, style)
            val met = render(two, style)
            // Each bar covers half of column 100, so a union that kept the larger coverage would leave half of it bare
            val seam = (24 until 56).maxOf { y -> difference(alone[100, y], met[100, y]) }
            assertTrue("$style leaves a seam of $seam levels", seam <= 2)
        }
    }

    @Test
    fun barsOfTwoStrengthsThatMeetInsideAPixelLeaveNoneOfItBare() {
        for (style in listOf(RedactionStyle.Blur(1f), RedactionStyle.Pixelate(1f))) {
            val met = render(listOf(bar(20f, 100.5f), bar(100.5f, 180f, width = 60f)), style)
            for (y in 24 until 56) {
                for (shift in listOf(0, 8, 16)) {
                    val (left, middle, right) = (99..101).map { met[it, y] shr shift and 0xFF }
                    val between = minOf(left, right) - 3..maxOf(left, right) + 3
                    assertTrue("$style shows $middle between $left and $right at row $y", middle in between)
                }
            }
        }
    }

    /** A line whose flat ends lie at [from] and [to], half its width past its points. */
    private fun bar(
        from: Float,
        to: Float,
        width: Float = 40f,
    ) = LayerShape.Stroke.single(listOf(Point(from + width / 2, 40f), Point(to - width / 2, 40f)), width, EndCaps.Flat)

    private fun render(
        shapes: List<LayerShape>,
        style: RedactionStyle,
    ): Pixels {
        val random = Random(5)
        val pixels = Pixels(size.width, size.height, IntArray(size.width * size.height) { OPAQUE or random.nextInt(0x1000000) })
        val document = shapes.fold(Document(size)) { document, shape -> document.addLayer(shape.withStyle(style)).first }
        runBlocking { renderer.render(document, pixels, RenderMode.Export) { null } }
        return pixels
    }

    private fun difference(
        a: Int,
        b: Int,
    ): Int = listOf(0, 8, 16).maxOf { abs(((a shr it) and 0xFF) - ((b shr it) and 0xFF)) }

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
