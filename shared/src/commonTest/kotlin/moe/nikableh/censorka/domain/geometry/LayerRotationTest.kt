package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LayerRotationTest {
    private val wobble = (0 until 30).map { i -> Point(40f + i * 4f, 80f + (i % 3) * 2f + i * 1.5f) }
    private val lasso = listOf(Point(20f, 20f), Point(90f, 30f), Point(110f, 90f), Point(60f, 70f), Point(30f, 100f))

    private val shapes =
        listOf(
            LayerShape.Stroke.single(wobble, 18f, EndCaps.Flat),
            LayerShape.Stroke.single(wobble, 18f, EndCaps.Round),
            LayerShape.Stroke(
                listOf(
                    StrokePath(wobble, 18f, EndCaps.Flat, stampDegrees = 20f),
                    StrokePath(lasso, 10f, EndCaps.Round, RedactionStyle.Blur(0.5f)),
                    StrokePath(listOf(Point(150f, 30f)), 14f, EndCaps.Flat),
                ),
            ),
            LayerShape.Stroke.single(listOf(Point(30f, 40f), Point(150f, 60f)), 12f, EndCaps.Flat, ruler = true),
            region(RegionPrimitive.Rectangle(Point(80f, 60f), 70f, 30f, rotationDegrees = 10f)),
            region(RegionPrimitive.Ellipse(Point(80f, 60f), 70f, 30f)),
            region(RegionPrimitive.Lasso(lasso)),
            region(RegionPrimitive.Polygon(lasso)),
            LayerShape.Region(
                listOf(
                    RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(80f, 60f), 90f, 60f)),
                    RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(95f, 55f), 20f, 20f)),
                    RegionPart(CombineOp.Add, RegionPrimitive.Polygon(lasso)),
                ),
            ),
        )

    @Test
    fun aRectangleTurnedAboutItsCentreKeepsItsCentreAndSize() {
        val rectangle = region(RegionPrimitive.Rectangle(Point(50f, 40f), 30f, 10f, rotationDegrees = 15f))
        val turned = rectangle.rotated(Point(50f, 40f), 30f) as LayerShape.Region
        assertEquals(RegionPrimitive.Rectangle(Point(50f, 40f), 30f, 10f, rotationDegrees = 45f), turned.parts.single().primitive)
    }

    @Test
    fun aTurnAndTheSameTurnBackGiveTheStartBack() {
        for (shape in shapes) {
            for (degrees in listOf(30f, -75f, 170f)) {
                val there = rotate(layer(shape), degrees)
                assertEquals(EditReach.Full, there.reach)
                // The pivot is taken afresh on the way back, as a second typed turn does
                val back = rotate(there.value, -degrees).value.shape
                assertClose(shape, back, "$shape $degrees")
            }
        }
    }

    @Test
    fun aTurnedShapeCoversWhatItCoveredTurned() {
        val random = Random(5)
        for (shape in shapes) {
            val pivot = shape.rotationPivot()!!
            val turned = shape.rotated(pivot, 37f)
            repeat(4000) {
                val at = Point(random.nextFloat() * 220f - 30f, random.nextFloat() * 200f - 30f)
                val there = at.turnedAbout(pivot, 37f)
                // A small slop keeps points on the edge from failing on rounding
                if (shape.isHit(at, 0f)) assertTrue(turned.isHit(there, 0.05f), "$shape $at")
                if (turned.isHit(there, 0f)) assertTrue(shape.isHit(at, 0.05f), "$shape $at")
            }
        }
    }

    @Test
    fun aSubtractPartTurnsWithTheRestAboutTheAddedParts() {
        val holed =
            LayerShape.Region(
                listOf(
                    RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(50f, 50f), 60f, 60f)),
                    RegionPart(CombineOp.Subtract, RegionPrimitive.Rectangle(Point(70f, 50f), 10f, 10f)),
                ),
            )
        assertEquals(Point(50f, 50f), holed.rotationPivot())
        val turned = holed.rotated(Point(50f, 50f), 90f) as LayerShape.Region
        val hole = turned.parts[1].primitive as RegionPrimitive.Rectangle
        assertClose(Point(50f, 70f), hole.center)
        assertEquals(CombineOp.Subtract, turned.parts[1].op)
    }

    @Test
    fun aStrokeTurnsItsStampAndABarStaysABar() {
        val bar = LayerShape.Stroke.single(listOf(Point(0f, 0f), Point(100f, 0f)), 10f, EndCaps.Flat, ruler = true)
        val turned = bar.rotated(Point(50f, 0f), 90f) as LayerShape.Stroke
        assertTrue(turned.ruler)
        val path = turned.paths.single()
        assertEquals(10f, path.width)
        assertEquals(90f, path.stampDegrees)
        assertClose(Point(50f, -50f), path.points[0])
        assertClose(Point(50f, 50f), path.points[1])
    }

    @Test
    fun everyPathOfAStrokeLayerTurnsAboutOnePivot() {
        val layer =
            LayerShape.Stroke(
                listOf(
                    StrokePath(listOf(Point(0f, 0f), Point(20f, 0f)), 6f, EndCaps.Flat),
                    StrokePath(listOf(Point(100f, 0f)), 8f, EndCaps.Flat, stampDegrees = 30f),
                ),
            )
        // The mean of the three points
        assertClose(Point(40f, 0f), layer.rotationPivot()!!)
        val turned = layer.rotated(Point(40f, 0f), 90f) as LayerShape.Stroke
        assertClose(Point(40f, -40f), turned.paths[0].points[0])
        assertClose(Point(40f, -20f), turned.paths[0].points[1])
        assertClose(Point(40f, 60f), turned.paths[1].points.single())
        assertEquals(listOf(90f, 120f), turned.paths.map { it.stampDegrees })
    }

    @Test
    fun aSquareStaysSquare() {
        val square = region(RegionPrimitive.Rectangle(Point(40f, 40f), 20f, 20f, square = true))
        val turned = rotate(layer(square), 25f).value.shape as LayerShape.Region
        val primitive = assertIs<RegionPrimitive.Rectangle>(turned.parts.single().primitive)
        assertTrue(primitive.square)
        assertEquals(20f, primitive.width)
        assertEquals(20f, primitive.height)
    }

    @Test
    fun anglesStayWithinAHalfTurnEitherWay() {
        assertEquals(-170f, halfTurnRange(190f))
        assertEquals(170f, halfTurnRange(-190f))
        assertEquals(-180f, halfTurnRange(180f))
        assertEquals(0f, halfTurnRange(360f))
        var shape: LayerShape = region(RegionPrimitive.Ellipse(Point(10f, 10f), 8f, 4f))
        repeat(40) { shape = shape.rotated(Point(10f, 10f), 100f) }
        val ellipse = (shape as LayerShape.Region).parts.single().primitive as RegionPrimitive.Ellipse
        assertTrue(ellipse.rotationDegrees in -180f..180f, "${ellipse.rotationDegrees}")
    }

    @Test
    fun aTurnThatIsNotANumberChangesNothing() {
        val start = layer(shapes.first())
        val result = rotate(start, Float.NaN)
        assertIs<EditReach.None>(result.reach)
        assertEquals(start, result.value)
    }

    @Test
    fun aTypedTurnIsCounterclockwiseOnScreenUnderEveryTransform() {
        val size = ImageSize(400, 300)
        val transforms =
            listOf(
                ImageTransform(),
                ImageTransform(flipHorizontal = true),
                ImageTransform(flipVertical = true),
                ImageTransform(flipHorizontal = true, flipVertical = true),
                ImageTransform(quarterTurns = 1),
                ImageTransform(quarterTurns = 3, flipHorizontal = true),
                ImageTransform(straightenDegrees = 12f),
            )
        val bar = LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(200f, 140f)), 8f, EndCaps.Round, ruler = true)
        for (transform in transforms) {
            fun screenAngle(shape: LayerShape.Stroke): Double {
                val (a, b) =
                    shape.paths
                        .single()
                        .points
                        .map { sourceToOutput(it, size, transform) }
                return atan2(b.y.toDouble() - a.y, b.x.toDouble() - a.x) * 180.0 / PI
            }
            val turned = bar.rotated(bar.rotationPivot()!!, shownTurnToSource(30f, transform)) as LayerShape.Stroke
            // Counterclockwise on screen, where y points down, takes the angle down by 30
            val change = halfTurnRange((screenAngle(turned) - screenAngle(bar)).toFloat())
            assertEquals(-30f, change, 0.01f, "$transform")
        }
    }

    private fun region(primitive: RegionPrimitive) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)))

    private fun layer(shape: LayerShape) = Layer(LayerId(1), 1, shape)

    private fun assertClose(
        expected: Point,
        actual: Point,
        message: String = "",
    ) = assertTrue(expected.distanceTo(actual) < TOLERANCE, "$message $expected $actual")

    private fun assertClose(
        expected: LayerShape,
        actual: LayerShape,
        message: String,
    ) {
        when (expected) {
            is LayerShape.Stroke -> {
                val stroke = assertIs<LayerShape.Stroke>(actual)
                assertEquals(expected.paths.size, stroke.paths.size, message)
                expected.paths.zip(stroke.paths).forEach { (p, q) ->
                    p.points.zip(q.points).forEach { (a, b) -> assertClose(a, b, message) }
                    assertEquals(halfTurnRange(p.stampDegrees), q.stampDegrees, TOLERANCE, message)
                    assertEquals(p.copy(points = q.points, stampDegrees = q.stampDegrees), q, message)
                }
            }

            is LayerShape.Region -> {
                val region = assertIs<LayerShape.Region>(actual)
                expected.parts.zip(region.parts).forEach { (a, b) ->
                    assertEquals(a.op, b.op)
                    when (val p = a.primitive) {
                        is RegionPrimitive.Rectangle -> {
                            val q = assertIs<RegionPrimitive.Rectangle>(b.primitive)
                            assertClose(p.center, q.center, message)
                            assertEquals(p.rotationDegrees, q.rotationDegrees, TOLERANCE, message)
                        }

                        is RegionPrimitive.Ellipse -> {
                            val q = assertIs<RegionPrimitive.Ellipse>(b.primitive)
                            assertClose(p.center, q.center, message)
                            assertEquals(p.rotationDegrees, q.rotationDegrees, TOLERANCE, message)
                        }

                        is RegionPrimitive.Lasso -> {
                            p.points.zip(assertIs<RegionPrimitive.Lasso>(b.primitive).points).forEach { (x, y) ->
                                assertClose(x, y, message)
                            }
                        }

                        is RegionPrimitive.Polygon -> {
                            p.points.zip(assertIs<RegionPrimitive.Polygon>(b.primitive).points).forEach { (x, y) ->
                                assertClose(x, y, message)
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
