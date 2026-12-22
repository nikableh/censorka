package moe.nikableh.censorka.render

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A layer covers a pixel whole or not at all, so its edge in the file runs along the pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class HardEdgeTest {
    private val corners = listOf(Point(20.3f, 30.7f), Point(150.2f, 50.1f), Point(90.6f, 120.4f))

    @Test
    fun everyShapeCoversWholePixels() {
        val primitives =
            listOf(
                RegionPrimitive.Rectangle(Point(80.3f, 70.6f), 90.5f, 50.2f),
                RegionPrimitive.Rectangle(Point(80.3f, 70.6f), 90.5f, 50.2f, 33f),
                RegionPrimitive.Ellipse(Point(80.3f, 70.6f), 90.5f, 50.2f, 20f),
                RegionPrimitive.Lasso(corners),
                RegionPrimitive.Polygon(corners),
            )
        for (primitive in primitives) assertHard(LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive))))
        val hole = RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(80f, 70f), 31.4f, 22.2f))
        assertHard(LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitives.first()), hole)))
    }

    @Test
    fun everyStrokeAndEraseCoversWholePixels() {
        for (caps in EndCaps.entries) {
            val stroke = StrokePath(corners, 23.4f, caps, RedactionStyle.Solid())
            val erase = StrokePath(listOf(Point(60f, 10f), Point(75.5f, 110f)), 12.6f, caps)
            assertHard(LayerShape.Stroke(listOf(stroke)))
            assertHard(LayerShape.Stroke(listOf(stroke, erase)))
        }
    }

    private fun assertHard(shape: LayerShape) {
        for (scale in listOf(1f, 0.37f, 2.6f)) {
            val mask = AndroidMaskRasterizer().rasterize(shape, scale, (200 * scale).toInt(), (160 * scale).toInt())!!
            assertEquals("$shape at $scale", setOf(0, 255), mask.coverage.map { it.toInt() and 0xFF }.toSet())
        }
    }
}
