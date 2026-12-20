package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SquareSweepTest {
    private val diagonal = listOf(Point(20f, 20f), Point(50f, 40f), Point(70f, 45f))

    // Turns through every direction, with points closer together than a pixel and a wobble between them
    private val curve =
        (0..300).map { i ->
            val t = i / 300.0 * 5.0
            val wobble = if (i % 2 == 0) 0.3 else -0.3
            Point((60 + 35 * cos(t) + wobble).toFloat(), (60 + 35 * sin(t) - wobble).toFloat())
        }
    private val backAndForth = listOf(Point(20f, 50f), Point(80f, 50f), Point(30f, 52f), Point(90f, 70f), Point(40f, 30f))

    @Test
    fun onlyFlatCapsOffTheRulerSweepASquare() {
        assertTrue(LayerShape.Stroke.single(diagonal, 10f, EndCaps.Flat).let { it.paths.single().sweepsSquare(it.ruler) })
        assertFalse(LayerShape.Stroke.single(diagonal, 10f, EndCaps.Round).let { it.paths.single().sweepsSquare(it.ruler) })
        assertFalse(
            LayerShape.Stroke.single(diagonal.take(2), 10f, EndCaps.Flat, ruler = true).let { it.paths.single().sweepsSquare(it.ruler) },
        )
        // A ruler tap has no direction for butt ends, so it is a square as before
        assertTrue(
            LayerShape.Stroke.single(diagonal.take(1), 10f, EndCaps.Flat, ruler = true).let { it.paths.single().sweepsSquare(it.ruler) },
        )
    }

    @Test
    fun aTapIsOneUprightSquare() {
        val polygons = squareSweep(listOf(Point(30f, 40f)), 10f)
        assertEquals(1, polygons.size)
        assertEquals(Rect(25f, 35f, 35f, 45f), Rect.of(polygons[0].corners()))
        assertTrue(squareSweepCovers(listOf(Point(30f, 40f)), 10f, Point(34.9f, 35.1f)))
        assertFalse(squareSweepCovers(listOf(Point(30f, 40f)), 10f, Point(35.1f, 40f)))
    }

    @Test
    fun theEndsAreWholeSquares() {
        // Past the start, against the way the stroke goes, where a butt end leaves nothing
        assertTrue(squareSweepCovers(diagonal, 16f, Point(12.5f, 27.5f)))
        assertTrue(squareSweepCovers(diagonal, 16f, Point(77.5f, 37.5f)))
        assertFalse(squareSweepCovers(diagonal, 16f, Point(11.5f, 27.5f)))
        // Inside the hull between the first two squares, off both of them
        assertTrue(squareSweepCovers(diagonal, 16f, Point(43f, 25f)))
        assertTrue(Point(43f, 25f) in squareSweep(diagonal, 16f))
        assertTrue(Point(12.5f, 27.5f) in squareSweep(diagonal, 16f))
    }

    @Test
    fun everyPolygonWindsClockwiseOnScreen() {
        val strokes =
            listOf(
                diagonal,
                diagonal.asReversed(),
                listOf(Point(10f, 50f), Point(40f, 20f)),
                listOf(Point(40f, 20f), Point(10f, 50f)),
                listOf(Point(10f, 10f), Point(60f, 10f), Point(60f, 60f), Point(10f, 60f), Point(10f, 10f)),
                curve,
                backAndForth,
            )
        for (stroke in strokes) {
            for (polygon in squareSweep(stroke, 12f)) assertTrue(polygon.signedArea() > 0f, "$stroke")
        }
    }

    @Test
    fun theFillCoversTheSweptSquaresAndReachesPastThemOnlyByTheJitter() {
        val strokes = listOf(diagonal, curve, backAndForth, listOf(Point(40f, 40f), Point(40f, 40f), Point(40f, 70f)), jittered(60))
        for (stroke in strokes) assertFillsWithin(stroke, 16f, 0 until 120, 0 until 120)
        // As drawn on the device, and at the width whose tolerance is the jitter from one point to the next
        for (width in listOf(40f, 60f)) assertFillsWithin(sine(2f), width, 60 until 740, 640 until 1000)
        // On a path that never turns back, or turns back once with no wobble, the outline is the swept squares exactly
        val arc = (0..40).map { i -> Point((60 + 40 * cos(i / 40.0 * PI)).toFloat(), (30 + 40 * sin(i / 40.0 * PI)).toFloat()) }
        val wave = (0..50).map { i -> Point(10f + i * 2f, (60 + 30 * sin(i / 50.0 * 3 * PI)).toFloat()) }
        for (stroke in listOf(diagonal, diagonal.asReversed(), arc, wave)) {
            for (y in 0 until 120) {
                for (x in 0 until 120) {
                    val at = Point(x + 0.37f, y + 0.61f)
                    assertEquals(squareSweepReaches(stroke, 8f, at), at in squareSweep(stroke, 16f), "$at")
                }
            }
        }
    }

    @Test
    fun theFillStaysInsideTheBoxTheMaskIsSizedTo() {
        for (width in listOf(16f, 40f)) {
            val stroke = LayerShape.Stroke.single(jittered(60), width, EndCaps.Flat)
            assertEquals(stroke.bounds(), Rect.of(squareSweep(stroke.lines.single(), width).flatMap { it.corners() }))
        }
    }

    @Test
    fun aTurnedStampIsTheUprightSweepOfThePointsTurnedBackThenTurnedForward() {
        val pivot = curve.first()
        for (degrees in listOf(30f, -45f, 90f)) {
            val turned = squareSweep(curve, 12f, stampDegrees = degrees)
            val upright = squareSweep(curve.map { it.turnedAbout(pivot, -degrees) }, 12f)
            assertEquals(upright.size, turned.size)
            for ((a, b) in upright.zip(turned)) {
                val forward = a.corners().map { it.turnedAbout(pivot, degrees) }
                forward.zip(b.corners()).forEach { (x, y) -> assertTrue(x.distanceTo(y) < 1e-3f, "$degrees $x $y") }
            }
            for (polygon in turned) assertTrue(polygon.signedArea() > 0f, "$degrees")
        }
    }

    @Test
    fun aTapWithATurnedStampIsATurnedSquare() {
        val tap = listOf(Point(30f, 40f))
        assertTrue(squareSweepCovers(tap, 10f, Point(30f, 46.9f), stampDegrees = 45f))
        assertFalse(squareSweepCovers(tap, 10f, Point(34.9f, 35.1f), stampDegrees = 45f))
    }

    @Test
    fun theMaskBoxHoldsEveryCornerOfATurnedStamp() {
        for (degrees in listOf(20f, 45f, -70f)) {
            val path = StrokePath(jittered(60), 16f, EndCaps.Flat, stampDegrees = degrees)
            val box = assertNotNull(LayerShape.Stroke(listOf(path)).bounds())
            val corners = path.sweep().flatMap { it.corners() }
            corners.forEach { assertTrue(it in box, "$degrees $it") }
            // Half the width past the points, enough for an upright square, would clip a turned one
            val upright = Rect.of(path.points).inflate(8f)
            assertTrue(corners.any { it !in upright }, "$degrees")
        }
    }

    @Test
    fun aFingerWobbleInsideTheToleranceTurnsNoCorner() {
        // Back by 1.5 px in y on a stroke 16 px wide, whose tolerance is 1.6 px, then on down
        val wobble = listOf(Point(20f, 20f), Point(30f, 30f), Point(40f, 28.5f), Point(50f, 40f))
        assertEquals(1, squareSweep(wobble, 16f).size)
        assertEquals(3, squareSweep(wobble, 14f).size)
    }

    @Test
    fun aRunThatKeepsItsWayIsOnePolygon() {
        val run = (0..50).map { Point(10f + it, 10f + it * it / 50f) }
        val polygons = squareSweep(run, 10f)
        assertEquals(1, polygons.size)
        assertEquals(run.size * 2 + 2, polygons[0].size / 2)
        // Five radians of circle turn back twice in y and once in x
        assertEquals(4, squareSweep(curve.filterIndexed { i, _ -> i % 2 == 0 }, 10f).size)
    }

    @Test
    fun fingerJitterLeavesNoStepsAlongTheSides() {
        val smooth = squareSweep(sine(0f), 60f).columns()
        val jittered = squareSweep(sine(2f), 60f).columns()
        // How far the edges move against the edges of the smooth curve, added up along the stroke
        val top = jittered.zip(smooth) { a, b -> a.first - b.first }.zipWithNext { a, b -> abs(b - a) }.sum()
        val bottom = jittered.zip(smooth) { a, b -> a.second - b.second }.zipWithNext { a, b -> abs(b - a) }.sum()
        // Before the jitter was filled, each edge moved by over 110 px in all, in steps of a few pixels
        assertTrue(top < 30f && bottom < 30f, "top $top, bottom $bottom")
    }

    private fun assertFillsWithin(
        stroke: List<Point>,
        width: Float,
        xs: IntRange,
        ys: IntRange,
    ) {
        val polygons = squareSweep(stroke, width)
        val reach = 2 * jitterTolerance(width)
        for (y in ys) {
            for (x in xs) {
                val at = Point(x + 0.37f, y + 0.61f)
                if (squareSweepReaches(stroke, width / 2f, at)) assertTrue(at in polygons, "$width $at")
                if (at in polygons) assertTrue(squareSweepReaches(stroke, width / 2f + reach, at), "$width $at")
            }
        }
    }

    /** 60 moves 10 px apart along a sine, as the device check drew them, with [jitter] px up and down on every point. */
    private fun sine(jitter: Float) =
        (0 until 60).map { i ->
            Point(100f + i * 10f, (700 + 250 * sin(i / 59.0 * PI)).toFloat() + (i % 3 - 1) * jitter)
        }

    /** A stroke that wanders over the test area, every point off by up to 2 px either way. */
    private fun jittered(count: Int): List<Point> {
        val random = Random(7)
        return (0 until count).map { i ->
            val t = i / (count - 1.0) * 4.0
            Point(
                (20 + 80 * i / (count - 1.0) + random.nextDouble(-2.0, 2.0)).toFloat(),
                (60 + 30 * sin(t) + random.nextDouble(-2.0, 2.0)).toFloat(),
            )
        }
    }

    private fun FloatArray.signedArea(): Float {
        val corners = corners()
        return corners.indices
            .sumOf { i ->
                val a = corners[i]
                val b = corners[(i + 1) % corners.size]
                (a.x * b.y - b.x * a.y).toDouble()
            }.toFloat() / 2f
    }

    /** The top and bottom of the filled area in each column a pixel apart, away from the ends. */
    private fun List<FloatArray>.columns(): List<Pair<Float, Float>> =
        (140..650).map { x ->
            val crossings =
                flatMap { polygon ->
                    val corners = polygon.corners()
                    corners.indices.mapNotNull { i ->
                        val a = corners[i]
                        val b = corners[(i + 1) % corners.size]
                        if ((a.x <= x) == (b.x <= x)) null else a.y + (b.y - a.y) * (x - a.x) / (b.x - a.x)
                    }
                }
            crossings.min() to crossings.max()
        }

    /** The nonzero fill of all the polygons together, as a path drawn through them fills. */
    private operator fun List<FloatArray>.contains(point: Point): Boolean = sumOf { windingNumber(it.corners(), point) } != 0
}
