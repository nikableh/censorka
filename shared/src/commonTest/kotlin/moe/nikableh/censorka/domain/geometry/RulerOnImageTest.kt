package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RulerOnImageTest {
    private val size = ImageSize(800, 600)
    private val identity = ImageTransform()

    private fun unit(degrees: Double): Point = Point(cos(degrees * PI / 180).toFloat(), -sin(degrees * PI / 180).toFloat())

    private fun assertSameAngle(
        expected: Float,
        actual: Float?,
        message: String = "",
    ) {
        assertNotNull(actual, message)
        val difference = abs(expected - actual).let { minOf(it, 180f - it) }
        assertTrue(difference < 0.05f, "Expected $expected but was $actual. $message")
    }

    @Test
    fun directionOnAPlainImageIsTheRulerAngle() {
        assertClose(Point(1f, 0f), rulerDirection(0f, size, identity))
        assertClose(Point(0f, -1f), rulerDirection(90f, size, identity))
        assertClose(unit(30.0), rulerDirection(30f, size, identity))
    }

    @Test
    fun directionFollowsTurnsFlipsAndStraighten() {
        // A clockwise quarter turn puts the source's upward direction to the right on screen
        assertClose(Point(0f, -1f), rulerDirection(0f, size, ImageTransform(quarterTurns = 1)))
        assertClose(Point(-unit(30.0).x, unit(30.0).y), rulerDirection(30f, size, ImageTransform(flipHorizontal = true)))
        // Straightening 10 degrees clockwise makes a level ruler run 10 degrees counterclockwise on the source
        assertClose(unit(10.0), rulerDirection(0f, size, ImageTransform(straightenDegrees = 10f)))
    }

    @Test
    fun stepAnglesMapBackUnderEveryTransform() {
        val transforms =
            listOf(
                ImageTransform(flipHorizontal = true),
                ImageTransform(flipVertical = true),
                ImageTransform(flipHorizontal = true, flipVertical = true),
                ImageTransform(quarterTurns = 1),
                ImageTransform(quarterTurns = 2),
                ImageTransform(quarterTurns = 3, flipVertical = true),
                ImageTransform(straightenDegrees = -12.5f),
                ImageTransform(quarterTurns = 1, straightenDegrees = 3f, crop = Rect(40f, 120f, 500f, 700f)),
            )
        for (transform in transforms) {
            for (degrees in listOf(0f, 45f, 90f, 135f)) {
                val direction = rulerDirection(degrees, size, transform)
                assertClose(1f, direction.distanceTo(Point.Zero), message = "$degrees on $transform")
                val start = Point(300f, 200f)
                assertSameAngle(degrees, matchRulerAngle(start, start + direction * 100f, size, transform), "$degrees on $transform")
            }
        }
        assertClose(Point(0f, 1f), rulerDirection(90f, size, ImageTransform(flipVertical = true)))
        assertClose(Point(0f, 1f), rulerDirection(90f, size, ImageTransform(quarterTurns = 2)))
    }

    @Test
    fun matchAngleIsMeasuredOnTheImageAsShown() {
        assertSameAngle(30f, matchRulerAngle(Point(0f, 0f), unit(30.0) * 100f, size, identity))
        // A vertical line in the source is level after a quarter turn
        assertSameAngle(0f, matchRulerAngle(Point(100f, 100f), Point(100f, 300f), size, ImageTransform(quarterTurns = 1)))
        assertSameAngle(150f, matchRulerAngle(Point(0f, 0f), unit(30.0) * 100f, size, ImageTransform(flipVertical = true)))
        assertNull(matchRulerAngle(Point(10f, 10f), Point(10.5f, 10f), size, identity))
        assertNull(matchRulerAngle(Point(10f, 10f), Point(30f, 10f), size, identity, minDistance = 25f))
    }

    @Test
    fun matchMinimumIsSixteenDpButNeverUnderOnePixel() {
        assertEquals(8f, matchMinDistance(2f))
        // At 80 dp per pixel 16 dp is a fifth of a pixel, which the lift refuses, so the live readout must too
        assertEquals(MIN_MATCH_DISTANCE, matchMinDistance(80f))
        assertEquals(MIN_MATCH_DISTANCE, matchMinDistance(0f))
        assertEquals(MIN_MATCH_DISTANCE, matchMinDistance(Float.NaN))
    }
}
