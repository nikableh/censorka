package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.settings.SnapSteps
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RulerTest {
    @Test
    fun normalizeWrapsInto0Until360() {
        assertEquals(330f, normalizeRulerAngle(-30f))
        assertEquals(180f, normalizeRulerAngle(180f))
        assertEquals(0f, normalizeRulerAngle(360f))
        assertEquals(0.5f, normalizeRulerAngle(360.5f))
        assertEquals(0f, normalizeRulerAngle(-1e-7f))
        assertEquals(179f, normalizeRulerAngle(-181f))
    }

    @Test
    fun snapGoesToTheNearestMultipleAndWraps() {
        assertEquals(30f, snapRulerAngle(37f, 15))
        assertEquals(45f, snapRulerAngle(38f, 15))
        assertEquals(180f, snapRulerAngle(178f, 15))
        assertEquals(0f, snapRulerAngle(358f, 15))
        assertEquals(90f, snapRulerAngle(100f, 90))
        assertEquals(180f, snapRulerAngle(140f, 90))
        assertEquals(270f, snapRulerAngle(280f, 90))
        assertEquals(43f, snapRulerAngle(42.6f, 1))
        assertEquals(315f, snapRulerAngle(-40f, 45))
    }

    @Test
    fun snappedAnglesAreAlwaysMultiplesInRange() {
        val random = Random(3)
        repeat(500) {
            val step = SnapSteps.all.random(random)
            val snapped = snapRulerAngle(random.nextFloat() * 1000 - 500, step)
            assertTrue(snapped >= 0f && snapped < 360f)
            assertEquals(0f, snapped % step)
        }
    }

    @Test
    fun matchAngleReadsCounterclockwise() {
        val up = Point((10 * cos(PI / 6)).toFloat(), (-10 * sin(PI / 6)).toFloat())
        assertClose(30f, matchAngle(Point.Zero, up)!!)
        assertClose(30f, matchAngle(up, Point.Zero)!!)
        assertClose(150f, matchAngle(Point.Zero, Point(-up.x, up.y))!!)
        assertClose(90f, matchAngle(Point(5f, 5f), Point(5f, 50f))!!)
        assertEquals(0f, matchAngle(Point(5f, 5f), Point(-50f, 5f)))
    }

    @Test
    fun matchAngleNeedsTwoDistinctPoints() {
        assertNull(matchAngle(Point(5f, 5f), Point(5.5f, 5.5f)))
        assertClose(45f, matchAngle(Point(5f, 5f), Point(5.5f, 4.5f), minDistance = 0.1f)!!)
    }

    @Test
    fun directionLockDropsSidewaysMovement() {
        assertEquals(Point(10f, 0f), directionLock(Point.Zero, Point(10f, 5f), 0f))
        assertClose(Point(0f, -10f), directionLock(Point.Zero, Point(3f, -10f), 90f))
        assertClose(Point(20f, 20f), directionLock(Point(10f, 10f), Point(30f, 10f), 135f))
    }

    @Test
    fun directionLockLandsOnTheRulerLine() {
        val random = Random(5)
        repeat(300) { case ->
            val angle = random.nextFloat() * 180
            val origin = Point(random.nextFloat() * 500, random.nextFloat() * 500)
            val finger = Point(random.nextFloat() * 500, random.nextFloat() * 500)
            val locked = directionLock(origin, finger, angle)
            val radians = angle * PI / 180
            val ux = cos(radians)
            val uy = -sin(radians)
            val sideways = (locked.x - origin.x) * uy - (locked.y - origin.y) * ux
            val dropped = (finger.x - locked.x) * ux + (finger.y - locked.y) * uy
            assertTrue(abs(sideways) < 1e-3, "case $case off the line by $sideways")
            assertTrue(abs(dropped) < 1e-3, "case $case kept $dropped along the line")
        }
    }
}
