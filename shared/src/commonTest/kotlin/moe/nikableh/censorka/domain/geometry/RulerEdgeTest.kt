package moe.nikableh.censorka.domain.geometry

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A level ruler from y 180 to y 220, and a pen 5 wide to each side, whose centre stops at y 175 above and 225 below. */
class RulerEdgeTest {
    private val level = SnapFrame(0f)
    private val place = RulerPlace(Point(200f, 200f), halfHeight = 20f)

    private fun path(vararg points: Point) = alongRuler(points.toList(), level, place, halfWidth = 5f)

    @Test
    fun aStrokeAwayFromTheRulerIsTheFingersOwn() {
        val above = arrayOf(Point(10f, 20f), Point(60f, 90f), Point(30f, 174f), Point(90f, 60f))
        assertEquals(above.toList(), path(*above))
        val below = arrayOf(Point(10f, 400f), Point(60f, 226f), Point(90f, 300f))
        assertEquals(below.toList(), path(*below))
    }

    @Test
    fun aStrokeThatComesDownRunsAlongTheEdgeAndLeavesAgain() {
        assertEquals(
            listOf(
                Point(0f, 75f),
                Point(50f, 175f),
                Point(60f, 175f),
                Point(120f, 175f),
                Point(130f, 175f),
                Point(180f, 75f),
            ),
            path(Point(0f, 75f), Point(60f, 195f), Point(120f, 195f), Point(180f, 75f)),
        )
    }

    @Test
    fun aFastSwipeThroughTheRulerStopsAtItsEdge() {
        assertEquals(listOf(Point(0f, 75f), Point(50f, 175f), Point(200f, 175f)), path(Point(0f, 75f), Point(200f, 475f)))
    }

    @Test
    fun aFingerPastTheFarSideStaysOnTheFirstEdge() {
        val drawn = path(Point(0f, 100f), Point(20f, 300f), Point(80f, 500f), Point(90f, 190f))
        assertTrue(drawn.all { it.y <= 175f }, "$drawn")
        assertEquals(Point(90f, 175f), drawn.last())
        val upwards = path(Point(0f, 300f), Point(20f, 10f))
        assertTrue(upwards.all { it.y >= 225f }, "$upwards")
    }

    @Test
    fun aFingerThatLandsOnTheBandDrawsAlongTheNearerEdge() {
        assertEquals(listOf(Point(10f, 175f), Point(90f, 175f)), path(Point(10f, 190f), Point(90f, 215f)))
        assertEquals(listOf(Point(10f, 225f), Point(90f, 225f)), path(Point(10f, 210f), Point(90f, 185f)))
        assertEquals(listOf(Point(10f, 175f)), path(Point(10f, 199f)))
        assertEquals(emptyList(), path())
    }

    /** The side of the pen is what stops, so a finger beside the band but closer than half the width moves out too. */
    @Test
    fun aFingerJustBesideTheBandIsHeldHalfTheWidthOff() {
        assertEquals(listOf(Point(10f, 175f), Point(50f, 175f)), path(Point(10f, 177f), Point(50f, 179f)))
    }

    @Test
    fun aTiltedRulerHoldsThePenOffAtAnyAngle() {
        val random = Random(4)
        repeat(300) { case ->
            val frame = SnapFrame(random.nextFloat() * 180f - 90f)
            val points = List(2 + random.nextInt(12)) { Point(random.nextFloat() * 400f, random.nextFloat() * 400f) }
            val drawn = alongRuler(points, frame, place, halfWidth = 5f)
            val middle = frame.toFrame(place.centre).y
            val offsets = drawn.map { frame.toFrame(it).y - middle }
            val side = if (frame.toFrame(points.first()).y < middle) -1f else 1f
            assertTrue(offsets.all { it * side >= 25f - 1e-3f }, "case $case came within ${offsets.minOf { it * side }}")
            // The ruler moves a point only across itself, and moves none that is clear of it
            for (point in points) {
                val at = frame.toFrame(point)
                val clear = (at.y - middle) * side >= 25f
                val found = drawn.any { if (clear) it == point else abs(frame.toFrame(it).x - at.x) < 1e-2f }
                assertTrue(found, "case $case lost $point")
            }
        }
    }
}
