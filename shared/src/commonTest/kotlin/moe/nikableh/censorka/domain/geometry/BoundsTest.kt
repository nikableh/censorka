package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoundsTest {
    @Test
    fun strokeReachesHalfItsWidthOutOnEverySide() {
        assertClose(Rect(-5f, 5f, 105f, 65f), stroke(Point(0f, 10f), Point(100f, 60f), width = 10f).bounds()!!)
        assertClose(Rect(5f, 5f, 15f, 15f), stroke(Point(10f, 10f), width = 10f).bounds()!!)
    }

    @Test
    fun rectangleTurnedAQuarterSwapsSides() {
        val turned = RegionPrimitive.Rectangle(Point(50f, 50f), 20f, 4f, rotationDegrees = 90f)
        assertClose(Rect(48f, 40f, 52f, 60f), turned.bounds()!!)
    }

    @Test
    fun rectangleTurned45DegreesReachesItsCorners() {
        val half = ((10 + 2) * sqrt(0.5)).toFloat()
        val turned = RegionPrimitive.Rectangle(Point.Zero, 20f, 4f, rotationDegrees = 45f)
        assertClose(Rect(-half, -half, half, half), turned.bounds()!!)
    }

    @Test
    fun turnedEllipseBoundsTouchItsOutline() {
        val random = Random(7)
        repeat(300) { case ->
            val ellipse =
                RegionPrimitive.Ellipse(
                    Point(random.nextFloat() * 200, random.nextFloat() * 200),
                    1 + random.nextFloat() * 300,
                    1 + random.nextFloat() * 300,
                    random.nextFloat() * 720 - 360,
                )
            val bounds = ellipse.bounds()!!
            val outline = ellipseOutline(ellipse, 3600)
            val reached = Rect.of(outline)
            assertTrue(outline.all { it in bounds.inflate(1e-3f) }, "case $case, $ellipse")
            assertClose(reached, bounds, 0.05f)
        }
    }

    @Test
    fun regionCoversItsAddPartsOnly() {
        val shape = region(add(rectangle(0f, 0f, 10f, 10f)), subtract(rectangle(-50f, -50f, 50f, 50f)), add(rectangle(20f, 0f, 30f, 5f)))
        assertClose(Rect(0f, 0f, 30f, 10f), shape.bounds()!!)
    }

    @Test
    fun lassoAndPolygonCoverTheirPoints() {
        val points = listOf(Point(3f, 4f), Point(-2f, 9f), Point(7f, 1f))
        assertClose(Rect(-2f, 1f, 7f, 9f), RegionPrimitive.Lasso(points).bounds()!!)
        assertClose(Rect(-2f, 1f, 7f, 9f), RegionPrimitive.Polygon(points).bounds()!!)
    }

    @Test
    fun emptyShapesHaveNoBounds() {
        assertNull(stroke().bounds())
        assertNull(LayerShape.Region(emptyList()).bounds())
        assertNull(region(subtract(rectangle(0f, 0f, 1f, 1f))).bounds())
        assertNull(RegionPrimitive.Polygon(emptyList()).bounds())
    }

    private fun ellipseOutline(
        ellipse: RegionPrimitive.Ellipse,
        samples: Int,
    ): List<Point> {
        val radians = ellipse.rotationDegrees * PI / 180
        return (0 until samples).map { i ->
            val t = 2 * PI * i / samples
            val x = ellipse.width / 2 * cos(t)
            val y = ellipse.height / 2 * sin(t)
            Point(
                (ellipse.center.x + x * cos(radians) - y * sin(radians)).toFloat(),
                (ellipse.center.y + x * sin(radians) + y * cos(radians)).toFloat(),
            )
        }
    }
}
