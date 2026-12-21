package moe.nikableh.censorka.render

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.random.Random

/** Merge down through the antialiased mask rasterizer the app uses. The shared tests draw masks from the hit test instead. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MergedMaskTest {
    private val size = ImageSize(240, 160)
    private val rasterizer = AndroidMaskRasterizer()
    private val renderer = RedactionRenderer(rasterizer, AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined))
    private val erased =
        LayerShape.Stroke(
            listOf(
                StrokePath(listOf(Point(20.3f, 60.4f), Point(210.6f, 71.2f)), 33f, EndCaps.Round),
                StrokePath(listOf(Point(110f, 20f), Point(121f, 120f)), 25f, EndCaps.Round, style = null),
            ),
        )
    private val shapes =
        listOf(
            area(RegionPrimitive.Rectangle(Point(70.4f, 80.3f), 90f, 61f), RegionPrimitive.Ellipse(Point(70f, 80f), 31f, 22f)),
            area(RegionPrimitive.Ellipse(Point(140.2f, 90.7f), 91f, 47f, rotationDegrees = 25f)),
            area(RegionPrimitive.Rectangle(Point(150f, 70f), 71f, 40f, rotationDegrees = 33f)),
            LayerShape.Stroke.single(listOf(Point(30.5f, 30.2f), Point(180.1f, 118.4f)), 27f, EndCaps.Flat, ruler = true),
            erased,
        )

    private fun area(
        add: RegionPrimitive,
        hole: RegionPrimitive? = null,
    ) = LayerShape.Region(listOfNotNull(RegionPart(CombineOp.Add, add), hole?.let { RegionPart(CombineOp.Subtract, it) }))

    private fun document(shapes: List<LayerShape>) = shapes.fold(Document(size)) { document, shape -> document.addLayer(shape).first }

    private fun Document.allMerged(): Document = if (layers.size < 2) this else mergeDown(layers.last().id)!!.first.allMerged()

    private fun render(
        document: Document,
        mode: RenderMode,
    ): IntArray {
        val random = Random(5)
        val pixels = Pixels(size.width, size.height, IntArray(size.width * size.height) { OPAQUE or random.nextInt(0x1000000) })
        runBlocking { renderer.render(document, pixels, mode) { 0x4080C0 } }
        return pixels.argb
    }

    @Test
    fun aMergeChangesNoPixelButForStrength() {
        val styles =
            listOf(RedactionStyle.Solid(0x112233), RedactionStyle.Blur(0.7f), RedactionStyle.Solid(0xAABBCC), RedactionStyle.SmartFill)
        val random = Random(11)
        repeat(10) { case ->
            val kinds = styles.shuffled(random)
            val before = document(shapes.shuffled(random).take(4).mapIndexed { i, shape -> shape.withStyle(kinds[i]) })
            for (mode in listOf(RenderMode.Preview, RenderMode.Export)) {
                assertArrayEquals("$case in $mode", render(before, mode), render(before.allMerged(), mode))
            }
        }
    }

    /**
     * A dragged layer is drawn from this one mask of all the parts. Only straight edges, since how the rasterizer softens
     * a curve depends on how large its canvas is, for one shape too.
     */
    @Test
    fun theWholeLayerCoversWhatItsPartsAddUpTo() {
        val straight =
            listOf(
                area(RegionPrimitive.Rectangle(Point(70.4f, 80.3f), 90f, 61f), RegionPrimitive.Rectangle(Point(70f, 80f), 31f, 22f, 10f)),
                area(RegionPrimitive.Rectangle(Point(150f, 70f), 71f, 40f, rotationDegrees = 33f)),
                LayerShape.Stroke.single(listOf(Point(30.5f, 30.2f), Point(180.1f, 118.4f)), 27f, EndCaps.Flat, ruler = true),
            )
        for (scale in listOf(1f, 0.37f, 1.7f)) {
            val width = (size.width * scale).toInt()
            val height = (size.height * scale).toInt()
            val whole =
                rasterizer.rasterize(
                    document(straight)
                        .allMerged()
                        .layers
                        .single()
                        .shape,
                    scale,
                    width,
                    height,
                )!!
            val parts = straight.map { rasterizer.rasterize(it, scale, width, height)!! }
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val sum = parts.sumOf { it.reach(x, y) }.coerceAtMost(255)
                    assertEquals("$x, $y at $scale", sum.toFloat(), whole.reach(x, y).toFloat(), 1f)
                }
            }
        }
    }

    @Test
    fun aStrokeAndAnAreaThatMeetInsideAPixelLeaveNoSeam() {
        for (style in listOf(RedactionStyle.Blur(1f), RedactionStyle.Pixelate(1f))) {
            // 40 px high in all, so the one bar that covers both has the strength of the area
            val bar = LayerShape.Stroke.single(listOf(Point(20f, 60f), Point(100.5f, 60f)), 40f, EndCaps.Flat, ruler = true)
            val area = area(RegionPrimitive.Rectangle(Point(160.25f, 60f), 119.5f, 40f))
            val one = LayerShape.Stroke.single(listOf(Point(20f, 60f), Point(220f, 60f)), 40f, EndCaps.Flat, ruler = true)
            val alone = render(document(listOf(one.withStyle(style))), RenderMode.Export)
            val met = render(document(listOf(bar.withStyle(style), area.withStyle(style))).allMerged(), RenderMode.Export)
            val seam = (44 until 76).maxOf { y -> listOf(0, 8, 16).maxOf { abs(channel(alone, y, it) - channel(met, y, it)) } }
            assertTrue("$style leaves a seam of $seam levels", seam <= 2)
        }
    }

    private fun Mask.reach(
        x: Int,
        y: Int,
    ): Int = if (x in left until left + width && y in top until top + height) at(x, y) else 0

    private fun channel(
        pixels: IntArray,
        y: Int,
        shift: Int,
    ) = pixels[y * size.width + 100] shr shift and 0xFF

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
