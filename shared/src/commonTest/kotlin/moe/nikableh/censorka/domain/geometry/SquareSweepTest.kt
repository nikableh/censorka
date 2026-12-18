package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertTrue(LayerShape.Stroke(diagonal, 10f, EndCaps.Flat).sweepsSquare())
        assertFalse(LayerShape.Stroke(diagonal, 10f, EndCaps.Round).sweepsSquare())
        assertFalse(LayerShape.Stroke(diagonal.take(2), 10f, EndCaps.Flat, ruler = true).sweepsSquare())
        // A ruler tap has no direction for butt ends, so it is a square as before
        assertTrue(LayerShape.Stroke(diagonal.take(1), 10f, EndCaps.Flat, ruler = true).sweepsSquare())
    }

    @Test
    fun aTapIsOneUprightSquare() {
        val polygons = squareSweep(listOf(Point(30f, 40f)), 10f)
        assertEquals(1, polygons.size)
        assertEquals(Rect(25f, 35f, 35f, 45f), Rect.of(polygons[0].corners()))
        assertTrue(squareSweepCovers(listOf(Point(30f, 40f)), 5f, Point(34.9f, 35.1f)))
        assertFalse(squareSweepCovers(listOf(Point(30f, 40f)), 5f, Point(35.1f, 40f)))
    }

    @Test
    fun theEndsAreWholeSquares() {
        // Past the start, against the way the stroke goes, where a butt end leaves nothing
        assertTrue(squareSweepCovers(diagonal, 8f, Point(12.5f, 27.5f)))
        assertTrue(squareSweepCovers(diagonal, 8f, Point(77.5f, 37.5f)))
        assertFalse(squareSweepCovers(diagonal, 8f, Point(11.5f, 27.5f)))
        // Inside the hull between the first two squares, off both of them
        assertTrue(squareSweepCovers(diagonal, 8f, Point(43f, 25f)))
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
    fun theFillOfThePolygonsIsTheSweptArea() {
        for (stroke in listOf(diagonal, curve, backAndForth, listOf(Point(40f, 40f), Point(40f, 40f), Point(40f, 70f)))) {
            val polygons = squareSweep(stroke, 16f)
            for (y in 0 until 120) {
                for (x in 0 until 120) {
                    val at = Point(x + 0.37f, y + 0.61f)
                    assertEquals(squareSweepCovers(stroke, 8f, at), at in polygons, "$at")
                }
            }
        }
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

    private fun FloatArray.corners(): List<Point> = (indices step 2).map { Point(this[it], this[it + 1]) }

    private fun FloatArray.signedArea(): Float {
        val corners = corners()
        return corners.indices
            .sumOf { i ->
                val a = corners[i]
                val b = corners[(i + 1) % corners.size]
                (a.x * b.y - b.x * a.y).toDouble()
            }.toFloat() / 2f
    }

    /** The nonzero fill of all the polygons together, as a path drawn through them fills. */
    private operator fun List<FloatArray>.contains(point: Point): Boolean = sumOf { windingNumber(it.corners(), point) } != 0
}
