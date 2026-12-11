package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RulerStrokeTest {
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

    @Test
    fun aLockedStrokeDropsSidewaysMovement() {
        val result = rulerStroke(listOf(Point(10f, 10f), Point(50f, 30f), Point(100f, 40f)), 0f, size, identity)
        assertEquals(2, result.points.size)
        assertClose(Point(10f, 10f), result.points[0])
        assertClose(Point(100f, 10f), result.points[1])
        assertFalse(result.snapped)
        assertTrue(result.guides.isEmpty())
    }

    @Test
    fun aTapStaysOnePointAndNoPointsStayNone() {
        assertEquals(listOf(Point(5f, 6f)), rulerStroke(listOf(Point(5f, 6f)), 30f, size, identity).points)
        assertEquals(listOf(Point(5f, 6f)), rulerStroke(listOf(Point(5f, 6f), Point(5f, 6f)), 30f, size, identity).points)
        assertTrue(rulerStroke(emptyList(), 30f, size, identity).points.isEmpty())
    }

    @Test
    fun lockedStrokesKeepTheRulerAngleUnderAnyTransformAndRelockToThemselves() {
        val random = Random(7)
        repeat(300) {
            val transform =
                ImageTransform(
                    quarterTurns = random.nextInt(4),
                    flipHorizontal = random.nextBoolean(),
                    flipVertical = random.nextBoolean(),
                    straightenDegrees = random.nextFloat() * 90f - 45f,
                    crop = Rect(random.nextFloat() * 100f, random.nextFloat() * 100f, 500f, 400f).takeIf { random.nextBoolean() },
                )
            val degrees = if (random.nextBoolean()) random.nextInt(12) * 15f else random.nextFloat() * 180f
            val points = List(1 + random.nextInt(5)) { Point(random.nextFloat() * 800f, random.nextFloat() * 600f) }
            val start = points.first()
            val finger = start + Point(random.nextFloat() * 400f - 200f, random.nextFloat() * 400f - 200f)
            val result = rulerStroke(points + finger, degrees, size, transform)
            if (result.points.size < 2 || result.points[0].distanceTo(result.points[1]) < 1f) return@repeat
            assertClose(start, result.points[0])
            assertSameAngle(degrees, matchRulerAngle(result.points[0], result.points[1], size, transform), "$transform")
            val again = rulerStroke(result.points, degrees, size, transform).points
            assertEquals(2, again.size)
            assertClose(result.points[1], again[1], tolerance = 1e-2f)
        }
    }

    private val box = testLayer(1, region(add(rectangle(100f, 100f, 200f, 150f))))
    private val bar = testLayer(2, stroke(Point(300f, 400f), Point(350f, 420f), width = 2f))
    private val targets = snapTargets(Document(size, layers = listOf(box, bar)), exclude = null)

    @Test
    fun theEndSlidesAlongTheRulerOntoAnEdge() {
        val result = rulerStroke(listOf(Point(20f, 500f), Point(197f, 520f)), 0f, size, identity, targets, tolerance = 5f)
        assertEquals(listOf(Point(20f, 500f), Point(200f, 500f)), result.points)
        assertTrue(result.snapped)
        assertEquals(listOf(Segment(Point(200f, 100f), Point(200f, 500f))), result.guides)
    }

    @Test
    fun aTiltedEndSnapsToABarEndWithoutLeavingTheLine() {
        // Frame 18: the new bar's end meets the end of the bar above, at x = 350
        val start = Point(150f, 560f)
        val finger = start + unit(30.0) * 228f
        val result = rulerStroke(listOf(start, finger), 30f, size, identity, targets, tolerance = 6f)
        assertTrue(result.snapped)
        assertEquals(350f, result.points[1].x)
        assertSameAngle(30f, matchAngle(result.points[0], result.points[1]))
        assertEquals(Segment(Point(350f, 420f), Point(350f, result.points[1].y)), result.guides.single())
    }

    @Test
    fun theStartSnapsToo() {
        val result = rulerStroke(listOf(Point(202f, 152f), Point(260f, 152f)), 0f, size, identity, targets, tolerance = 4f)
        assertEquals(Point(200f, 150f), result.points[0])
        assertEquals(150f, result.points[1].y)
        assertTrue(result.snapped)
    }

    @Test
    fun anEndOutOfReachOrParallelToTheTargetStaysPut() {
        val far = rulerStroke(listOf(Point(20f, 500f), Point(190f, 500f)), 0f, size, identity, targets, tolerance = 5f)
        assertEquals(Point(190f, 500f), far.points[1])
        assertFalse(far.snapped)
        // A vertical ruler can never slide onto a vertical edge, and 452 is clear of the bar's ends at 400 and 420
        val vertical = rulerStroke(listOf(Point(201f, 560f), Point(201f, 452f)), 90f, size, identity, targets, tolerance = 0.5f)
        assertClose(Point(201f, 452f), vertical.points[1])
        assertFalse(vertical.snapped)
    }

    @Test
    fun slidingPicksTheNearestTargetOnEitherAxis() {
        // Heading 45 degrees up and right from (100, 300): x = 200 is 2.8 px of slide away, y = 150 is 70 px
        val direction = unit(45.0)
        val result = snapAlongLine(Point(100f, 300f), Point(100f, 300f) + direction * 138.6f, direction, targets, tolerance = 80f)
        assertEquals(200f, result.point.x)
        assertClose(200f, result.point.y, tolerance = 1e-2f)
    }
}
