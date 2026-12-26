package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayerTransformTest {
    private val size = ImageSize(1000, 800)
    private val box = region(RegionPrimitive.Rectangle(Point(300f, 200f), 100f, 40f))
    private val lasso = region(RegionPrimitive.Lasso(listOf(Point(20f, 20f), Point(90f, 30f), Point(110f, 90f), Point(30f, 100f))))
    private val line = LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(200f, 140f)), 8f, EndCaps.Round)
    private val shapes = listOf(box, lasso, line)

    private val transforms =
        listOf(
            ImageTransform(),
            ImageTransform(flipHorizontal = true),
            ImageTransform(flipVertical = true),
            ImageTransform(quarterTurns = 1),
            ImageTransform(quarterTurns = 3, flipHorizontal = true),
            ImageTransform(straightenDegrees = 12f),
        )

    private fun Rect.sides() = Point(width, height)

    private fun LayerShape.after(
        tab: TransformTab,
        amount: Float,
        transform: ImageTransform = ImageTransform(),
    ) = transformed(changeOf(tab, amount, size, transform))

    @Test
    fun xAndYMoveTheBoxAlongTheImageAsShown() {
        for (shape in shapes) {
            for (transform in transforms) {
                val before = shape.shownBounds(size, transform)!!
                val right = shape.after(TransformTab.X, 7f, transform).shownBounds(size, transform)!!
                val down = shape.after(TransformTab.Y, -5f, transform).shownBounds(size, transform)!!
                assertClose(before.translate(Point(7f, 0f)), right, 0.01f)
                assertClose(before.translate(Point(0f, -5f)), down, 0.01f)
            }
        }
    }

    @Test
    fun sizeScalesInProportionAboutThePivotAndCountsTheWidth() {
        for (shape in shapes) {
            val before = shape.ownBox(size, ImageTransform())!!
            val grown = shape.after(TransformTab.Size, 10f)
            val after = grown.ownBox(size, ImageTransform())!!
            assertClose(before.width + 10f, after.width, 0.01f)
            assertClose(before.height / before.width, after.height / after.width, 0.001f)
            assertClose(shape.rotationPivot()!!, grown.rotationPivot()!!, 0.01f)
        }
    }

    @Test
    fun widthAndHeightChangeOneOfTheLayersOwnSides() {
        val turned = region(RegionPrimitive.Rectangle(Point(300f, 200f), 100f, 40f, 33f))
        val two = StrokePath(listOf(Point(150f, 90f), Point(180f, 170f)), 14f, EndCaps.Flat)
        val strokes = LayerShape.Stroke((line as LayerShape.Stroke).paths + two)
        for (shape in shapes + turned + strokes) {
            for (transform in transforms) {
                val before = shape.ownBox(size, transform)!!
                val wider = shape.after(TransformTab.Width, 10f, transform)
                val lower = shape.after(TransformTab.Height, -7f, transform)
                assertClose(Point(before.width + 10f, before.height), wider.ownBox(size, transform)!!.sides(), 0.05f, "$transform")
                assertClose(Point(before.width, before.height - 7f), lower.ownBox(size, transform)!!.sides(), 0.05f, "$transform")
                assertClose(shape.rotationPivot()!!, wider.rotationPivot()!!, 0.01f)
                assertClose(shape.rotationPivot()!!, lower.rotationPivot()!!, 0.01f)
            }
        }
    }

    @Test
    fun aSideIsHeldBackToWhereItsThinnestPartKeepsAPixel() {
        for (shape in shapes) {
            val before = shape.ownBox(size, ImageTransform())!!
            val width = shape.reachable(TransformTab.Width, -5000f, size, ImageTransform())
            val height = shape.reachable(TransformTab.Height, -5000f, size, ImageTransform())
            val least = shape.after(TransformTab.Width, -5000f).after(TransformTab.Height, 0f).ownBox(size, ImageTransform())!!
            assertClose(before.width + width, least.width, 0.05f)
            assertClose(before.height + height, shape.after(TransformTab.Height, -5000f).ownBox(size, ImageTransform())!!.height, 0.05f)
            assertEquals(-1f, shape.reachable(TransformTab.Height, -1f, size, ImageTransform()))
        }
    }

    @Test
    fun onlyADrawnShapeWithNoSquareStartsWithItsSidesUnlinked() {
        val square = region(RegionPrimitive.Rectangle(Point(300f, 200f), 100f, 100f, square = true))
        assertEquals(listOf(false, false, true, true), listOf(box, lasso, line, square).map { it.keepsRatio() })
    }

    @Test
    fun sizeStopsWhereTheThinnestSideKeepsAPixel() {
        val least = box.after(TransformTab.Size, -500f)
        val rectangle = (least as LayerShape.Region).parts.single().primitive as RegionPrimitive.Rectangle
        assertClose(2.5f, rectangle.width)
        assertClose(1f, rectangle.height)
        assertTrue(least.parts.isValidRegion())
    }

    @Test
    fun aSizeIsHeldBackToWhatTheLayerReaches() {
        for (shape in shapes) {
            val before = shape.ownBox(size, ImageTransform())!!.width
            val held = shape.reachable(TransformTab.Size, -5000f, size, ImageTransform())
            assertClose(before + held, shape.after(TransformTab.Size, -5000f).ownBox(size, ImageTransform())!!.width, 0.01f)
            assertEquals(-1f, shape.reachable(TransformTab.Size, -1f, size, ImageTransform()))
            assertEquals(-5000f, shape.reachable(TransformTab.X, -5000f, size, ImageTransform()))
        }
    }

    @Test
    fun aRaisedAngleTurnsClockwiseOnScreenUnderEveryTransform() {
        for (transform in transforms) {
            fun screen(shape: LayerShape) =
                (shape as LayerShape.Stroke)
                    .paths
                    .single()
                    .points
                    .map { sourceToOutput(it, size, transform) }
                    .let { (a, b) -> b - a }
            val before = screen(line)
            val after = screen(line.after(TransformTab.Angle, 30f, transform))
            // y points down on screen, so a clockwise turn takes the angle up
            assertClose(before.turnedAbout(Point.Zero, 30f), after, 0.05f, "$transform")
        }
    }

    @Test
    fun anOwnAngleIsMeasuredFromLevelOnTheImageAsShown() {
        for (transform in transforms) {
            val upright = region(RegionPrimitive.Rectangle(Point(300f, 200f), 100f, 40f, SnapFrame.shown(size, transform).degrees))
            assertClose(0f, upright.ownAngle(size, transform)!!, 0.01f, "$transform")
            assertClose(20f, upright.after(TransformTab.Angle, 20f, transform).ownAngle(size, transform)!!, 0.01f, "$transform")
        }
        assertNull(lasso.ownAngle(size, ImageTransform()))
        assertNull(line.ownAngle(size, ImageTransform()))
    }

    @Test
    fun aTurnedRectangleKeepsItsOwnSize() {
        val turned = box.after(TransformTab.Angle, 33f)
        val own = turned.ownBox(size, ImageTransform())!!
        assertClose(100f, own.width, 0.01f)
        assertClose(40f, own.height, 0.01f)
    }

    @Test
    fun aDialStepsWholePixelsAndLandsOnTenthsOfADegree() {
        assertEquals(3f, TransformTab.X.stepped(from = 10.4f, by = 2.6f))
        assertEquals(-1f, TransformTab.Size.stepped(from = 0f, by = -1.2f))
        assertClose(12.4f, 12.34f + TransformTab.Angle.stepped(from = 12.34f, by = 0.1f), 0.0001f)
        assertEquals(0f, TransformTab.Angle.stepped(from = 0f, by = 0.04f))
    }

    @Test
    fun twoFingersCarryWhatIsUnderThem() {
        val shown = SnapFrame.shown(size, ImageTransform())
        val from = Segment(Point(280f, 190f), Point(330f, 215f))
        val to = Segment(Point(300f, 260f), Point(290f, 370f))
        // Two corners of a shape right under the fingers end under them
        val under = region(RegionPrimitive.Polygon(listOf(from.start, from.end, Point(400f, 300f))))
        val points =
            (
                (
                    under.transformed(
                        under.pinched(from, to, emptySet(), shown),
                    ) as LayerShape.Region
                ).parts.single().primitive as RegionPrimitive.Polygon
            ).points
        assertClose(to.start, points[0], 0.05f)
        assertClose(to.end, points[1], 0.05f)
    }

    @Test
    fun aLockHoldsItsPartOfAPinch() {
        val from = Segment(Point(280f, 190f), Point(330f, 215f))
        val to = Segment(Point(300f, 260f), Point(290f, 370f))
        for (transform in transforms) {
            val shown = SnapFrame.shown(size, transform)

            fun pinched(vararg locks: TransformControl) = box.pinched(from, to, locks.toSet(), shown)
            val free = pinched()
            assertEquals(1f, pinched(TransformControl.Size).scale)
            assertEquals(free.degrees, pinched(TransformControl.Size).degrees)
            assertEquals(0f, pinched(TransformControl.Angle).degrees)
            assertEquals(free.scale, pinched(TransformControl.Angle).scale)

            fun centre(change: LayerTransform) = sourceToOutput(box.transformed(change).rotationPivot()!!, size, transform)
            val start = centre(LayerTransform())
            assertClose(start.x, centre(pinched(TransformControl.X)).x, 0.05f, "$transform")
            assertClose(centre(free).y, centre(pinched(TransformControl.X)).y, 0.05f, "$transform")
            assertClose(start.y, centre(pinched(TransformControl.Y)).y, 0.05f, "$transform")
            assertClose(centre(free).x, centre(pinched(TransformControl.Y)).x, 0.05f, "$transform")
            assertEquals(LayerTransform(), pinched(*TransformControl.entries.toTypedArray()))
        }
    }

    @Test
    fun aPinchStopsAtTheSmallestSizeWithoutDriftingAway() {
        val shown = SnapFrame.shown(size, ImageTransform())
        val from = Segment(Point(250f, 200f), Point(350f, 200f))
        val shut = Segment(Point(299.99f, 200f), Point(300.01f, 200f))
        val least = box.transformed(box.pinched(from, shut, emptySet(), shown))
        assertClose(Point(300f, 200f), least.rotationPivot()!!, 0.05f)
        assertTrue((least as LayerShape.Region).parts.isValidRegion())
    }

    @Test
    fun aLockedAxisTakesNoSnap() {
        val targets = SnapTargets(x = listOf(SnapLine(1f, 0f, 9f)), y = listOf(SnapLine(2f, 0f, 9f)))
        assertEquals(targets, targets.unlocked(setOf(TransformControl.Size, TransformControl.Angle)))
        assertEquals(targets.copy(x = emptyList()), targets.unlocked(setOf(TransformControl.X)))
        assertEquals(targets.copy(y = emptyList()), targets.unlocked(setOf(TransformControl.Y)))
    }

    @Test
    fun aChangePastTheFloatRangeChangesNothing() {
        for (shape in shapes) {
            assertEquals(shape, shape.transformed(LayerTransform(delta = Point(Float.POSITIVE_INFINITY, 0f))))
            assertEquals(shape, shape.transformed(LayerTransform(scale = Float.MAX_VALUE)))
            assertEquals(shape, shape.transformed(LayerTransform(scale = Float.NaN)))
        }
    }

    private fun region(primitive: RegionPrimitive) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)))
}
