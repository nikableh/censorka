package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HitTestTest {
    private fun document(vararg layers: Layer) = Document(ImageSize(1000, 1000), layers = layers.toList())

    private val square = region(add(rectangle(0f, 0f, 100f, 100f)))

    @Test
    fun topmostVisibleLayerWins() {
        val doc = document(testLayer(1, square), testLayer(2, square), testLayer(3, square, hidden = true))
        assertEquals(LayerId(2), hitTest(doc, Point(50f, 50f), 0f))
    }

    @Test
    fun lockedLayersAreHitAndHiddenOnesNever() {
        assertEquals(LayerId(1), hitTest(document(testLayer(1, square, locked = true)), Point(50f, 50f), 0f))
        assertNull(hitTest(document(testLayer(1, square, hidden = true)), Point(50f, 50f), 0f))
        assertNull(hitTest(document(testLayer(1, square)), Point(150f, 50f), 0f))
    }

    @Test
    fun strokeIsHitWithinHalfItsWidthPlusSlop() {
        val line = stroke(Point(0f, 0f), Point(100f, 0f), width = 10f)
        assertTrue(line.isHit(Point(50f, 5.9f), 1f))
        assertFalse(line.isHit(Point(50f, 6.1f), 1f))
        assertTrue(line.isHit(Point(105.9f, 0f), 1f))
        assertFalse(line.isHit(Point(106.1f, 0f), 1f))
        assertTrue(stroke(Point(10f, 10f), width = 4f).isHit(Point(12f, 10f), 0f))
        assertFalse(stroke().isHit(Point.Zero, 100f))
    }

    @Test
    fun aFlatFreehandStrokeIsHitOnItsSquaresCorners() {
        val flat = stroke(Point(0f, 0f), Point(100f, 60f), width = 10f).withCaps(EndCaps.Flat)
        // Behind the start, where the round reach and a butt end both stop short
        assertTrue(flat.isHit(Point(-4.9f, 4.9f), 0f))
        assertFalse(flat.withCaps(EndCaps.Round).isHit(Point(-4.9f, 4.9f), 0f))
        assertTrue(flat.isHit(Point(-5.9f, 5.9f), 1f))
        assertFalse(flat.isHit(Point(-6.1f, 0f), 1f))
    }

    /** A path far from the finger is passed over by its box, which must never cost a hit the path itself would give. */
    @Test
    fun theBoxNeverRulesOutAHit() {
        val random = Random(7)
        repeat(60) { round ->
            val width = 4f + random.nextFloat() * 60f
            val points = List(1 + random.nextInt(12)) { Point(random.nextFloat() * 200f, random.nextFloat() * 200f) }
            val stamp = if (round % 3 == 0) 0f else random.nextFloat() * 90f
            val stretch = if (round % 2 == 0) null else Stretch(1f + random.nextFloat() * 3f, random.nextFloat() * 180f)
            val flat = StrokePath(points, width, EndCaps.Flat, stampDegrees = stamp, stretch = stretch)
            val line = StrokePath(points, width, EndCaps.Round)
            for (slop in listOf(0f, 1f, 40f)) {
                repeat(200) {
                    val at = Point(random.nextFloat() * 500f - 150f, random.nextFloat() * 500f - 150f)
                    val onFlat =
                        if (stretch == null) {
                            squareSweepCovers(points, width, at, slop, stamp)
                        } else {
                            flat.sweep().any { RegionPrimitive.Polygon(it.corners()).contains(at, slop) }
                        }
                    assertEquals(onFlat, LayerShape.Stroke(listOf(flat)).isHit(at, slop), "$flat at $at by $slop")
                    val onLine = distanceToPolyline(at, points, closed = false) <= width / 2.0 + slop
                    assertEquals(onLine, LayerShape.Stroke(listOf(line)).isHit(at, slop), "$line at $at by $slop")
                }
            }
        }
    }

    @Test
    fun theBoxOfAStretchedDotLeavesRoomForTheSlopAllRound() {
        val stretch = Stretch(3f, 25f)
        val dot = LayerShape.Stroke(listOf(StrokePath(listOf(Point(50f, 50f)), 20f, EndCaps.Round, stretch = stretch)))
        for (degrees in 0 until 360 step 5) {
            val out = stretch.map(Point(1f, 0f).turned(degrees.toFloat()))
            val edge = Point(50f, 50f) + out * 10f
            assertTrue(dot.isHit(edge + out * (11.9f / out.distanceTo(Point.Zero)), 12f), "$degrees")
            assertFalse(dot.isHit(edge + out * (12.1f / out.distanceTo(Point.Zero)), 12f), "$degrees")
        }
    }

    @Test
    fun turnedRectangleIsHitOnItsOwnSideOnly() {
        val bar = RegionPrimitive.Rectangle(Point.Zero, 100f, 4f, rotationDegrees = 30f)
        val radians = 30 * PI / 180
        val alongClockwise = Point((45 * cos(radians)).toFloat(), (45 * sin(radians)).toFloat())
        assertTrue(bar.contains(alongClockwise))
        assertFalse(bar.contains(Point(alongClockwise.x, -alongClockwise.y)))
    }

    @Test
    fun turnedEllipseIsHitAlongItsLongAxis() {
        val ellipse = RegionPrimitive.Ellipse(Point(10f, 10f), 100f, 10f, rotationDegrees = 90f)
        assertTrue(ellipse.contains(Point(10f, 55f)))
        assertFalse(ellipse.contains(Point(55f, 10f)))
        assertFalse(ellipse.contains(Point(14f, 52f)))
    }

    @Test
    fun lastPartContainingThePointDecides() {
        val ring = region(add(rectangle(0f, 0f, 100f, 100f)), subtract(rectangle(20f, 20f, 80f, 80f)))
        assertTrue(ring.isHit(Point(10f, 50f), 0f))
        assertFalse(ring.isHit(Point(50f, 50f), 0f))
        val island = region(add(rectangle(0f, 0f, 100f, 100f)), subtract(rectangle(20f, 20f, 80f, 80f)), add(rectangle(40f, 40f, 60f, 60f)))
        assertTrue(island.isHit(Point(50f, 50f), 0f))
        assertFalse(island.isHit(Point(30f, 50f), 0f))
    }

    @Test
    fun slopWidensRegionsAndShrinksTheirHoles() {
        val ring = region(add(rectangle(0f, 0f, 100f, 100f)), subtract(rectangle(20f, 20f, 80f, 80f)))
        assertTrue(ring.isHit(Point(-1.5f, 50f), 2f))
        assertFalse(ring.isHit(Point(-2.5f, 50f), 2f))
        assertTrue(ring.isHit(Point(21.5f, 50f), 2f))
        assertFalse(ring.isHit(Point(22.5f, 50f), 2f))
        val polygon = RegionPrimitive.Polygon(listOf(Point(0f, 0f), Point(10f, 0f), Point(0f, 10f)))
        assertTrue(polygon.contains(Point(-0.5f, 5f), 1f))
        assertFalse(polygon.contains(Point(0.5f, 5f), -1f))
        assertTrue(polygon.contains(Point(2f, 2f), -1f))
    }

    @Test
    fun selfCrossingOutlineFillsByTheNonzeroRule() {
        val star =
            (0 until 5).map { i ->
                val angle = -PI / 2 + i * 4 * PI / 5
                Point((100 * cos(angle)).toFloat(), (100 * sin(angle)).toFloat())
            }
        assertEquals(2, abs(windingNumber(star, Point.Zero)))
        assertTrue(RegionPrimitive.Lasso(star).contains(Point.Zero))
        assertTrue(RegionPrimitive.Polygon(star).contains(Point(0f, -80f)))
        assertFalse(RegionPrimitive.Polygon(star).contains(Point(100f, 100f)))
    }

    @Test
    fun windingNumberMatchesAnAngleSumForRandomOutlines() {
        val random = Random(42)
        var insideCount = 0
        var evenInsideCount = 0
        var checked = 0
        while (checked < 1000) {
            val outline = List(random.nextInt(3, 13)) { Point(random.nextFloat() * 100, random.nextFloat() * 100) }
            val point = Point(random.nextFloat() * 100, random.nextFloat() * 100)
            if (distanceToPolyline(point, outline, closed = true) < 1e-2) continue
            val expected = angleSumWinding(outline, point)
            assertEquals(expected, windingNumber(outline, point), "outline $outline, point $point")
            assertEquals(expected != 0, RegionPrimitive.Polygon(outline).contains(point))
            if (expected != 0) insideCount++
            // Where even-odd and nonzero disagree
            if (expected != 0 && expected % 2 == 0) evenInsideCount++
            checked++
        }
        assertTrue(insideCount > 50, "Too few inside cases: $insideCount")
        assertTrue(evenInsideCount > 5, "Too few cases where the fill rule matters: $evenInsideCount")
    }

    private fun angleSumWinding(
        outline: List<Point>,
        point: Point,
    ): Int {
        var total = 0.0
        for (i in outline.indices) {
            val ax = outline[i].x.toDouble() - point.x
            val ay = outline[i].y.toDouble() - point.y
            val b = outline[(i + 1) % outline.size]
            val bx = b.x.toDouble() - point.x
            val by = b.y.toDouble() - point.y
            total += atan2(ax * by - ay * bx, ax * bx + ay * by)
        }
        return (total / (2 * PI)).roundToInt()
    }
}
