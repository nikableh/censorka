package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShapeOnImageTest {
    private val size = ImageSize(200, 100)

    private fun LayerShape.shows(transform: ImageTransform = ImageTransform()) = showsOnImage(size, transform)

    private fun flat(
        vararg points: Point,
        ruler: Boolean = false,
    ) = LayerShape.Stroke.single(points.toList(), 20f, EndCaps.Flat, ruler)

    @Test
    fun aTapPastTheEdgeShowsOnlyWhenItsWidthReachesTheImage() {
        for (caps in EndCaps.entries) {
            assertTrue(stroke(Point(-9f, 50f), width = 20f).withCaps(caps).shows(), "$caps")
            assertFalse(stroke(Point(-10f, 50f), width = 20f).withCaps(caps).shows(), "$caps")
            assertFalse(stroke(Point(211f, 50f), width = 20f).withCaps(caps).shows(), "$caps")
        }
    }

    @Test
    fun aSquareReachesTheImagesCornerWhereADiscDoesNot() {
        val tap = stroke(Point(-8f, -8f), width = 20f)
        assertFalse(tap.shows())
        assertTrue(tap.withCaps(EndCaps.Flat).shows())
    }

    @Test
    fun aStrokeAcrossTheImageShowsWithBothEndsOutside() {
        val across = arrayOf(Point(-50f, 50f), Point(250f, 50f))
        assertTrue(stroke(*across, width = 2f).shows())
        assertTrue(flat(*across).shows())
        assertTrue(flat(*across, ruler = true).shows())
    }

    @Test
    fun aStrokeAroundACornerOfTheImageDoesNotShow() {
        // Its box covers the image's corner, the stroke itself does not
        val around = arrayOf(Point(-40f, 30f), Point(30f, -40f))
        assertFalse(stroke(*around, width = 12f).shows())
        assertFalse(flat(*around, ruler = true).withWidth(12f).shows())
        assertTrue(stroke(*around, width = 20f).shows())
        assertFalse(stroke(Point(-30f, 130f), Point(-30f, -30f), Point(230f, -30f), width = 20f).shows())
    }

    @Test
    fun aBarsButtEndStopsAtItsPoint() {
        val short = arrayOf(Point(-60f, 50f), Point(-5f, 50f))
        assertFalse(flat(*short, ruler = true).shows())
        assertTrue(flat(*short).shows())
        assertTrue(stroke(*short, width = 20f).shows())
    }

    @Test
    fun aStrokeOnThePartACropCutOffDoesNotShow() {
        val cropped = ImageTransform(crop = Rect(100f, 0f, 200f, 100f))
        val left = stroke(Point(20f, 50f), Point(80f, 50f), width = 20f)
        assertTrue(left.shows())
        assertFalse(left.shows(cropped))
        assertTrue(stroke(Point(20f, 50f), Point(95f, 50f), width = 20f).shows(cropped))
        // A flip shows the source's left half in the same crop
        assertTrue(left.shows(cropped.copy(flipHorizontal = true)))
    }

    @Test
    fun straightenTurnsTheEdgeWithTheImage() {
        val transform = ImageTransform(quarterTurns = 1, straightenDegrees = 30f, crop = Rect(20f, 60f, 80f, 140f))
        for ((x, shows) in listOf(-9f to true, -11f to false, 69f to true, 71f to false)) {
            for (caps in EndCaps.entries) {
                val points = listOf(Point(x, 20f), Point(x, 60f)).map { outputToSource(it, size, transform) }
                val bar = LayerShape.Stroke.single(points, 20f, caps, ruler = true)
                assertEquals(shows, bar.shows(transform), "$caps $x")
            }
        }
    }

    @Test
    fun aRepeatedPointChangesNothing() {
        assertFalse(stroke(Point(-30f, 50f), Point(-30f, 50f), width = 20f).shows())
        assertTrue(stroke(Point(-5f, 50f), Point(-5f, 50f), width = 20f).shows())
    }

    private fun area(primitive: RegionPrimitive) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)))

    private fun box(
        x: Float,
        y: Float,
        degrees: Float = 0f,
    ) = area(RegionPrimitive.Rectangle(Point(x, y), 40f, 40f, degrees))

    private fun disc(
        x: Float,
        y: Float,
    ) = area(RegionPrimitive.Ellipse(Point(x, y), 40f, 40f))

    @Test
    fun anAreaPastTheEdgeShowsOnlyWhenItReachesTheImage() {
        for (shape in listOf(::disc, { x: Float, y: Float -> box(x, y) })) {
            assertTrue(shape(-19f, 50f).shows())
            assertFalse(shape(-20f, 50f).shows())
            assertFalse(shape(100f, 121f).shows())
            assertTrue(shape(100f, 119f).shows())
        }
        // A turned square reaches further along the axes, and a circle does not reach the image's corner a square does
        assertTrue(box(-25f, 50f, degrees = 45f).shows())
        assertTrue(box(-16f, -16f).shows())
        assertFalse(disc(-16f, -16f).shows())
    }

    @Test
    fun anAreaRoundTheWholeImageShows() {
        assertTrue(area(RegionPrimitive.Rectangle(Point(100f, 50f), 900f, 900f)).shows())
        assertTrue(area(RegionPrimitive.Ellipse(Point(100f, 50f), 900f, 900f)).shows())
        val round = listOf(Point(-300f, -300f), Point(500f, -300f), Point(500f, 400f), Point(-300f, 400f))
        assertTrue(area(RegionPrimitive.Polygon(round)).shows())
    }

    @Test
    fun anOutlineIsNotJudgedByItsBox() {
        val corner = listOf(Point(-60f, 40f), Point(-60f, -60f), Point(40f, -60f))
        assertFalse(area(RegionPrimitive.Lasso(corner)).shows())
        // An L round the image's top left corner
        val bent =
            listOf(Point(-60f, 80f), Point(-60f, -60f), Point(180f, -60f), Point(180f, -10f), Point(-10f, -10f), Point(-10f, 80f))
        assertFalse(area(RegionPrimitive.Polygon(bent)).shows())
    }

    /** Its two loops turn opposite ways, so their signed areas cancel though both fill. */
    @Test
    fun aLassoThatCrossesItselfShows() {
        val eight = listOf(Point(50f, 20f), Point(150f, 80f), Point(150f, 20f), Point(50f, 80f))
        assertTrue(area(RegionPrimitive.Lasso(eight)).shows())
        assertFalse(area(RegionPrimitive.Lasso(eight.map { it + Point(0f, 90f) })).shows())
    }

    @Test
    fun anAreaOnThePartACropOrStraightenCutOffDoesNotShow() {
        val cropped = ImageTransform(crop = Rect(100f, 0f, 200f, 100f))
        assertFalse(box(60f, 50f).shows(cropped))
        assertFalse(disc(60f, 50f).shows(cropped))
        assertTrue(box(90f, 50f).shows(cropped))
        val transform = ImageTransform(quarterTurns = 1, straightenDegrees = 30f, crop = Rect(20f, 60f, 80f, 140f))
        for ((x, shows) in listOf(-19f to true, -21f to false, 79f to true, 81f to false)) {
            val at = outputToSource(Point(x, 40f), size, transform)
            assertEquals(shows, disc(at.x, at.y).shows(transform), "disc $x")
        }
    }
}
