package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.addPath
import moe.nikableh.censorka.domain.document.erase
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.add
import moe.nikableh.censorka.domain.geometry.bar
import moe.nikableh.censorka.domain.geometry.eraser
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.region
import moe.nikableh.censorka.domain.geometry.scaled
import moe.nikableh.censorka.domain.geometry.stroke
import moe.nikableh.censorka.domain.geometry.subtract
import moe.nikableh.censorka.domain.geometry.then
import moe.nikableh.censorka.domain.geometry.withCaps
import moe.nikableh.censorka.platform.AppDispatchers
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MergedRenderTest {
    private val size = ImageSize(256, 200)
    private val effects = listOf(RedactionStyle.Blur(0.6f), RedactionStyle.Pixelate(0.6f))

    /** 100 px on its shorter side, and a stroke of 20 px that runs into it, whose square end reaches 10 px on. */
    private val block = region(add(rectangle(30f, 40f, 140f, 140f)))
    private val strip = stroke(Point(140f, 90f), Point(230f, 90f), width = 20f).withCaps(EndCaps.Flat)

    private fun document(vararg shapes: LayerShape): Document =
        shapes.fold(Document(size)) { document, shape -> document.addLayer(shape).first }

    private fun Document.merged(): Document = assertNotNull(mergeDown(layers.last().id)).first

    private fun Document.allMerged(): Document = if (layers.size > 1) merged().allMerged() else this

    private suspend fun TestScope.render(
        document: Document,
        mode: RenderMode = RenderMode.Export,
    ): Pixels {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(dispatcher, dispatcher)
        val random = Random(7)
        val pixels = Pixels(size.width, size.height, IntArray(size.width * size.height) { OPAQUE or random.nextInt(0x1000000) })
        val source = Pixels(size.width, size.height, pixels.argb.copyOf())
        RedactionRenderer(FakeMaskRasterizer(), dispatchers)
            .render(document, pixels, mode, SourceSampler(InMemorySourceRegionReader(source), FakeMaskRasterizer(), dispatchers))
        return pixels
    }

    private fun effectsOf(document: Document): List<Float> = document.layers.flatMap { it.paints() }.map { it.effect }

    /** The most any channel of any pixel is off by. */
    private fun difference(
        a: Pixels,
        b: Pixels,
    ): Int = a.argb.indices.maxOf { i -> listOf(0, 8, 16).maxOf { abs(((a.argb[i] shr it) and 0xFF) - ((b.argb[i] shr it) and 0xFF)) } }

    @Test
    fun aStrokeAndARectangleShareTheStrongerEffectWithNoSeam() =
        runTest {
            // One area of the same outline, whose shorter side gives the strength of the block
            val whole = region(add(rectangle(30f, 40f, 140f, 140f)), add(rectangle(140f, 80f, 240f, 100f)))
            for (style in effects) {
                val apart = document(block.withStyle(style), strip.withStyle(style))
                val (large, small) = effectsOf(apart)
                for (document in listOf(apart, document(strip.withStyle(style), block.withStyle(style)))) {
                    val merged = document.merged()
                    assertEquals(listOf(large, large), effectsOf(merged))
                    assertEquals(5f, large / small, 0.1f)
                    // Two parts round where one does not, so a level either way is no seam
                    assertTrue(difference(render(document(whole.withStyle(style))), render(merged)) <= 1, "$style")
                }
                assertTrue(difference(render(document(whole.withStyle(style))), render(apart)) > 10, "$style alone looks the same")
            }
        }

    @Test
    fun theStrongestIsTheLargestInPixelsAndNotOnTheSlider() {
        val document = document(block.withStyle(RedactionStyle.Blur(0.6f)), strip.withStyle(RedactionStyle.Blur(1f)))
        val (large, small) = effectsOf(document)
        assertTrue(large > small)
        assertEquals(listOf(large, large), effectsOf(document.merged()))
    }

    @Test
    fun aStrokePaintedLaterKeepsItsOwnStrengthUntilTheNextMerge() {
        val style = RedactionStyle.Blur(0.5f)
        val merged = document(block.withStyle(style), strip.withStyle(style)).merged()
        val (shared) = effectsOf(merged)
        val later = strip.withStyle(style) as LayerShape.Stroke
        val painted = merged.addPath(LayerId(1), later.paths.single())
        val own = effectsOf(document(later)).single()
        assertNotEquals(shared, own)
        assertEquals(listOf(shared, shared, own), effectsOf(painted))

        val again = painted.addLayer(strip.withStyle(style)).first.merged()
        assertEquals(List(4) { shared }, effectsOf(again))
        val doubled = again.updateLayer(LayerId(1)) { it.copy(shape = (it.shape as LayerShape.Stroke).scaled(Point(0f, 0f), 2f)) }
        assertEquals(shared * 2f, effectsOf(doubled).first(), 0.01f)
    }

    @Test
    fun aMergeOfOtherStylesChangesNoPixel() =
        runTest {
            val bar = bar(Point(20f, 60f), Point(180f, 120f), width = 30f).withCaps(EndCaps.Flat)
            val shapes =
                listOf(
                    region(add(rectangle(20f, 20f, 120f, 120f)), subtract(rectangle(50f, 50f, 80f, 80f))),
                    region(add(RegionPrimitive.Ellipse(Point(150f, 110f), 120f, 60f, rotationDegrees = 25f))),
                    region(add(RegionPrimitive.Rectangle(Point(120f, 90f), 90f, 40f, rotationDegrees = 40f))),
                    bar,
                    stroke(Point(20f, 150f), Point(230f, 60f), width = 26f).then(eraser(Point(120f, 60f), Point(120f, 160f), width = 40f)),
                )
            val styles = listOf(RedactionStyle.Solid(0x112233), RedactionStyle.Solid(0xAABBCC), RedactionStyle.Blur(0.7f))
            val random = Random(3)
            repeat(12) {
                val drawn = shapes.shuffled(random).take(4)
                // One blur at most, since two would share a strength
                val blurAt = random.nextInt(4)
                val document =
                    document(
                        *drawn
                            .mapIndexed { i, s ->
                                s.withStyle(
                                    if (i ==
                                        blurAt
                                    ) {
                                        styles[2]
                                    } else {
                                        styles[i % 2]
                                    },
                                )
                            }.toTypedArray(),
                    )
                for (mode in listOf(RenderMode.Export, RenderMode.Preview)) {
                    assertContentEquals(render(document, mode).argb, render(document.allMerged(), mode).argb, "$it in $mode")
                }
            }
        }

    @Test
    fun smartFillTakesOneColourFromBothParts() =
        runTest {
            val document = document(block.withStyle(RedactionStyle.SmartFill), strip.withStyle(RedactionStyle.SmartFill)).merged()
            val pixels = render(document)
            assertEquals(pixels[60, 60], pixels[200, 90])
        }

    @Test
    fun anEraseShowsTheImageUnderAMergedArea() =
        runTest {
            val style = RedactionStyle.Blur(0.6f)
            val merged = document(block.withStyle(style), strip.withStyle(style)).merged()
            val erase = eraser(Point(140f, 40f), Point(140f, 140f), width = 20f)
            val erased = assertNotNull(merged.erase(erase, CurrentLayer.Existing(LayerId(1)))).document
            val plain = render(Document(size))
            val before = render(merged)
            val after = render(erased)
            for (y in 82 until 98) {
                for (x in 132 until 148) assertEquals(plain[x, y], after[x, y], "$x, $y")
                for (x in listOf(120, 160)) assertEquals(before[x, y], after[x, y], "$x, $y")
            }
        }

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
