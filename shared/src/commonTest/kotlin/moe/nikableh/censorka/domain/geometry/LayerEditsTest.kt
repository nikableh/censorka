package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class LayerEditsTest {
    private val square = listOf(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f), Point(0f, 10f))

    @Test
    fun growKeepsTheSquaresAFlatFreehandStrokeSlidAndShrinkSlidesNoNewOnes() {
        val random = Random(3)
        // Wobbling by up to 2 px either way, so steps back near the tolerance of each width turn up
        val jittered =
            (0 until 40).map { i ->
                Point(
                    20f + i * 3f + random.nextFloat() * 4f - 2f,
                    60f + 25f * sin(i / 6.0).toFloat() + random.nextFloat() * 4f - 2f,
                )
            }
        val strokes =
            listOf(
                LayerShape.Stroke.single(listOf(Point(40f, 40f), Point(70f, 60f), Point(90f, 58f), Point(110f, 80f)), 12f, EndCaps.Flat),
                LayerShape.Stroke.single(jittered, 20f, EndCaps.Flat),
                LayerShape.Stroke.single(jittered, 40f, EndCaps.Flat),
                LayerShape.Stroke.single(jittered, 60f, EndCaps.Flat),
            )

        // The jitter fill past the squares is worked out again for the new width and ends, so only the squares count
        fun LayerShape.Stroke.covers(point: Point) = squareSweepCovers(lines.single(), widest, point)

        fun LayerShape.Stroke.slides(point: Point) = squareSweepReaches(lines.single(), widest / 2f, point)
        for (flat in strokes) {
            val grown = flat.grown(2f) as LayerShape.Stroke
            val shrunk = flat.grown(-2f) as LayerShape.Stroke
            for (y in -30 until 160) {
                for (x in -30 until 190) {
                    val at = Point(x + 0.37f, y + 0.61f)
                    if (flat.slides(at)) assertTrue(grown.covers(at), "${flat.widest} $at")
                    if (shrunk.slides(at)) assertTrue(flat.covers(at), "${flat.widest} $at")
                    // The fill moves by less than a step
                    if (flat.covers(
                            at,
                        )
                    ) {
                        assertTrue(squareSweepCovers(grown.lines.single(), grown.widest, at, grow = 2f), "${flat.widest} $at")
                    }
                    if (shrunk.covers(
                            at,
                        )
                    ) {
                        assertTrue(squareSweepCovers(flat.lines.single(), flat.widest, at, grow = 2f), "${flat.widest} $at")
                    }
                }
            }
        }
    }

    @Test
    fun nudgeMovesEveryShape() {
        val shape =
            region(
                add(RegionPrimitive.Rectangle(Point(5f, 5f), 4f, 4f, 30f)),
                subtract(RegionPrimitive.Ellipse(Point(1f, 1f), 2f, 2f)),
                add(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(1f, 2f)))),
                add(RegionPrimitive.Polygon(listOf(Point(3f, 3f)))),
            )
        val moved = nudge(testLayer(1, shape), 1f, -2f).value.shape as LayerShape.Region
        assertEquals(
            region(
                add(RegionPrimitive.Rectangle(Point(6f, 3f), 4f, 4f, 30f)),
                subtract(RegionPrimitive.Ellipse(Point(2f, -1f), 2f, 2f)),
                add(RegionPrimitive.Lasso(listOf(Point(1f, -2f), Point(2f, 0f)))),
                add(RegionPrimitive.Polygon(listOf(Point(4f, 1f)))),
            ),
            moved,
        )
        assertEquals(
            stroke(Point(1f, -2f), Point(11f, -2f)),
            nudge(testLayer(2, stroke(Point(0f, 0f), Point(10f, 0f))), 1f, -2f).value.shape,
        )
    }

    @Test
    fun rectangleAndEllipseGrowOnEverySide() {
        val rectangle = RegionPrimitive.Rectangle(Point(5f, 5f), 10f, 4f, 20f)
        assertEquals(rectangle.copy(width = 16f, height = 10f), rectangle.grown(3f).single())
        assertEquals(rectangle.copy(width = 1f, height = 1f), rectangle.grown(-10f).single())
        val ellipse = RegionPrimitive.Ellipse(Point(5f, 5f), 10f, 4f)
        assertEquals(ellipse.copy(width = 8f, height = 2f), ellipse.grown(-1f).single())
        val sliver = RegionPrimitive.Rectangle(Point.Zero, 0.5f, 10f)
        assertEquals(sliver.copy(height = 1f), sliver.grown(-10f).single())
    }

    @Test
    fun polygonGrowsEachEdgeOutwardInEitherWinding() {
        val grown = listOf(Point(-2f, -2f), Point(12f, -2f), Point(12f, 12f), Point(-2f, 12f))
        assertEquals(
            grown,
            RegionPrimitive
                .Polygon(square)
                .grown(2f)
                .single()
                .let { (it as RegionPrimitive.Polygon).points },
        )
        assertEquals(
            grown.reversed(),
            RegionPrimitive
                .Lasso(square.reversed())
                .grown(2f)
                .single()
                .let { (it as RegionPrimitive.Lasso).points },
        )
    }

    @Test
    fun polygonShrinkStopsAtOnePixel() {
        val shrunk = (RegionPrimitive.Polygon(square).grown(-100f).single() as RegionPrimitive.Polygon).points
        assertEquals(listOf(Point(4.5f, 4.5f), Point(5.5f, 4.5f), Point(5.5f, 5.5f), Point(4.5f, 5.5f)), shrunk)
    }

    @Test
    fun triangleAndThinLassoShrinkWithoutTurningOver() {
        val triangle = listOf(Point(0f, 0f), Point(10f, 0f), Point(0f, 10f))
        val thin = listOf(Point(0f, 0f), Point(100f, 100f), Point(102f, 100f), Point(2f, 0f))
        for (outline in listOf(triangle, thin, triangle.reversed())) {
            for (amount in listOf(-2f, -4f, -100f)) {
                val shrunk = (RegionPrimitive.Lasso(outline).grown(amount).single() as RegionPrimitive.Lasso).points
                assertEdgesKeepTheirDirection(outline, shrunk)
            }
        }
        val tiny = (RegionPrimitive.Polygon(triangle).grown(-100f).single() as RegionPrimitive.Polygon).points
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
            val shrunk = (RegionPrimitive.Polygon(points).grown(-random.nextFloat() * 300).single() as RegionPrimitive.Polygon).points
            assertEdgesKeepTheirDirection(points, shrunk, "case $case")
        }
    }

    @Test
    fun duplicatePointsMoveWithTheirTwin() {
        val points = listOf(Point(0f, 0f), Point(10f, 0f), Point(10f, 0f), Point(10f, 10f), Point(0f, 10f), Point(0f, 0f))
        val grown = (RegionPrimitive.Lasso(points).grown(1f).single() as RegionPrimitive.Lasso).points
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
            val grown = (RegionPrimitive.Polygon(points).grown(amount).single() as RegionPrimitive.Polygon).points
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
    fun growingARegionKeepsTheNeckOfADumbbellHoleCovered() {
        val hole =
            RegionPrimitive.Polygon(
                listOf(
                    Point(0f, 0f),
                    Point(40f, 0f),
                    Point(40f, 18f),
                    Point(80f, 18f),
                    Point(80f, 0f),
                    Point(120f, 0f),
                    Point(120f, 40f),
                    Point(80f, 40f),
                    Point(80f, 22f),
                    Point(40f, 22f),
                    Point(40f, 40f),
                    Point(0f, 40f),
                ),
            )
        val before = region(add(rectangle(-100f, -100f, 300f, 200f)), subtract(hole))
        val after = before.grown(6f) as LayerShape.Region
        assertTrue(before.isHit(Point(60f, 17f), 0f))
        assertTrue(after.isHit(Point(60f, 17f), 0f), "Grown to $after")
        // The hole still shrinks by the amount its neck allows
        assertTrue(!before.isHit(Point(1f, 1f), 0f) && after.isHit(Point(1f, 1f), 0f), "Grown to $after")
        assertKeepsCoverage(before, after, grow = true, Rect(-10f, -10f, 130f, 50f), 0.37f)
        assertKeepsCoverage(before, before.grown(-6f) as LayerShape.Region, grow = false, Rect(-10f, -10f, 130f, 50f), 0.37f)
        val dumbbell = region(add(hole))
        assertKeepsCoverage(dumbbell, dumbbell.grown(-6f) as LayerShape.Region, grow = false, Rect(-10f, -10f, 130f, 50f), 0.37f)
    }

    @Test
    fun growingAFigureEightKeepsBothLobes() {
        val eight =
            region(
                add(
                    RegionPrimitive.Lasso(
                        listOf(Point(0f, 0f), Point(100f, 0f), Point(130f, 100f), Point(130f, 0f), Point(100f, 100f), Point(0f, 100f)),
                    ),
                ),
            )
        val grown = eight.grown(5f) as LayerShape.Region
        for (point in listOf(Point(129f, 50f), Point(50f, 50f))) {
            assertTrue(eight.isHit(point, 0f))
            assertTrue(grown.isHit(point, 0f), "$point is lost in $grown")
        }
        assertKeepsCoverage(eight, grown, grow = true, Rect(-10f, -10f, 140f, 110f), 0.73f)
        val shrunk = eight.grown(-5f) as LayerShape.Region
        assertKeepsCoverage(eight, shrunk, grow = false, Rect(-10f, -10f, 140f, 110f), 0.73f)
        // Each lobe moves on its own outer side. The right lobe has corners past the miter limit, so its right edge moves less
        for (point in listOf(Point(-4.5f, 50f), Point(50f, -4.5f), Point(132f, 50f))) {
            assertTrue(!eight.isHit(point, 0f) && grown.isHit(point, 0f), "$point is not reached by $grown")
        }
        for (point in listOf(Point(4.5f, 50f), Point(50f, 95.5f), Point(128f, 50f))) {
            assertTrue(eight.isHit(point, 0f) && !shrunk.isHit(point, 0f), "$point is still covered by $shrunk")
        }
    }

    @Test
    fun roomyConcaveOutlineMovesEveryEdgeTheAmount() {
        val l =
            RegionPrimitive.Polygon(
                listOf(Point(0f, 0f), Point(60f, 0f), Point(60f, 20f), Point(20f, 20f), Point(20f, 60f), Point(0f, 60f)),
            )
        val grown = listOf(Point(-3f, -3f), Point(63f, -3f), Point(63f, 23f), Point(23f, 23f), Point(23f, 63f), Point(-3f, 63f))
        val shrunk = listOf(Point(3f, 3f), Point(57f, 3f), Point(57f, 17f), Point(17f, 17f), Point(17f, 57f), Point(3f, 57f))
        (l.grown(3f).single() as RegionPrimitive.Polygon).points.zip(grown).forEach { (actual, expected) -> assertClose(expected, actual) }
        (l.grown(-3f).single() as RegionPrimitive.Polygon).points.zip(shrunk).forEach { (actual, expected) ->
            assertClose(expected, actual)
        }
    }

    @Test
    fun concaveOutlinesKeepCoverageWhenGrownOrShrunk() {
        val random = Random(23)
        var moved = 0
        repeat(CASES) { case ->
            val count = random.nextInt(5, 15)
            val step = 2 * PI / count
            var points =
                List(count) { i ->
                    val angle = i * step + (random.nextDouble() - 0.5) * 0.8 * step
                    val radius = 3 + random.nextFloat() * 57
                    Point((100 + radius * cos(angle)).toFloat(), (100 + radius * sin(angle)).toFloat())
                }
            if (random.nextBoolean()) points = points.reversed()
            val primitive = if (random.nextBoolean()) RegionPrimitive.Polygon(points) else RegionPrimitive.Lasso(points)
            val amount = (0.5f + random.nextFloat() * 19.5f) * if (random.nextBoolean()) 1 else -1
            if (outlinesOf(primitive.grown(amount)) != points) moved++
            assertCoverageUnderARectangle(primitive, amount, random, "case $case")
        }
        assertTrue(moved > CASES * 3 / 4, "Only $moved of $CASES outlines moved")
    }

    @Test
    fun selfCrossingLassosKeepCoverageWhenGrownOrShrunk() {
        val random = Random(31)
        var moved = 0
        repeat(CASES) { case ->
            var points: List<Point>
            do {
                points = List(random.nextInt(4, 11)) { Point(40 + random.nextFloat() * 120, 40 + random.nextFloat() * 120) }
            } while (!selfCrossing(points))
            val amount = (0.5f + random.nextFloat() * 19.5f) * if (random.nextBoolean()) 1 else -1
            if (outlinesOf(RegionPrimitive.Lasso(points).grown(amount)) != points) moved++
            assertCoverageUnderARectangle(RegionPrimitive.Lasso(points), amount, random, "case $case")
        }
        assertTrue(moved > CASES / 2, "Only $moved of $CASES outlines moved")
    }

    @Test
    fun overshootingLassosMoveTheirOuterBoundaryAndKeepCoverage() {
        val random = Random(53)
        val centre = Point(200f, 200f)
        for (overshoot in listOf(15.0, 40.0)) {
            for (jitter in listOf(0f, 0.2f)) {
                for ((endsInside, reversed) in listOf(false to false, false to true, true to false, true to true)) {
                    val points = overshootingLasso(overshoot, jitter, endsInside, random).let { if (reversed) it.reversed() else it }
                    val lasso = RegionPrimitive.Lasso(points)
                    for (amount in listOf(1f, -1f, 4f, -4f)) {
                        val message = "overshoot $overshoot, jitter $jitter, ends inside $endsInside, reversed $reversed, amount $amount"
                        val before = region(add(lasso))
                        val after = before.grown(amount) as LayerShape.Region
                        assertEquals(EditReach.Full, lasso.grow(amount).reach, message)
                        val box = Rect(80f, 80f, 320f, 320f)
                        assertKeepsCoverage(before, after, amount > 0, box, 1.7f, message)
                        val holed = region(add(rectangle(60f, 60f, 340f, 340f)), subtract(lasso))
                        assertKeepsCoverage(holed, holed.grown(-amount) as LayerShape.Region, amount < 0, box, 1.7f, message)
                        // Away from the closure every vertex is passed by the moved boundary at 90 percent of the amount
                        for (vertex in points.filter { it.x < 190f }) {
                            val radius = vertex.distanceTo(centre)
                            val probe = centre + (vertex - centre) * ((radius + 0.9f * amount) / radius)
                            assertTrue(after.isHit(probe, 0f) == (amount > 0), "$probe near $vertex did not move, $message: $after")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun growShrinkReportsHowFarItGot() {
        val squareLayer = testLayer(1, region(add(RegionPrimitive.Polygon(square))))
        assertEquals(EditReach.Full, growShrink(squareLayer, 2f).reach)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), growShrink(squareLayer, -100f).reach)
        assertEquals(EditReach.Full, growShrink(squareLayer, 0f).reach)
        assertEquals(EditReach.None(UnavailableReason.LayerOutOfRange), growShrink(squareLayer, Float.NaN).reach)
        val dot = testLayer(2, region(add(rectangle(0f, 0f, 1f, 1f))))
        val shrunkDot = growShrink(dot, -3f)
        assertEquals(EditReach.None(UnavailableReason.LayerAtMinimumSize), shrunkDot.reach)
        assertEquals(dot, shrunkDot.value)
        val mixed = testLayer(3, region(add(rectangle(0f, 0f, 1f, 1f)), add(rectangle(10f, 10f, 30f, 30f))))
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), growShrink(mixed, -3f).reach)
        val line = testLayer(4, region(add(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(10f, 0f))))))
        assertEquals(EditReach.None(UnavailableReason.LayerHasNoArea), growShrink(line, 3f).reach)
        val dumbbell =
            RegionPrimitive.Polygon(
                listOf(
                    Point(0f, 0f),
                    Point(40f, 0f),
                    Point(40f, 18f),
                    Point(80f, 18f),
                    Point(80f, 0f),
                    Point(120f, 0f),
                    Point(120f, 40f),
                    Point(80f, 40f),
                    Point(80f, 22f),
                    Point(40f, 22f),
                    Point(40f, 40f),
                    Point(0f, 40f),
                ),
            )
        // The 4 px neck holds the shrink at 1.5 px, which leaves it one pixel wide
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), growShrink(testLayer(5, region(add(dumbbell))), -6f).reach)
        // A figure eight crossing next to a vertex cannot be split, and its lobes wind opposite ways
        val tangled =
            RegionPrimitive.Lasso(
                listOf(Point(0f, 0f), Point(50f, 50f), Point(100f, 0f), Point(100f, 100f), Point(50f, 50.0001f), Point(0f, 100f)),
            )
        assertEquals(EditReach.None(UnavailableReason.OutlineTooTight), growShrink(testLayer(7, region(add(tangled))), -3f).reach)
        val shortStroke = testLayer(6, stroke(Point(0f, 0f), Point(10f, 0f), width = 4f))
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), growShrink(shortStroke, -10f).reach)
        assertEquals(EditReach.Full, growShrink(shortStroke, 1f).reach)
    }

    @Test
    fun shrinkStopsWhileTheArmsOfAUAreOnePixelWide() {
        val u =
            RegionPrimitive.Polygon(
                listOf(
                    Point(0f, 0f),
                    Point(3f, 0f),
                    Point(3f, 40f),
                    Point(37f, 40f),
                    Point(37f, 0f),
                    Point(40f, 0f),
                    Point(40f, 43f),
                    Point(0f, 43f),
                ),
            )
        for (amount in listOf(-1.2f, -1.4f, -1.49f, -1.5f, -1.6f, -10f)) {
            val shrunk = u.grow(amount)
            assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), shrunk.reach, "U by $amount")
            assertClose(1f, thinnest(outlineOf(shrunk.value.single())).toFloat(), 1e-3f, "U by $amount")
        }
        val gentle = u.grow(-0.9f)
        assertEquals(EditReach.Full, gentle.reach)
        assertClose(1.2f, thinnest(outlineOf(gentle.value.single())).toFloat(), 1e-3f)
    }

    @Test
    fun shrinkStopsBeforeTaperedArmsComeToAPoint() {
        // Arms 3 px wide at the base and 2 px at the tip, so their sides almost face each other
        val u =
            RegionPrimitive.Polygon(
                listOf(
                    Point(0f, 0f),
                    Point(2f, 0f),
                    Point(3f, 40f),
                    Point(37f, 40f),
                    Point(38f, 0f),
                    Point(40f, 0f),
                    Point(40f, 43f),
                    Point(0f, 43f),
                ),
            )
        val shrunk = u.grow(-1.4f)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), shrunk.reach)
        val outline = outlineOf(shrunk.value.single())
        assertEquals(8, outline.size, "A tip was swallowed: $outline")
        // The tips are the shortest edges. One more half pixel would collapse them, which leaves them a hair under a pixel
        val tip = outline.indices.minOf { outline[it].distanceTo(outline[(it + 1) % outline.size]) }
        assertClose(1f, tip, 0.02f, "Tip of $outline")
    }

    @Test
    fun shrinkStopsWhileAThinLassoArmIsOnePixelWide() {
        val l =
            RegionPrimitive.Lasso(
                listOf(Point(0f, 0f), Point(2f, 0f), Point(2f, 30f), Point(30f, 30f), Point(30f, 40f), Point(0f, 40f)),
            )
        val shrunk = l.grow(-1.5f)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), shrunk.reach)
        assertClose(1f, thinnest(outlineOf(shrunk.value.single())).toFloat(), 1e-3f)
    }

    @Test
    fun aFarConvexShrinkStopsAtExactlyOnePixel() {
        val bar =
            RegionPrimitive.Polygon(
                listOf(Point(15000f, 15000f), Point(15003f, 15000f), Point(15003f, 15100f), Point(15000f, 15100f)),
            )
        val shrunk = bar.grow(-5f)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), shrunk.reach)
        val xs = outlineOf(shrunk.value.single()).map { it.x }
        assertEquals(1f, xs.max() - xs.min())
    }

    @Test
    fun aPentagramShrinkCoversNothingNew() {
        val star =
            RegionPrimitive.Polygon(
                (0 until 5).map { i ->
                    val angle = PI / 2 + i * 4 * PI / 5
                    Point((50 + 40 * cos(angle)).toFloat(), (50 + 40 * sin(angle)).toFloat())
                },
            )
        val before = region(add(star))
        for (amount in listOf(-0.4f, -3f, -40f)) {
            val after = before.grow(amount)
            assertKeepsCoverage(before, after.value as LayerShape.Region, grow = false, Rect(0f, 0f, 100f, 100f), 0.37f, "amount $amount")
        }
    }

    @Test
    fun aCombToothKeepsOnePixelAndThenHoldsTheShrink() {
        val comb =
            RegionPrimitive.Polygon(
                listOf(
                    Point(0f, 30f),
                    Point(5f, 30f),
                    Point(5f, 0f),
                    Point(7f, 0f),
                    Point(7f, 30f),
                    Point(20f, 30f),
                    Point(20f, 0f),
                    Point(30f, 0f),
                    Point(30f, 30f),
                    Point(40f, 30f),
                    Point(40f, 40f),
                    Point(0f, 40f),
                ),
            )
        val shrunk = comb.grow(-1f)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), shrunk.reach)
        val tooth = outlineOf(shrunk.value.single())
        assertClose(1f, thinnest(tooth).toFloat(), 1e-3f)
        val again = shrunk.value.single().grow(-1f)
        assertEquals(EditReach.None(UnavailableReason.LayerAtMinimumSize), again.reach)
        assertEquals(tooth, outlineOf(again.value.single()))
    }

    /**
     * Shrinks random outlines with right angles only, turned by a random angle, with arms and a body between 1 and 6
     * px wide, and now and then one under a pixel. With right angles a ray from a side along its inward normal crosses
     * the part it bounds, so [thinnest] is the narrowest part. A shrink that cannot go on keeps right angles, so the
     * same measure holds after it.
     */
    @Test
    fun shrinkKeepsThinPartsAPixelWideAndAsksForMoreNeverLeaveMore() {
        val random = Random(71)
        var thinOriginals = 0
        var stopped = 0
        repeat(CASES) { case ->
            val points = turnedSkyline(random)
            val primitive = if (random.nextBoolean()) RegionPrimitive.Polygon(points) else RegionPrimitive.Lasso(points)
            val less = 0.2f + random.nextFloat() * 4
            val more = less + 0.05f + random.nextFloat() * 4
            val first = primitive.grow(-less)
            val second = primitive.grow(-more)
            val message = "case $case, $less then $more: $points"
            val before = region(add(primitive))
            val afterLess = LayerShape.Region(first.value.map { RegionPart(CombineOp.Add, it) })
            val afterMore = LayerShape.Region(second.value.map { RegionPart(CombineOp.Add, it) })
            val box = Rect.of(points).inflate(1f)
            val step = 0.31f + random.nextFloat() * 0.1f
            assertKeepsCoverage(before, afterLess, grow = false, box, step, message)
            assertKeepsCoverage(afterLess, afterMore, grow = false, box, step, message)
            if (second.reach == EditReach.Full) assertEquals(EditReach.Full, first.reach, message)
            if (second.reach != EditReach.Full) stopped++
            if (thinnest(points) < 1) {
                thinOriginals++
                for (result in listOf(first, second)) {
                    assertEquals(EditReach.None(UnavailableReason.LayerAtMinimumSize), result.reach, message)
                    assertEquals(points, outlineOf(result.value.single()), message)
                }
            } else {
                for (result in listOf(first, second)) {
                    for (outline in result.value.map { outlineOf(it) }) {
                        assertTrue(thinnest(outline) >= 1 - 1e-3, "Part of ${thinnest(outline)} px in $outline, $message")
                    }
                }
            }
        }
        assertTrue(thinOriginals in 1 until CASES / 2, "$thinOriginals outlines started under a pixel")
        assertTrue(stopped >= CASES / 4, "Only $stopped of $CASES shrinks stopped short")
    }

    @Test
    fun spikyConcaveOutlinesShrinkLessWhenAskedForLess() {
        val random = Random(73)
        repeat(CASES) { case ->
            val count = random.nextInt(5, 16)
            val step = 2 * PI / count
            var points =
                List(count) { i ->
                    val angle = i * step + (random.nextDouble() - 0.5) * 0.8 * step
                    val radius = if (random.nextInt(3) == 0) 2 + random.nextFloat() * 6 else 10 + random.nextFloat() * 60
                    Point((100 + radius * cos(angle)).toFloat(), (100 + radius * sin(angle)).toFloat())
                }
            if (random.nextBoolean()) points = points.reversed()
            val primitive = if (random.nextBoolean()) RegionPrimitive.Polygon(points) else RegionPrimitive.Lasso(points)
            val less = 0.2f + random.nextFloat() * 6
            val more = less + 0.05f + random.nextFloat() * 6
            val afterLess = LayerShape.Region(primitive.grow(-less).value.map { RegionPart(CombineOp.Add, it) })
            val afterMore = LayerShape.Region(primitive.grow(-more).value.map { RegionPart(CombineOp.Add, it) })
            val box = Rect.of(points).inflate(1f)
            assertKeepsCoverage(afterLess, afterMore, grow = false, box, 0.53f + random.nextFloat() * 0.1f, "case $case, $less then $more")
        }
    }

    @Test
    fun largeLassosGrowAndShrinkQuickly() {
        val random = Random(61)
        val circle =
            List(5000) { i ->
                val angle = i * 2 * PI / 5000
                val radius = 600 + random.nextFloat() * 2 - 1
                Point((700 + radius * cos(angle)).toFloat(), (700 + radius * sin(angle)).toFloat())
            }
        // Two jittered turns cross each other hundreds of times, so the outline is offset whole and every try fails
        val twice =
            List(5000) { i ->
                val angle = i * 4 * PI / 5000
                val radius = 600 + random.nextFloat() * 6 - 3
                Point((700 + radius * cos(angle)).toFloat(), (700 + radius * sin(angle)).toFloat())
            }
        val overshooting =
            List(5000) { i ->
                val along = i / 4999.0
                val radius = 600 + 60 * along + random.nextFloat() * 2 - 1
                Point((700 + radius * cos(along * 2.2 * PI)).toFloat(), (700 + radius * sin(along * 2.2 * PI)).toFloat())
            }
        // A peanut with a 2 px neck, starting just past it, so every shrink try that pinches is caught last in the list
        val peanut =
            List(5000) { i ->
                val angle = PI / 2 + 0.05 + i * 2 * PI / 5000
                val radius = 1 + 600 * cos(angle) * cos(angle) + random.nextFloat() * 0.2 - 0.1
                Point((700 + radius * cos(angle)).toFloat(), (700 + radius * sin(angle)).toFloat())
            }
        // A smooth dumbbell with a 4 px neck, so a shrink searches for the depth where the neck is a pixel wide
        val dumbbell =
            List(5000) { i ->
                val angle = i * 2 * PI / 5000
                val radius = 2 + 600 * cos(angle) * cos(angle)
                Point((700 + radius * cos(angle)).toFloat(), (700 + radius * sin(angle)).toFloat())
            }
        for (amount in listOf(-4f, -1000f)) {
            assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), RegionPrimitive.Lasso(dumbbell).grow(amount).reach)
        }
        val outlines =
            listOf(
                "circle" to circle,
                "twice round" to twice,
                "overshooting" to overshooting,
                "peanut" to peanut,
                "dumbbell" to dumbbell,
            )
        for ((name, points) in outlines) {
            for (amount in listOf(4f, -4f, -1000f)) {
                val shape = region(add(RegionPrimitive.Lasso(points)))
                repeat(5) { shape.grown(amount) }
                val times = List(10) { measureTime { shape.grown(amount) } }.sorted()
                println("5000 point $name grown by $amount: fastest ${times.first()}, median ${times[5]}, slowest ${times.last()}")
                // Loose for a loaded machine against the 20 ms aimed for, tight enough to catch testing every edge pair
                assertTrue(times[5] < 500.milliseconds, "5000 point $name grown by $amount took $times")
            }
        }
        val grown = outlinesOf(RegionPrimitive.Lasso(circle).grown(4f))
        assertTrue(grown != circle, "The jittered circle did not grow")
    }

    @Test
    fun nearlyOppositeNormalsGiveAFiniteMiter() {
        val p = Point(1.7136025f, 1.2737597f)
        val v = Point(892.0417f, -280.1948f)
        val n = Point(1.7136008f, 1.2737621f)
        val spiked = listOf(Point(-50f, -50f), p, v, n, Point(-50f, 50f))
        for (points in listOf(listOf(p, v, n), spiked)) {
            for (amount in listOf(-20f, -1f, 1f, 20f)) {
                val grown = outlinesOf(RegionPrimitive.Lasso(points).grown(amount))
                assertTrue(grown.all { it.isFinite }, "$points grown by $amount gave $grown")
            }
        }
        // A NaN miter would only be caught and the outline left in place, so the spiked outline has to really grow
        for (amount in listOf(1f, 20f)) {
            assertTrue(outlinesOf(RegionPrimitive.Lasso(spiked).grown(amount)) != spiked, "Spiked outline did not grow by $amount")
        }
    }

    @Test
    fun spikesAndNearDuplicatesNeverGiveNonFinitePoints() {
        val random = Random(41)
        repeat(CASES) { case ->
            val points = mutableListOf<Point>()
            repeat(random.nextInt(3, 12)) {
                val point = Point(random.nextFloat() * 400 - 200, random.nextFloat() * 400 - 200)
                points += point
                when (random.nextInt(3)) {
                    0 -> {
                        points += point + Point(random.nextFloat() * 2e-4f, random.nextFloat() * 2e-4f)
                    }

                    1 -> {
                        points += Point(random.nextFloat() * 2000 - 1000, random.nextFloat() * 2000 - 1000)
                        points += point + Point(random.nextFloat() * 4e-6f - 2e-6f, random.nextFloat() * 4e-6f - 2e-6f)
                    }
                }
            }
            val amount = random.nextFloat() * 200 - 100
            for (primitive in listOf(RegionPrimitive.Lasso(points), RegionPrimitive.Polygon(points))) {
                val grown = outlinesOf(primitive.grown(amount))
                assertTrue(grown.all { it.isFinite }, "case $case: $points grown by $amount gave $grown")
            }
        }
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
    fun aFreehandStrokeShrinksPastItsClosePoints() {
        val straight = LayerShape.Stroke.single((0..50).map { Point(it.toFloat(), 0f) }, 10f, EndCaps.Flat)
        val shorter = growShrink(testLayer(1, straight), -2f)
        assertEquals(EditReach.Full, shorter.reach)
        val points = (shorter.value.shape as LayerShape.Stroke).lines.single()
        assertEquals(Point(2f, 0f), points.first())
        assertEquals(Point(48f, 0f), points.last())

        val corner = (0..10).map { Point(it.toFloat(), 0f) } + (1..10).map { Point(10f, it.toFloat()) }
        val cut = growShrink(testLayer(2, straight.withPoints(listOf(corner))), -4.5f)
        assertEquals(EditReach.Full, cut.reach)
        val left = (cut.value.shape as LayerShape.Stroke).lines.single()
        assertEquals(Point(4.5f, 0f), left.first())
        assertEquals(Point(10f, 5.5f), left.last())
        assertTrue(Point(10f, 0f) in left)
    }

    @Test
    fun nudgeRefusesToLeaveTheFloatRange() {
        val layer = testLayer(1, stroke(Point(0f, 0f), Point(Float.MAX_VALUE, 0f)))
        val refused = nudge(layer, Float.MAX_VALUE, 0f)
        assertSame(layer, refused.value)
        assertEquals(EditReach.None(UnavailableReason.LayerOutOfRange), refused.reach)
        assertEquals(EditReach.Full, nudge(layer, -1f, 0f).reach)
    }

    @Test
    fun extendStrokeEndProjectsOntoTheEndTangent() {
        val line = stroke(Point(0f, 0f), Point(10f, 0f))
        assertEquals(
            EditResult(stroke(Point(0f, 0f), Point(20f, 0f)), EditReach.Full),
            extendStrokeEnd(line, atStart = false, newEnd = Point(20f, 5f)),
        )
        assertEquals(stroke(Point(-4f, 0f), Point(10f, 0f)), extendStrokeEnd(line, atStart = true, newEnd = Point(-4f, 2f)).value)
        val bent = stroke(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f))
        assertEquals(
            stroke(Point(0f, 0f), Point(10f, 0f), Point(10f, 25f)),
            extendStrokeEnd(bent, atStart = false, newEnd = Point(3f, 25f)).value,
        )
    }

    @Test
    fun extendStrokeEndKeepsOnePixelAndNeedsATangent() {
        val line = stroke(Point(0f, 0f), Point(10f, 0f))
        val short = extendStrokeEnd(line, atStart = false, newEnd = Point(-5f, 3f))
        assertEquals(EditResult(stroke(Point(0f, 0f), Point(1f, 0f)), EditReach.Partial(UnavailableReason.LayerAtMinimumSize)), short)
        assertEquals(
            EditReach.None(UnavailableReason.LayerAtMinimumSize),
            extendStrokeEnd(short.value, atStart = false, newEnd = Point(-5f, 0f)).reach,
        )
        val dot = stroke(Point(2f, 2f), Point(2f, 2f))
        val refused = extendStrokeEnd(dot, atStart = true, newEnd = Point(9f, 9f))
        assertSame(dot, refused.value)
        assertEquals(EditReach.None(UnavailableReason.StrokeHasNoDirection), refused.reach)
    }

    /** Tries [primitive] as an Add and as a Subtract part under a rectangle that leaves part of it out, both ways. */
    private fun assertCoverageUnderARectangle(
        primitive: RegionPrimitive,
        amount: Float,
        random: Random,
        message: String,
    ) {
        val outline = outlineOf(primitive)
        val box = Rect.of(outline).inflate(abs(amount) + 2)
        // The Add cover stops halfway so the part decides about half the samples, the Subtract cover holds nearly all of it
        val shapes =
            listOf(
                region(add(rectangle(0f, 0f, 100f, 220f)), add(primitive)),
                region(add(rectangle(0f, 0f, 150f, 220f)), subtract(primitive)),
            )
        for (shape in shapes) {
            for (signed in listOf(amount, -amount)) {
                val step = 2.3f + random.nextFloat()
                assertKeepsCoverage(shape, shape.grown(signed) as LayerShape.Region, signed > 0, box, step, "$message, $signed, $shape")
            }
        }
    }

    /**
     * Samples a grid over [box]. A grow may not uncover a covered point and a shrink may not cover a new one. Points
     * within 0.01 px of an outline before or after are skipped, since the hit test rounds there.
     */
    private fun assertKeepsCoverage(
        before: LayerShape.Region,
        after: LayerShape.Region,
        grow: Boolean,
        box: Rect,
        step: Float,
        message: String = "",
    ) {
        val outlines =
            (before.parts + after.parts).mapNotNull {
                (it.primitive as? RegionPrimitive.Lasso)?.points
                    ?: (it.primitive as? RegionPrimitive.Polygon)?.points
            }
        var y = box.top + step / 3
        while (y <= box.bottom) {
            var x = box.left + step / 3
            while (x <= box.right) {
                val point = Point(x, y)
                val was = before.isHit(point, 0f)
                val now = after.isHit(point, 0f)
                val broken = if (grow) was && !now else now && !was
                if (broken && outlines.none { distanceToPolyline(point, it, closed = true) < 0.01 }) {
                    fail("${if (grow) "Grow uncovered" else "Shrink covered"} $point: $before to $after. $message")
                }
                x += step
            }
            y += step
        }
    }

    private fun outlinesOf(primitives: List<RegionPrimitive>): List<Point> = primitives.flatMap { outlineOf(it) }

    /**
     * A bar with rectangular teeth on top and sometimes below, turned by a random angle about its middle and moved to
     * (100, 100). Teeth and the bar are 1.05 to 6 px wide, and about one in twelve is 0.3 to 0.9 px instead.
     */
    private fun turnedSkyline(random: Random): List<Point> {
        fun width() = if (random.nextInt(12) == 0) 0.3f + random.nextFloat() * 0.6f else 1.05f + random.nextFloat() * 5
        val body = width()
        val points = mutableListOf(Point(0f, 0f))
        var x = 0f
        repeat(random.nextInt(1, 5)) {
            x += 0.5f + random.nextFloat() * 6
            val height = 1 + random.nextFloat() * 20
            val toothWidth = width()
            points += listOf(Point(x, 0f), Point(x, -height), Point(x + toothWidth, -height), Point(x + toothWidth, 0f))
            x += toothWidth
        }
        x += 0.5f + random.nextFloat() * 6
        points += Point(x, 0f)
        points += Point(x, body)
        var bottomX = x
        var bottomTeeth = random.nextInt(0, 4)
        while (bottomTeeth-- > 0) {
            bottomX -= 0.5f + random.nextFloat() * 4
            val toothWidth = width()
            if (bottomX - toothWidth < 0.5f) break
            val depth = body + 1 + random.nextFloat() * 20
            points +=
                listOf(Point(bottomX, body), Point(bottomX, depth), Point(bottomX - toothWidth, depth), Point(bottomX - toothWidth, body))
            bottomX -= toothWidth
        }
        points += Point(0f, body)
        val angle = random.nextDouble() * 2 * PI
        val centre = Point(x / 2, body / 2)
        return points.map {
            val dx = it.x - centre.x
            val dy = it.y - centre.y
            Point((100 + dx * cos(angle) - dy * sin(angle)).toFloat(), (100 + dx * sin(angle) + dy * cos(angle)).toFloat())
        }
    }

    /**
     * The shortest ray from a side of [outline] along its inward normal to another side. Rays start every quarter pixel
     * or closer along each side and never at its ends. Sides shorter than 0.001 px have no direction to trust and send
     * no rays.
     */
    private fun thinnest(outline: List<Point>): Double {
        val area =
            outline.indices.sumOf { i ->
                outline[i].x.toDouble() * outline[(i + 1) % outline.size].y -
                    outline[(i + 1) % outline.size].x.toDouble() * outline[i].y
            }
        var thinnest = Double.POSITIVE_INFINITY
        for (i in outline.indices) {
            val a = outline[i]
            val b = outline[(i + 1) % outline.size]
            val dx = b.x.toDouble() - a.x
            val dy = b.y.toDouble() - a.y
            val length = hypot(dx, dy)
            if (length < 1e-3) continue
            // With y down and a positive signed area, (dy, -dx) points out
            val nx = -sign(area) * dy / length
            val ny = sign(area) * dx / length
            val samples = maxOf(2, ceil(length / 0.25).toInt())
            for (k in 0 until samples) {
                val t = (k + 0.5) / samples
                val px = a.x + t * dx
                val py = a.y + t * dy
                for (j in outline.indices) {
                    if (j == i) continue
                    val c = outline[j]
                    val d = outline[(j + 1) % outline.size]
                    val ex = d.x.toDouble() - c.x
                    val ey = d.y.toDouble() - c.y
                    val across = nx * ey - ny * ex
                    if (abs(across) < 1e-12) continue
                    val wx = c.x - px
                    val wy = c.y - py
                    val along = (wx * ey - wy * ex) / across
                    val u = (wx * ny - wy * nx) / across
                    if (along > 1e-6 && u in 0.0..1.0) thinnest = minOf(thinnest, along)
                }
            }
        }
        return thinnest
    }

    /** A freehand circle about (200, 200) that goes [overshootDegrees] past its start, between radius 100 and 110. */
    private fun overshootingLasso(
        overshootDegrees: Double,
        jitter: Float,
        endsInside: Boolean,
        random: Random,
    ): List<Point> {
        val count = 300
        val sweep = (360 + overshootDegrees) * PI / 180
        return List(count) { i ->
            val along = i / (count - 1.0)
            val radius = (if (endsInside) 110 - 10 * along else 100 + 10 * along) + (random.nextFloat() * 2 - 1) * jitter
            Point((200 + radius * cos(along * sweep)).toFloat(), (200 + radius * sin(along * sweep)).toFloat())
        }
    }

    private fun outlineOf(primitive: RegionPrimitive): List<Point> =
        when (primitive) {
            is RegionPrimitive.Lasso -> primitive.points
            is RegionPrimitive.Polygon -> primitive.points
            else -> error("Not an outline: $primitive")
        }

    private fun selfCrossing(points: List<Point>): Boolean {
        for (i in points.indices) {
            for (j in i + 2 until points.size) {
                if (i == 0 && j == points.lastIndex) continue
                val a0 = points[i]
                val a1 = points[(i + 1) % points.size]
                val b0 = points[j]
                val b1 = points[(j + 1) % points.size]
                if (side(a0, a1, b0) * side(a0, a1, b1) < 0 && side(b0, b1, a0) * side(b0, b1, a1) < 0) return true
            }
        }
        return false
    }

    private fun side(
        origin: Point,
        a: Point,
        b: Point,
    ): Double = (a.x.toDouble() - origin.x) * (b.y.toDouble() - origin.y) - (a.y.toDouble() - origin.y) * (b.x.toDouble() - origin.x)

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

    @Test
    fun growAndShrinkKeepASquareSquare() {
        val square = RegionPrimitive.Rectangle(Point(50f, 50f), 30f, 30f, 15f, square = true)
        val circle = RegionPrimitive.Ellipse(Point(150f, 50f), 30f, 30f, square = true)
        for (amount in listOf(2f, -2f, -20f)) {
            for (primitive in square.grown(amount) + circle.grown(amount)) {
                val (width, height) =
                    when (primitive) {
                        is RegionPrimitive.Rectangle -> primitive.width to primitive.height
                        is RegionPrimitive.Ellipse -> primitive.width to primitive.height
                        else -> fail("Expected a rectangle or ellipse")
                    }
                assertEquals(width, height)
                assertTrue(primitive.square)
            }
        }
    }

    @Test
    fun aScaledStrokeLayerScalesItsPointsAndWidthsAboutTheAnchor() {
        val layer =
            LayerShape.Stroke(
                listOf(
                    StrokePath(listOf(Point(10f, 10f), Point(30f, 10f)), 8f, EndCaps.Round),
                    StrokePath(listOf(Point(10f, 20f), Point(10f, 40f)), 4f, EndCaps.Flat, RedactionStyle.Blur(0.5f)),
                ),
            )
        val scaled = layer.scaled(Point(10f, 10f), 1.5f)
        assertEquals(listOf(Point(10f, 10f), Point(40f, 10f)), scaled.paths[0].points)
        assertEquals(listOf(Point(10f, 25f), Point(10f, 55f)), scaled.paths[1].points)
        assertEquals(listOf(12f, 6f), scaled.paths.map { it.width })
        assertEquals(layer.paths.map { it.style to it.caps }, scaled.paths.map { it.style to it.caps })
    }

    @Test
    fun aScaledStrokeLayerStopsWhereItsThinnestPathKeepsOnePixel() {
        val layer =
            LayerShape.Stroke(
                listOf(
                    StrokePath(listOf(Point(0f, 0f), Point(40f, 0f)), 8f, EndCaps.Round),
                    StrokePath(listOf(Point(0f, 10f), Point(40f, 10f)), 2f, EndCaps.Round),
                ),
            )
        assertEquals(listOf(4f, 1f), layer.scaled(Point.Zero, 0.1f).paths.map { it.width })
        assertEquals(listOf(4f, 1f), layer.scaled(Point.Zero, -3f).paths.map { it.width })
        assertEquals(layer, layer.scaled(Point.Zero, Float.NaN))
    }

    private companion object {
        const val CASES = 300
    }
}
