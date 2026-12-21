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
            val degrees = if (random.nextBoolean()) random.nextInt(24) * 15f else random.nextFloat() * 360f
            val points = List(1 + random.nextInt(5)) { Point(random.nextFloat() * 800f, random.nextFloat() * 600f) }
            val start = points.first()
            val finger = start + Point(random.nextFloat() * 400f - 200f, random.nextFloat() * 400f - 200f)
            val path = points + finger
            val result = rulerStroke(path, degrees, size, transform)
            if (result.points.size < 2 || result.points[0].distanceTo(result.points[1]) < 1f) return@repeat
            assertSameAngle(degrees, matchRulerAngle(result.points[0], result.points[1], size, transform), "$transform")
            // The bar covers the landing point and reaches exactly as far back and forward along the ruler as the path
            val direction = rulerDirection(degrees, size, transform)

            fun along(point: Point) = (point - start).let { it.x * direction.x + it.y * direction.y }
            val reach = path.map(::along)
            val ends = result.points.map(::along).sorted()
            assertEquals(minOf(reach.min(), 0f), ends[0], 1e-2f)
            assertEquals(maxOf(reach.max(), 0f), ends[1], 1e-2f)
            val again = rulerStroke(result.points, degrees, size, transform).points
            assertEquals(2, again.size)
            assertClose(result.points[0], again[0], tolerance = 1e-2f)
            assertClose(result.points[1], again[1], tolerance = 1e-2f)
        }
    }

    @Test
    fun aHalfTurnReversesTheDirectionButDrawsTheSameBar() {
        assertClose(rulerDirection(30f, size, identity) * -1f, rulerDirection(210f, size, identity))
        val path = listOf(Point(300f, 300f), Point(250f, 330f), Point(420f, 200f))
        // A bar end 150 along the 30 degree ruler from the landing point and 40 across, in reach of the far end
        val box = snapTargets(Document(size, layers = listOf(testLayer(1, dot(Point(449.9f, 259.6f))))), null)
        val level = rulerStroke(path, 30f, size, identity, box, tolerance = 6f)
        val turned = rulerStroke(path, 210f, size, identity, box, tolerance = 6f)
        assertEquals(2, turned.points.size)
        assertTrue(level.snapped)
        level.points
            .sortedBy { it.x }
            .zip(turned.points.sortedBy { it.x })
            .forEach { (a, b) -> assertClose(a, b, tolerance = 1e-2f) }
        assertEquals(level.snapped, turned.snapped)
    }

    @Test
    fun movingBackOverTheBarNeverShortensIt() {
        // The finger lands at 0, goes back to -2, forward to +3 and back to +1, measured from x 100 on a level ruler.
        // Every point after the landing wanders 7 px off the line, which the ruler drops
        fun bar(vararg xs: Float) = rulerStroke(xs.mapIndexed { i, x -> Point(100f + x, if (i == 0) 50f else 57f) }, 0f, size, identity)
        assertEquals(listOf(Point(100f, 50f), Point(98f, 50f)), bar(0f, -2f).points)
        val forward = bar(0f, -2f, 3f)
        assertEquals(listOf(Point(98f, 50f), Point(103f, 50f)), forward.points)
        assertEquals(Point(103f, 50f), forward.finger)
        val back = bar(0f, -2f, 3f, 1f)
        assertEquals(listOf(Point(98f, 50f), Point(103f, 50f)), back.points)
        // The loupe looks at the finger's point on the bar, not at an end, once the finger is back inside
        assertEquals(Point(101f, 50f), back.finger)
    }

    @Test
    fun onlyAnEndTheFingerPushesSnaps() {
        // Bar ends at x 97 and 133, 50 px off the bar's line, so only along the ruler are they in reach of 5 px
        val document = Document(size, layers = listOf(testLayer(1, dot(Point(97f, 150f))), testLayer(2, dot(Point(133f, 150f)))))
        val ends = snapTargets(document, null)

        fun bar(vararg xs: Float) = rulerStroke(xs.map { Point(it, 200f) }, 0f, size, identity, ends, tolerance = 5f)
        // Landing at 100 snaps to 97 while it is an end
        assertEquals(listOf(Point(97f, 200f), Point(120f, 200f)), bar(100f, 120f).points)
        // Pushed back to 60, the back end is the finger's and the landing snap no longer counts
        val swept = bar(100f, 60f, 131f)
        assertEquals(listOf(Point(60f, 200f), Point(133f, 200f)), swept.points)
        assertEquals(listOf(Segment(Point(133f, 150f), Point(133f, 200f))), swept.guides)
        assertTrue(swept.snapped)
        assertEquals(Point(133f, 200f), swept.finger)
        // Coming back inside keeps the snapped end where it was
        val inside = bar(100f, 60f, 131f, 110f)
        assertEquals(swept.points, inside.points)
        assertEquals(Point(110f, 200f), inside.finger)
        assertEquals(inside.points, rulerStroke(inside.points, 0f, size, identity, ends, tolerance = 5f).points)
    }

    /** A tap with the ruler on, which offers its one point. */
    private fun dot(at: Point) = bar(at, at)

    private val box = testLayer(1, region(add(rectangle(100f, 100f, 200f, 150f))))
    private val bar = testLayer(2, bar(Point(300f, 400f), Point(350f, 420f), width = 2f))
    private val targets = snapTargets(Document(size, layers = listOf(box, bar)), exclude = null)

    @Test
    fun theEndSlidesAlongTheRulerOntoAnEdge() {
        val result = rulerStroke(listOf(Point(20f, 500f), Point(197f, 520f)), 0f, size, identity, targets, tolerance = 5f)
        assertEquals(listOf(Point(20f, 500f), Point(200f, 500f)), result.points)
        assertTrue(result.snapped)
        assertEquals(listOf(Segment(Point(200f, 100f), Point(200f, 500f))), result.guides)
    }

    @Test
    fun aTiltedEndSnapsToABarEndAlongTheRulerWithoutLeavingTheLine() {
        // Frame 18: the new bar's end lines up with the end of the bar above across the ruler, not in source x
        val start = Point(150f, 560f)
        val direction = unit(30.0)
        val barEnd = Point(350f, 420f)
        val along = (barEnd.x - start.x) * direction.x + (barEnd.y - start.y) * direction.y
        val result = rulerStroke(listOf(start, start + direction * (along - 4f)), 30f, size, identity, targets, tolerance = 6f)
        assertTrue(result.snapped)
        assertClose(start + direction * along, result.points[1], tolerance = 1e-2f)
        assertSameAngle(30f, matchAngle(result.points[0], result.points[1]))
        val guide = result.guides.single()
        assertEquals(barEnd, guide.start)
        assertEquals(result.points[1], guide.end)
        assertSameAngle(120f, matchAngle(guide.start, guide.end))
    }

    @Test
    fun theStartSnapsToo() {
        val result = rulerStroke(listOf(Point(202f, 152f), Point(260f, 152f)), 0f, size, identity, targets, tolerance = 4f)
        assertEquals(Point(200f, 150f), result.points[0])
        assertEquals(150f, result.points[1].y)
        assertTrue(result.snapped)
        assertTrue(result.guides.isEmpty())
    }

    @Test
    fun theEndPrefersTheFeatureNearestTheBarsLineAndRelocksToItself() {
        // A level ruler measures along source x and across source y. Far sits 400 px off the bar's line, near 50
        val far = Point(128f, 100f)
        val near = Point(134f, 450f)
        val document = Document(size, layers = listOf(testLayer(1, dot(far)), testLayer(2, dot(near))))
        val endTargets = snapTargets(document, null)
        val start = Point(20f, 500f)
        val both = rulerStroke(listOf(start, Point(131f, 500f)), 0f, size, identity, endTargets, tolerance = 8f)
        assertEquals(Point(134f, 500f), both.points[1])
        // Only far is in reach of 121, and the finished bar ending on it keeps it although near is now in reach too
        val onlyFar = rulerStroke(listOf(start, Point(121f, 500f)), 0f, size, identity, endTargets, tolerance = 8f)
        assertEquals(Point(128f, 500f), onlyFar.points[1])
        val again = rulerStroke(onlyFar.points, 0f, size, identity, endTargets, tolerance = 8f)
        assertEquals(onlyFar.points, again.points)
        assertEquals(onlyFar.guides, again.guides)
    }

    @Test
    fun anEndOutOfReachOrParallelToTheTargetStaysPut() {
        val far = rulerStroke(listOf(Point(20f, 500f), Point(190f, 500f)), 0f, size, identity, targets, tolerance = 5f)
        assertEquals(Point(190f, 500f), far.points[1])
        assertFalse(far.snapped)
        // A vertical ruler measures along source y, and 452 is clear of every feature's y at 100, 150, 400 and 420
        val vertical = rulerStroke(listOf(Point(201f, 560f), Point(201f, 452f)), 90f, size, identity, targets, tolerance = 0.5f)
        assertClose(Point(201f, 452f), vertical.points[1])
        assertFalse(vertical.snapped)
    }

    @Test
    fun aFeatureNearInSourceXButFarAlongTheRulerDoesNotSnap() {
        val start = Point(100f, 500f)
        val direction = unit(30.0)
        val across = Point(-direction.y, direction.x)
        val lined = start + direction * 200f + across * 150f
        val end = start + direction * 197f
        // Same source x as the end, 160 px away along a 30 degree ruler
        val decoy = Point(end.x, end.y - 320f)
        val document = Document(size, layers = listOf(testLayer(1, dot(lined)), testLayer(2, dot(decoy))))
        val result = rulerStroke(listOf(start, end), 30f, size, identity, snapTargets(document, null), tolerance = 6f)
        assertClose(start + direction * 200f, result.points[1], tolerance = 1e-2f)
        val guide = result.guides.single()
        assertEquals(setOf(lined, result.points[1]), setOf(guide.start, guide.end))
    }

    @Test
    fun theEndSlidesOntoABoxEdgeAcrossATurnedRuler() {
        // A quarter turn makes a level ruler run up the source, so it meets the box's bottom edge at y = 150
        val turned = ImageTransform(quarterTurns = 1)
        val result = rulerStroke(listOf(Point(150f, 500f), Point(150f, 153f)), 0f, size, turned, targets, tolerance = 5f)
        assertEquals(listOf(Point(150f, 500f), Point(150f, 150f)), result.points)
        assertEquals(listOf(Segment(Point(100f, 150f), Point(200f, 150f))), result.guides)
        assertSameAngle(90f, matchRulerAngle(result.guides.single().start, result.guides.single().end, size, turned))
    }

    @Test
    fun snapsHappenInTheRulerFrameUnderFlipsTurnsAndStraighten() {
        val transforms =
            listOf(
                ImageTransform(),
                ImageTransform(flipHorizontal = true),
                ImageTransform(flipVertical = true),
                ImageTransform(quarterTurns = 1),
                ImageTransform(quarterTurns = 2, flipHorizontal = true),
                ImageTransform(quarterTurns = 3),
                ImageTransform(straightenDegrees = 10f),
                ImageTransform(quarterTurns = 1, flipVertical = true, straightenDegrees = -7.5f),
            )
        val tolerance = 6f
        val random = Random(18)
        for (transform in transforms) {
            for (degrees in listOf(0f, 30f, 90f, 135f)) {
                val direction = rulerDirection(degrees, size, transform)
                val across = Point(-direction.y, direction.x)
                val start = Point(400f, 300f)
                val length = 60f + random.nextFloat() * 100f
                val side = (if (random.nextBoolean()) 1f else -1f) * (40f + random.nextFloat() * 100f)
                val feature = start + direction * length + across * side
                val document = Document(size, layers = listOf(testLayer(1, dot(feature))))
                val featureTargets = snapTargets(document, null)
                val message = "$degrees on $transform"

                val near = start + direction * (length + random.nextFloat() * 10f - 5f) + across * 30f
                val result = rulerStroke(listOf(start, near), degrees, size, transform, featureTargets, tolerance)
                assertTrue(result.snapped, message)
                assertEquals(start, result.points[0], message)
                assertClose(start + direction * length, result.points[1], tolerance = 1e-2f, message = message)
                val guide = result.guides.single()
                assertEquals(setOf(feature, result.points[1]), setOf(guide.start, guide.end), message)
                // Across the ruler as the user sees it, whatever the transform does to the source
                assertSameAngle((degrees + 90f) % 180f, matchRulerAngle(guide.start, guide.end, size, transform), message)
                val again = rulerStroke(result.points, degrees, size, transform, featureTargets, tolerance).points
                assertClose(result.points[1], again[1], tolerance = 1e-2f, message = message)

                val far = start + direction * (length + tolerance + 0.5f + random.nextFloat() * 20f)
                val clear = rulerStroke(listOf(start, far), degrees, size, transform, featureTargets, tolerance)
                assertFalse(clear.snapped, message)
                assertClose(far, clear.points[1], tolerance = 1e-2f, message = message)
            }
        }
    }

    @Test
    fun snappedStrokesRelockToThemselves() {
        val random = Random(3)
        repeat(300) {
            val transform =
                ImageTransform(
                    quarterTurns = random.nextInt(4),
                    flipHorizontal = random.nextBoolean(),
                    straightenDegrees = random.nextFloat() * 40f - 20f,
                )
            val degrees = random.nextFloat() * 360f
            val start = Point(random.nextFloat() * 800f, random.nextFloat() * 600f)
            // Up to three finger points, so the path may go back past where it landed and forward again
            val path =
                listOf(start) +
                    List(1 + random.nextInt(3)) { start + Point(random.nextFloat() * 400f - 200f, random.nextFloat() * 400f - 200f) }
            val first = rulerStroke(path, degrees, size, transform, targets, tolerance = 20f)
            val again = rulerStroke(first.points, degrees, size, transform, targets, tolerance = 20f)
            assertEquals(first.points.size, again.points.size)
            first.points.zip(again.points).forEach { (a, b) -> assertClose(a, b, tolerance = 1e-2f, message = "$degrees on $transform") }
            assertEquals(first.snapped, again.snapped)
        }
    }
}
