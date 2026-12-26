package moe.nikableh.censorka.render

import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StrokeTool
import moe.nikableh.censorka.domain.document.strokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.Stretch
import moe.nikableh.censorka.domain.geometry.rotated
import moe.nikableh.censorka.domain.geometry.scaled
import moe.nikableh.censorka.domain.geometry.stretched
import moe.nikableh.censorka.domain.geometry.transformed
import moe.nikableh.censorka.domain.geometry.translated
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** What a brush one pixel wide covers in the file and in a smaller preview, through the mask rasterizer the app uses. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PixelBrushTest {
    private val size = ImageSize(3000, 4000)

    @Test
    fun aTapCoversThePixelUnderTheFingerAlone() {
        for (caps in EndCaps.entries) {
            for ((x, y) in listOf(0 to 0, 50 to 40, 2999 to 3999)) {
                for (point in withinPixel(x, y)) assertEquals("$caps at $point", setOf(x to y), covered(listOf(point), caps))
            }
        }
    }

    @Test
    fun aTapAlongTheRulerCoversOnePixel() {
        // The band ends at 100, so a finger over it draws half a pixel above
        val ruler = StrokeTool.Ruler(0f, RulerPlace(Point(500f, 140f), halfHeight = 40f))
        for (point in withinPixel(50, 110)) assertEquals("$point", setOf(50 to 99), covered(listOf(point), EndCaps.Flat, ruler))
    }

    @Test
    fun aLineIsOnePixelThickWithNoGaps() {
        val diagonal = (0..300).map { Point(10 + it / 5f, 10 + it / 5f) }
        for (caps in EndCaps.entries) {
            assertEquals("$caps", (10..70).map { it to it }.toSet(), covered(diagonal, caps))
        }
        val wobble = (0..400).map { Point(10 + it / 5f, 50 + 1.3f * sin(it / 9f)) }
        val under = wobble.map { floor(it.x).toInt() to floor(it.y).toInt() }.toSet()
        for (caps in EndCaps.entries) assertEquals("$caps", under, covered(wobble, caps))
    }

    @Test
    fun aFastLineHasNoGaps() {
        val pixels = covered(listOf(Point(10.2f, 10.9f), Point(90.7f, 43.1f)), EndCaps.Flat)
        for (x in 10..90) assertTrue("column $x", pixels.count { it.first == x } == 1)
    }

    @Test
    fun aMovedDrawingCoversTheSamePixelsFurtherAlong() {
        val drawing = (0..400).map { Point(100 + it / 5f, 500 + 9.3f * sin(it / 9f)) }
        val before = covered(drawing, EndCaps.Round)
        for (delta in listOf(Point(3.4f, 5.4f), Point(3.6f, -5.7f), Point(0.5f, 0.5f), Point(-7.2f, 0.9f))) {
            val (dx, dy) = floor(delta.x + 0.5f).toInt() to floor(delta.y + 0.5f).toInt()
            val after = pixels(stroke(drawing).transformed(LayerTransform(delta)))
            assertEquals("$delta", before.map { it.first + dx to it.second + dy }.toSet(), after)
        }
    }

    @Test
    fun aMovedOrTurnedOrResizedTapStaysInTheEditorAndTheFile() {
        val random = Random(1)
        for (width in 1..3) {
            for (caps in EndCaps.entries) {
                repeat(60) {
                    val at = Point(400 + random.nextFloat() * 200, 400 + random.nextFloat() * 200)
                    val tap = stroke(listOf(at), width, caps)
                    val delta = Point(random.nextFloat() * 9, random.nextFloat() * 9)
                    val changed =
                        listOf(
                            tap,
                            tap.transformed(LayerTransform(delta)),
                            tap.rotated(Point(300f, 300f), random.nextFloat() * 90),
                            tap.scaled(Point(300f, 300f), 0.6f),
                        )
                    for (shape in changed) {
                        for (scale in listOf(1f, 0.9f, 0.45f, 0.1f)) assertTrue("$shape at $scale", pixels(shape, scale).isNotEmpty())
                    }
                }
            }
        }
    }

    @Test
    fun aTapStretchedOneWayKeepsItsLength() {
        val random = Random(1)
        for (caps in EndCaps.entries) {
            for (degrees in listOf(0f, 30f, 90f)) {
                repeat(20) {
                    val at = Point(400 + random.nextFloat() * 200, 400 + random.nextFloat() * 200)
                    val moved = stroke(listOf(at), 1, caps).stretched(at, Stretch(20f, 0f)).rotated(Point(500f, 500f), degrees)
                    for (scale in listOf(1f, 0.45f)) {
                        val pixels = pixels(moved, scale)
                        val across = pixels.maxOf { it.first } - pixels.minOf { it.first } + 1
                        val down = pixels.maxOf { it.second } - pixels.minOf { it.second } + 1
                        assertEquals("$degrees at $scale", 20f * scale, hypot(across - 1f, down - 1f) + 1f, 2f)
                        assertTrue("$degrees at $scale has gaps", pixels.size >= maxOf(across, down))
                    }
                }
            }
        }
    }

    @Test
    fun aMovedErasedTapShowsTheImageInTheEditorAndTheFile() {
        val random = Random(1)
        val solid = stroke(listOf(Point(500f, 500f)), 300, EndCaps.Flat)
        repeat(60) {
            val at = Point(400 + random.nextFloat() * 200, 400 + random.nextFloat() * 200)
            val erased = solid.copy(paths = solid.paths + stroke(listOf(at)).paths.map { it.copy(style = null) })
            val delta = LayerTransform(Point(random.nextFloat() * 9, random.nextFloat() * 9))
            for (scale in listOf(1f, 0.9f, 0.45f)) {
                val whole = pixels(solid.translated(delta.delta), scale)
                assertEquals("$at at $scale", 1, (whole - pixels(erased.translated(delta.delta), scale)).size)
            }
        }
    }

    @Test
    fun aTurnedLineHasNoGapsAndStaysOnePixelThick() {
        val line = stroke(listOf(Point(400f, 500f), Point(600f, 500f)))
        for (degrees in 0..44 step 4) {
            for (scale in listOf(1f, 0.45f)) {
                val columns = pixels(line.rotated(Point(500f, 500f), degrees.toFloat()), scale).groupBy { it.first }
                assertEquals("$degrees at $scale", (columns.keys.min()..columns.keys.max()).toSet(), columns.keys)
                assertTrue("$degrees at $scale", columns.values.all { it.size == 1 })
            }
        }
    }

    /** Taps all over the pixel at [x], [y]. */
    private fun withinPixel(
        x: Int,
        y: Int,
    ) = (0 until 10).flatMap { dx -> (0 until 10).map { dy -> Point(x + dx / 10f + 0.05f, y + dy / 10f + 0.05f) } }

    private fun covered(
        points: List<Point>,
        caps: EndCaps,
        ruler: StrokeTool.Ruler? = null,
    ) = pixels(stroke(points, 1, caps, ruler))

    private fun stroke(
        points: List<Point>,
        width: Int = 1,
        caps: EndCaps = EndCaps.Round,
        ruler: StrokeTool.Ruler? = null,
    ): LayerShape.Stroke {
        val brush = Brush(caps = caps).withImageWidth(width, size)
        return LayerShape.Stroke(listOf(Document(size).strokePath(points, StrokeTool(brush, RedactionStyle.Solid(), ruler))))
    }

    private fun pixels(
        shape: LayerShape,
        scale: Float = 1f,
    ): Set<Pair<Int, Int>> {
        val (width, height) = (size.width * scale).toInt() to (size.height * scale).toInt()
        val mask = AndroidMaskRasterizer().rasterize(shape, scale, width, height) ?: return emptySet()
        return mask.coverage.indices
            .filter { mask.coverage[it] != 0.toByte() }
            .map { it % mask.width + mask.left to it / mask.width + mask.top }
            .toSet()
    }
}
