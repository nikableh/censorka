package moe.nikableh.censorka.render

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.render.Mask
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.domain.render.SmartFillColours
import moe.nikableh.censorka.platform.AppDispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Erases through the mask rasterizer the app uses. The shared tests draw masks from the hit test instead. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class EraseMaskTest {
    private val size = ImageSize(240, 160)
    private val renderer = RedactionRenderer(AndroidMaskRasterizer(), AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined))
    private val image =
        Random(5).let { random -> IntArray(size.width * size.height) { OPAQUE or random.nextInt(0x1000000) } }

    private fun path(
        vararg points: Point,
        width: Float,
        caps: EndCaps = EndCaps.Round,
        style: RedactionStyle? = null,
    ) = StrokePath(points.toList(), width, caps, style)

    /** Painted, erased, painted again over the erased spot at the first width and erased beside it, in mixed caps. */
    private fun layered(style: RedactionStyle) =
        LayerShape.Stroke(
            listOf(
                path(Point(30f, 60f), Point(120f, 70f), Point(210f, 60f), width = 40f, style = style),
                path(Point(60f, 90f), Point(180f, 100f), width = 30f, caps = EndCaps.Flat, style = style),
                path(Point(110f, 20f), Point(130f, 90f), Point(110f, 140f), width = 36f),
                path(Point(170f, 40f), Point(180f, 80f), width = 24f, caps = EndCaps.Flat),
                path(Point(90f, 70f), Point(150f, 70f), width = 40f, style = style),
                path(Point(60f, 60f), width = 20f),
            ),
        )

    @Test
    fun theMaskIsWhatTheHitTestSays() {
        val shape = layered(RedactionStyle.Solid())
        val mask = AndroidMaskRasterizer().rasterize(shape, 1f, size.width, size.height)!!
        var covered = 0
        for (y in 0 until size.height) {
            for (x in 0 until size.width) {
                val hits = listOf(0f, 0.5f, 1f).flatMap { dx -> listOf(0f, 0.5f, 1f).map { dy -> shape.isHit(Point(x + dx, y + dy), 0f) } }
                // Antialiasing blends only the pixels an edge runs through
                if (hits.distinct().size != 1) continue
                assertEquals("at $x, $y", if (hits.first()) 255f else 0f, mask.reach(x, y).toFloat(), 16f)
                if (hits.first()) covered++
            }
        }
        assertTrue(covered > 1000)
    }

    @Test
    fun theExportUncoversWhatThePreviewDoes() {
        val smartFill = SmartFillColours { 0x4080C0 }
        for (style in listOf(RedactionStyle.Solid(), RedactionStyle.Blur(0.5f), RedactionStyle.Pixelate(0.5f), RedactionStyle.SmartFill)) {
            val below =
                layered(
                    style,
                ).copy(paths = listOf(path(Point(20f, 130f), Point(220f, 130f), width = 30f, style = RedactionStyle.Solid(0xAA3311))))
            val erased = document(below, layered(style))
            val preview = render(erased, RenderMode.Preview, smartFill)
            val export = render(erased, RenderMode.Export, smartFill)
            assertArrayEquals("$style", preview, export)

            val painted = render(document(below, layered(style).let { it.copy(paths = it.painted) }), RenderMode.Export, smartFill)
            // The middle of the erase, and a spot painted over it since
            assertEquals("$style", image[40 * size.width + 116], export[40 * size.width + 116])
            assertEquals("$style", painted[70 * size.width + 122], export[70 * size.width + 122])
            // The layer below keeps its redaction where this one is gone
            assertEquals("$style", OPAQUE or 0xAA3311, export[130 * size.width + 114])
        }
    }

    /** The soft edges of both run through the same pixels, where multiplying the two would leave a quarter. */
    @Test
    fun anEraseExactlyAlongAStrokeLeavesNoOutline() {
        for (caps in EndCaps.entries) {
            for (scale in listOf(1f, 0.37f, 2.6f)) {
                for (degrees in 0..85 step 5) {
                    val from = Point(60.3f, 30.6f)
                    val along = Point(cos(degrees * PI / 180).toFloat(), sin(degrees * PI / 180).toFloat()) * 100f
                    val erase = path(from, from + along, width = 33f, caps = caps)
                    val stroke = erase.copy(style = RedactionStyle.Solid())
                    assertEquals("$caps at $degrees, $scale", 0, coverage(scale, stroke, erase).max())

                    // A finger's many points make a slightly different edge, so a trace of it may stay
                    val finger = stroke.copy(points = (0..40).map { from + along * (it / 40f) })
                    val edge = coverage(scale, finger).withIndex().filter { it.value in 1..254 }.map { it.index }
                    val left = coverage(scale, finger, erase).let { all -> edge.map { all[it] }.average() }
                    assertTrue("$caps at $degrees, $scale leaves $left", left < 12)
                }
            }
        }
    }

    private fun coverage(
        scale: Float,
        vararg paths: StrokePath,
    ): List<Int> {
        val shape = LayerShape.Stroke(paths.toList())
        val mask = AndroidMaskRasterizer().rasterize(shape, scale, (size.width * scale).toInt(), (size.height * scale).toInt())!!
        return mask.coverage.map { it.toInt() and 0xFF }
    }

    private fun Mask.reach(
        x: Int,
        y: Int,
    ): Int = if (x in left until left + width && y in top until top + height) at(x, y) else 0

    private fun document(vararg shapes: LayerShape) = shapes.fold(Document(size)) { document, shape -> document.addLayer(shape).first }

    private fun render(
        document: Document,
        mode: RenderMode,
        smartFill: SmartFillColours,
    ): IntArray {
        val pixels = Pixels(size.width, size.height, image.copyOf())
        runBlocking { renderer.render(document, pixels, mode, smartFill) }
        return pixels.argb
    }

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
