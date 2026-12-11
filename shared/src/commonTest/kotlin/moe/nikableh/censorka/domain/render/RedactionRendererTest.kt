package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.platform.AppDispatchers
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RedactionRendererTest {
    private val size = ImageSize(256, 256)

    private fun TestScope.renderer(): RedactionRenderer {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return RedactionRenderer(FakeMaskRasterizer(), AppDispatchers(dispatcher, dispatcher))
    }

    private fun rectangle(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = LayerShape.Region(
        listOf(
            RegionPart(
                CombineOp.Add,
                RegionPrimitive.Rectangle(
                    Point((left + right) / 2f, (top + bottom) / 2f),
                    right - left,
                    bottom - top,
                ),
            ),
        ),
    )

    private fun noise(
        width: Int = size.width,
        height: Int = size.height,
        seed: Int = 7,
    ): Pixels {
        val random = Random(seed)
        return Pixels(width, height, IntArray(width * height) { OPAQUE or random.nextInt(0x1000000) })
    }

    private fun filled(colour: Int) = Pixels(size.width, size.height, IntArray(size.width * size.height) { colour })

    private fun document(vararg layers: Pair<LayerShape, RedactionStyle>): Document =
        layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape, style).first }

    /** Box averages [pixels] down by [factor], the way a sampled decode shrinks an image. */
    private fun shrink(
        pixels: Pixels,
        factor: Int,
    ): Pixels {
        val width = pixels.width / factor
        val height = pixels.height / factor
        return Pixels(
            width,
            height,
            IntArray(width * height) { i ->
                val x0 = i % width * factor
                val y0 = i / width * factor
                var result = OPAQUE
                for (shift in listOf(0, 8, 16)) {
                    var sum = 0
                    for (y in y0 until y0 + factor) for (x in x0 until x0 + factor) sum += (pixels[x, y] shr shift) and 0xFF
                    result = result or ((sum + factor * factor / 2) / (factor * factor) shl shift)
                }
                result
            },
        )
    }

    private fun meanDifference(
        a: Pixels,
        b: Pixels,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Double {
        var total = 0L
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                for (shift in listOf(0, 8, 16)) total += abs(((a[x, y] shr shift) and 0xFF) - ((b[x, y] shr shift) and 0xFF))
                count += 3
            }
        }
        return total.toDouble() / count
    }

    @Test
    fun blurSamplesOnlyPixelsInsideTheLayer() =
        runTest {
            val pixels = filled(RED)
            val inside = rectangle(64f, 64f, 192f, 192f)
            for (y in 64 until 192) for (x in 64 until 192) pixels.argb[y * size.width + x] = GREY

            renderer().render(document(inside to RedactionStyle.Blur(1f)), pixels, RenderMode.Export)

            for (y in 64 until 192) for (x in 64 until 192) assertEquals(GREY, pixels[x, y], "Pixel $x, $y")
            assertEquals(RED, pixels[63, 100])
        }

    @Test
    fun pixelateBlocksAreAtLeastTheFloorFromTheLayersCorner() =
        runTest {
            val pixels = noise()
            val shape = rectangle(37f, 21f, 237f, 141f)
            renderer().render(document(shape to RedactionStyle.Pixelate(0f)), pixels, RenderMode.Export)

            val block = StrengthFloor.pixelateBlock(shape, 0f)
            assertEquals(64f, block)
            val cells = mutableMapOf<Pair<Int, Int>, MutableSet<Int>>()
            for (y in 21 until 141) {
                for (x in 37 until 237) {
                    val cell = floor((x + 0.5f - 37f) / block).toInt() to floor((y + 0.5f - 21f) / block).toInt()
                    cells.getOrPut(cell) { mutableSetOf() } += pixels[x, y]
                }
            }
            assertEquals(8, cells.size)
            assertTrue(cells.values.all { it.size == 1 }, "Every block is one colour")
        }

    @Test
    fun aPreviewCoversLikeTheFullImage() =
        runTest {
            val source = noise()
            val shape = rectangle(64f, 64f, 192f, 192f)
            for (style in listOf(RedactionStyle.Pixelate(0f), RedactionStyle.Blur(0f), RedactionStyle.Blur(1f))) {
                val full = Pixels(source.width, source.height, source.argb.copyOf())
                val preview = shrink(source, 4)
                renderer().render(document(shape to style), full, RenderMode.Export)
                renderer().render(document(shape to style), preview, RenderMode.Export)

                // Edge pixels mix in and out of the layer when shrunk, so only the inside is compared
                val difference = meanDifference(shrink(full, 4), preview, 17, 17, 47, 47)
                assertTrue(difference < 3.0, "$style differs by $difference levels")
            }
        }

    @Test
    fun hiddenLayersDoNotDrawAndPreviewOpacityAppliesOnlyToThePreview() =
        runTest {
            val shape = rectangle(0f, 0f, 16f, 16f)
            var document = document(shape to RedactionStyle.Solid(0x000000))
            val id = document.layers.single().id
            document = document.updateLayer(id) { it.copy(previewOpacity = 0.5f) }

            val preview = filled(WHITE)
            renderer().render(document, preview, RenderMode.Preview)
            assertEquals(OPAQUE or 0x808080, preview[4, 4])

            val export = filled(WHITE)
            renderer().render(document, export, RenderMode.Export)
            assertEquals(OPAQUE, export[4, 4])

            val hidden = filled(WHITE)
            renderer().render(document.updateLayer(id) { it.copy(hidden = true) }, hidden, RenderMode.Export)
            assertEquals(WHITE, hidden[4, 4])
        }

    @Test
    fun smartFillTakesTheMedianOfTheSourceNotOfLayersUnderIt() =
        runTest {
            val pixels = filled(GREY)
            for (x in 0 until 10) pixels.argb[x] = RED
            val shape = rectangle(0f, 0f, 32f, 32f)

            renderer().render(
                document(shape to RedactionStyle.Solid(0x000000), shape to RedactionStyle.SmartFill),
                pixels,
                RenderMode.Export,
            )

            assertEquals(GREY, pixels[0, 0])
            assertEquals(GREY, pixels[20, 20])
        }

    @Test
    fun blurOverASolidLayerKeepsItSolid() =
        runTest {
            val pixels = noise()
            val shape = rectangle(32f, 32f, 96f, 96f)
            val stroke = LayerShape.Stroke(listOf(Point(40f, 64f), Point(88f, 64f)), 12f, TipShape.Round, EndCaps.Round)

            renderer().render(document(shape to RedactionStyle.Solid(0x123456), stroke to RedactionStyle.Blur()), pixels, RenderMode.Export)

            assertEquals(OPAQUE or 0x123456, pixels[64, 64])
        }

    @Test
    fun boxesReachTheGaussiansVarianceAndStayClose() {
        for (sigma in (6..400).map { it * 0.75f }) {
            val variance = boxesForGauss(sigma).sumOf { (it * it - 1) / 12.0 }
            val asked = sigma.toDouble() * sigma
            assertTrue(variance >= asked && variance < asked * 1.2, "Sigma $sigma gives variance $variance")
        }
    }

    private companion object {
        const val OPAQUE = -0x1000000
        const val RED = OPAQUE or 0xFF0000
        const val GREY = OPAQUE or 0x808080
        const val WHITE = -1
    }
}
