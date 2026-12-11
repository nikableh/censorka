package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LayerEditsTest {
    private val square = listOf(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f), Point(0f, 10f))

    @Test
    fun nudgeMovesEveryShape() {
        val shape =
            region(
                add(RegionPrimitive.Rectangle(Point(5f, 5f), 4f, 4f, 30f)),
                subtract(RegionPrimitive.Ellipse(Point(1f, 1f), 2f, 2f)),
                add(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(1f, 2f)))),
                add(RegionPrimitive.Polygon(listOf(Point(3f, 3f)))),
            )
        val moved = nudge(testLayer(1, shape), 1f, -2f).shape as LayerShape.Region
        assertEquals(
            region(
                add(RegionPrimitive.Rectangle(Point(6f, 3f), 4f, 4f, 30f)),
                subtract(RegionPrimitive.Ellipse(Point(2f, -1f), 2f, 2f)),
                add(RegionPrimitive.Lasso(listOf(Point(1f, -2f), Point(2f, 0f)))),
                add(RegionPrimitive.Polygon(listOf(Point(4f, 1f)))),
            ),
            moved,
        )
        assertEquals(stroke(Point(1f, -2f), Point(11f, -2f)), nudge(testLayer(2, stroke(Point(0f, 0f), Point(10f, 0f))), 1f, -2f).shape)
    }

    @Test
    fun rectangleAndEllipseGrowOnEverySide() {
        val rectangle = RegionPrimitive.Rectangle(Point(5f, 5f), 10f, 4f, 20f)
        assertEquals(rectangle.copy(width = 16f, height = 10f), rectangle.grown(3f))
        assertEquals(rectangle.copy(width = 1f, height = 1f), rectangle.grown(-10f))
        val ellipse = RegionPrimitive.Ellipse(Point(5f, 5f), 10f, 4f)
        assertEquals(ellipse.copy(width = 8f, height = 2f), ellipse.grown(-1f))
        val sliver = RegionPrimitive.Rectangle(Point.Zero, 0.5f, 10f)
        assertEquals(sliver.copy(height = 1f), sliver.grown(-10f))
    }

    @Test
    fun polygonGrowsEachEdgeOutwardInEitherWinding() {
        val grown = listOf(Point(-2f, -2f), Point(12f, -2f), Point(12f, 12f), Point(-2f, 12f))
        assertEquals(grown, RegionPrimitive.Polygon(square).grown(2f).let { (it as RegionPrimitive.Polygon).points })
        assertEquals(grown.reversed(), RegionPrimitive.Lasso(square.reversed()).grown(2f).let { (it as RegionPrimitive.Lasso).points })
    }

    @Test
    fun polygonShrinkStopsAtOnePixel() {
        val shrunk = (RegionPrimitive.Polygon(square).grown(-100f) as RegionPrimitive.Polygon).points
        assertEquals(listOf(Point(4.5f, 4.5f), Point(5.5f, 4.5f), Point(5.5f, 5.5f), Point(4.5f, 5.5f)), shrunk)
    }

    @Test
    fun triangleAndThinLassoShrinkWithoutTurningOver() {
        val triangle = listOf(Point(0f, 0f), Point(10f, 0f), Point(0f, 10f))
        val thin = listOf(Point(0f, 0f), Point(100f, 100f), Point(102f, 100f), Point(2f, 0f))
        for (outline in listOf(triangle, thin, triangle.reversed())) {
            for (amount in listOf(-2f, -4f, -100f)) {
                val shrunk = (RegionPrimitive.Lasso(outline).grown(amount) as RegionPrimitive.Lasso).points
                assertEdgesKeepTheirDirection(outline, shrunk)
            }
        }
        val tiny = (RegionPrimitive.Polygon(triangle).grown(-100f) as RegionPrimitive.Polygon).points
        // Shrunk about its incentre until half a pixel of its inradius is left
        val leg = (10 * 0.5 / (5 * (2 - sqrt(2.0)))).toFloat()
        assertClose(leg, tiny[0].distanceTo(tiny[1]), 1e-3f)
        assertClose(leg, tiny[0].distanceTo(tiny[2]), 1e-3f)
    }

    @Test
    fun convexOutlinesNeverTurnOverWhenShrunkHard() {
        val random = Random(17)
        repeat(300) { case ->
            val count = random.nextInt(3, 11)
            val step = 2 * PI / count
            val radiusX = 5 + random.nextFloat() * 200
            val radiusY = 5 + random.nextFloat() * 200
            val points =
                List(count) { i ->
                    val angle = i * step + (random.nextDouble() - 0.5) * 0.4 * step
                    Point((radiusX * cos(angle)).toFloat(), (radiusY * sin(angle)).toFloat())
                }
            val shrunk = (RegionPrimitive.Polygon(points).grown(-random.nextFloat() * 300) as RegionPrimitive.Polygon).points
            assertEdgesKeepTheirDirection(points, shrunk, "case $case")
        }
    }

    @Test
    fun duplicatePointsMoveWithTheirTwin() {
        val points = listOf(Point(0f, 0f), Point(10f, 0f), Point(10f, 0f), Point(10f, 10f), Point(0f, 10f), Point(0f, 0f))
        val grown = (RegionPrimitive.Lasso(points).grown(1f) as RegionPrimitive.Lasso).points
        assertEquals(
            listOf(Point(-1f, -1f), Point(11f, -1f), Point(11f, -1f), Point(11f, 11f), Point(-1f, 11f), Point(-1f, -1f)),
            grown,
        )
    }

    @Test
    fun grownConvexOutlinesKeepEveryEdgeTheAmountAway() {
        val random = Random(99)
        repeat(300) { case ->
            val count = random.nextInt(5, 11)
            val radius = 20 + random.nextFloat() * 200
            val step = 2 * PI / count
            var points =
                List(count) { i ->
                    val angle = i * step + (random.nextDouble() - 0.5) * 0.4 * step
                    Point((200 + radius * cos(angle)).toFloat(), (200 + radius * sin(angle)).toFloat())
                }
            if (random.nextBoolean()) points = points.reversed()
            val amount = random.nextFloat() * 13 - 3
            val grown = (RegionPrimitive.Polygon(points).grown(amount) as RegionPrimitive.Polygon).points
            val centre = Point(200f, 200f)
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % count]
                for (moved in listOf(grown[i], grown[(i + 1) % count])) {
                    assertClose(amount, outwardDistance(a, b, centre, moved), 2e-3f, "case $case, edge $i")
                }
            }
        }
    }

    @Test
    fun regionGrowShrinksItsHoles() {
        val shape = region(add(rectangle(0f, 0f, 100f, 100f)), subtract(rectangle(40f, 40f, 60f, 60f)))
        assertEquals(region(add(rectangle(-5f, -5f, 105f, 105f)), subtract(rectangle(45f, 45f, 55f, 55f))), shape.grown(5f))
    }

    @Test
    fun strokeGrowsInWidthAndAtBothEnds() {
        assertEquals(stroke(Point(-2f, 0f), Point(12f, 0f), width = 8f), stroke(Point(0f, 0f), Point(10f, 0f), width = 4f).grown(2f))
        val bent = stroke(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f), width = 4f)
        assertEquals(stroke(Point(-1f, 0f), Point(10f, 0f), Point(10f, 11f), width = 6f), bent.grown(1f))
    }

    @Test
    fun strokeShrinkKeepsOnePixelOfLengthAndWidth() {
        assertEquals(stroke(Point(4.5f, 0f), Point(5.5f, 0f), width = 1f), stroke(Point(0f, 0f), Point(10f, 0f), width = 4f).grown(-10f))
        assertEquals(
            stroke(Point(-1f, 0f), Point(-1f, 0f), Point(11f, 0f), width = 12f),
            stroke(Point(0f, 0f), Point(0f, 0f), Point(10f, 0f)).grown(1f),
        )
        assertEquals(stroke(Point(3f, 3f), width = 12f), stroke(Point(3f, 3f)).grown(1f))
        assertEquals(stroke(Point(3f, 3f), Point(3f, 3f), width = 1f), stroke(Point(3f, 3f), Point(3f, 3f)).grown(-10f))
    }

    @Test
    fun setStrokeWidthClampsAndLeavesRegionsAlone() {
        assertEquals(stroke(Point.Zero, width = 1f), setStrokeWidth(testLayer(1, stroke(Point.Zero)), 0.2f).shape)
        assertEquals(stroke(Point.Zero, width = 30f), setStrokeWidth(testLayer(1, stroke(Point.Zero)), 30f).shape)
        val layer = testLayer(2, region(add(rectangle(0f, 0f, 1f, 1f))))
        assertSame(layer, setStrokeWidth(layer, 30f))
    }

    @Test
    fun extendStrokeEndProjectsOntoTheEndTangent() {
        val line = stroke(Point(0f, 0f), Point(10f, 0f))
        assertEquals(stroke(Point(0f, 0f), Point(20f, 0f)), extendStrokeEnd(line, atStart = false, newEnd = Point(20f, 5f)))
        assertEquals(stroke(Point(-4f, 0f), Point(10f, 0f)), extendStrokeEnd(line, atStart = true, newEnd = Point(-4f, 2f)))
        val bent = stroke(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f))
        assertEquals(
            stroke(Point(0f, 0f), Point(10f, 0f), Point(10f, 25f)),
            extendStrokeEnd(bent, atStart = false, newEnd = Point(3f, 25f)),
        )
    }

    @Test
    fun extendStrokeEndKeepsOnePixelAndNeedsATangent() {
        val line = stroke(Point(0f, 0f), Point(10f, 0f))
        assertEquals(stroke(Point(0f, 0f), Point(1f, 0f)), extendStrokeEnd(line, atStart = false, newEnd = Point(-5f, 3f)))
        val dot = stroke(Point(2f, 2f), Point(2f, 2f))
        assertSame(dot, extendStrokeEnd(dot, atStart = true, newEnd = Point(9f, 9f)))
    }

    /** Signed area cannot catch a triangle pushed through its incentre, but the reversed edges can. */
    private fun assertEdgesKeepTheirDirection(
        original: List<Point>,
        moved: List<Point>,
        message: String = "",
    ) {
        for (i in original.indices) {
            val j = (i + 1) % original.size
            val before = original[j] - original[i]
            val after = moved[j] - moved[i]
            assertTrue(before.x * after.x + before.y * after.y > 0, "Edge $i turned over: $original to $moved. $message")
        }
    }

    /** How far [moved] lies from the line through [a] and [b], counted positive on the side away from [centre]. */
    private fun outwardDistance(
        a: Point,
        b: Point,
        centre: Point,
        moved: Point,
    ): Float {
        val dx = b.x.toDouble() - a.x
        val dy = b.y.toDouble() - a.y
        val length = hypot(dx, dy)
        var nx = dy / length
        var ny = -dx / length
        if ((centre.x - a.x) * nx + (centre.y - a.y) * ny > 0) {
            nx = -nx
            ny = -ny
        }
        return ((moved.x - a.x) * nx + (moved.y - a.y) * ny).toFloat()
    }
}
