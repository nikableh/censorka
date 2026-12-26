package moe.nikableh.censorka.render

import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StrokeTool
import moe.nikableh.censorka.domain.document.strokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.floor
import kotlin.math.sin

/** What a brush one pixel wide covers in the file, through the mask rasterizer the app uses. */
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
        for (x in 10..90) assertTrue("column $x", pixels.count { it.first == x } in 1..2)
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
    ): Set<Pair<Int, Int>> {
        val brush = Brush(caps = caps).withImageWidth(1, size)
        val path = Document(size).strokePath(points, StrokeTool(brush, RedactionStyle.Solid(), ruler))
        val mask = AndroidMaskRasterizer().rasterize(LayerShape.Stroke(listOf(path)), 1f, size.width, size.height) ?: return emptySet()
        return mask.coverage.indices
            .filter { mask.coverage[it] != 0.toByte() }
            .map { it % mask.width + mask.left to it / mask.width + mask.top }
            .toSet()
    }
}
