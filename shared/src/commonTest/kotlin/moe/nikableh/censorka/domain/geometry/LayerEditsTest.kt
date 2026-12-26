package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class LayerEditsTest {
    @Test
    fun aMoveTakesEveryShapeAlong() {
        val shape =
            region(
                add(RegionPrimitive.Rectangle(Point(5f, 5f), 4f, 4f, 30f)),
                subtract(RegionPrimitive.Ellipse(Point(1f, 1f), 2f, 2f)),
                add(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(1f, 2f)))),
                add(RegionPrimitive.Polygon(listOf(Point(3f, 3f)))),
            )
        val moved = shape.translated(Point(1f, -2f))
        assertEquals(
            region(
                add(RegionPrimitive.Rectangle(Point(6f, 3f), 4f, 4f, 30f)),
                subtract(RegionPrimitive.Ellipse(Point(2f, -1f), 2f, 2f)),
                add(RegionPrimitive.Lasso(listOf(Point(1f, -2f), Point(2f, 0f)))),
                add(RegionPrimitive.Polygon(listOf(Point(4f, 1f)))),
            ),
            moved,
        )
        assertEquals(
            stroke(Point(1f, -2f), Point(11f, -2f)),
            stroke(Point(0f, 0f), Point(10f, 0f)).translated(Point(1f, -2f)),
        )
    }

    @Test
    fun aScaledStrokeLayerScalesItsPointsAndWidthsAboutTheAnchor() {
        val layer =
            LayerShape.Stroke(
                listOf(
                    StrokePath(listOf(Point(10f, 10f), Point(30f, 10f)), 8f, EndCaps.Round),
                    StrokePath(listOf(Point(10f, 20f), Point(10f, 40f)), 4f, EndCaps.Flat, RedactionStyle.Blur(0.5f)),
                ),
            )
        val scaled = layer.scaled(Point(10f, 10f), 1.5f)
        assertEquals(listOf(Point(10f, 10f), Point(40f, 10f)), scaled.paths[0].points)
        assertEquals(listOf(Point(10f, 25f), Point(10f, 55f)), scaled.paths[1].points)
        assertEquals(listOf(12f, 6f), scaled.paths.map { it.width })
        assertEquals(layer.paths.map { it.style to it.caps }, scaled.paths.map { it.style to it.caps })
    }

    @Test
    fun aScaledStrokeLayerStopsWhereItsThinnestPathKeepsOnePixel() {
        val layer =
            LayerShape.Stroke(
                listOf(
                    StrokePath(listOf(Point(0f, 0f), Point(40f, 0f)), 8f, EndCaps.Round),
                    StrokePath(listOf(Point(0f, 10f), Point(40f, 10f)), 2f, EndCaps.Round),
                ),
            )
        assertEquals(listOf(4f, 1f), layer.scaled(Point.Zero, 0.1f).paths.map { it.width })
        assertEquals(listOf(4f, 1f), layer.scaled(Point.Zero, -3f).paths.map { it.width })
        assertEquals(layer, layer.scaled(Point.Zero, Float.NaN))
    }
}
