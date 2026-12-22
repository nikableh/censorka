package moe.nikableh.censorka.domain.geometry

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageCornersTest {
    private val photo = ImageSize(1200, 900)
    private val page = PageCorners(Point(100f, 80f), Point(1100f, 40f), Point(1150f, 860f), Point(60f, 800f))

    @Test
    fun theFlatPageIsAsLongAsTheLongerSideEachWay() {
        val leaning = PageCorners(Point(0f, 0f), Point(300f, 0f), Point(400f, 200f), Point(0f, 200f))
        assertEquals(ImageSize(400, 224), leaning.flatSize)
        assertEquals(photo, PageCorners.whole(photo).flatSize)
    }

    @Test
    fun theMapTakesEachCornerToThatOfTheFlatPageAndBack() {
        val flat = PageCorners.whole(page.flatSize).points
        page.points.zip(flat).forEach { (corner, upright) ->
            assertClose(upright, page.toFlat().map(corner), 0.01f)
            assertClose(corner, page.toPhoto().map(upright), 0.01f)
        }
    }

    @Test
    fun straightLinesStayStraight() {
        val map = page.toFlat()
        val (a, b, c) = listOf(Point(200f, 200f), Point(500f, 350f), Point(1000f, 600f)).map(map::map)
        assertEquals(0f, distanceToPolyline(b, listOf(a, c), closed = false).toFloat(), 0.01f)
    }

    @Test
    fun oneMapAfterAnotherIsTheirProduct() {
        val there = page.toFlat()
        val back = page.toPhoto()
        val point = Point(640f, 333f)
        assertClose(point, there.then(back).map(point), 0.01f)
    }

    @Test
    fun aCornerMovesByWholePixelsAndStaysInThePhoto() {
        val moved = page.dragged(PageGrab.TopLeft, Point(10.4f, -3.6f), photo)
        assertEquals(page.copy(topLeft = Point(110f, 76f)), moved)
        assertEquals(page.copy(topLeft = Point(0f, 0f)), page.dragged(PageGrab.TopLeft, Point(-500f, -500f), photo))
    }

    @Test
    fun aSideMovesBothItsCorners() {
        val moved = page.dragged(PageGrab.Right, Point(-40f, 10f), photo)
        assertEquals(page.copy(topRight = Point(1060f, 50f), bottomRight = Point(1110f, 870f)), moved)
        // The lower corner has 40 px to the photo's edge, and both stop there
        val stopped = page.dragged(PageGrab.Right, Point(0f, 300f), photo)
        assertEquals(page.copy(topRight = Point(1100f, 80f), bottomRight = Point(1150f, 900f)), stopped)
    }

    @Test
    fun aCornerStopsBeforeTheShapeFoldsOver() {
        val folded = page.dragged(PageGrab.TopLeft, Point(1000f, 700f), photo)
        assertTrue(folded.fits(photo))
        assertTrue(folded.topLeft != page.topLeft)
    }

    @Test
    fun everyDragLeavesAPageThatCanBeFlattened() {
        val random = Random(7)
        var corners = PageCorners.whole(photo)
        repeat(2000) {
            val delta = Point(random.nextInt(-900, 900).toFloat(), random.nextInt(-900, 900).toFloat())
            corners = corners.dragged(PageGrab.entries.random(random), delta, photo)
            assertTrue(corners.fits(photo), "$corners after $delta")
            assertTrue(corners.points.all { it.x == it.x.toInt().toFloat() && it.y == it.y.toInt().toFloat() })
        }
    }

    @Test
    fun aDeltaThatIsNotFiniteChangesNothing() {
        assertEquals(page, page.dragged(PageGrab.Top, Point(Float.NaN, 0f), photo))
    }

    @Test
    fun aFoldedOrFlatShapeOrOneOutsideThePhotoDoesNotFit() {
        assertTrue(page.fits(photo))
        assertFalse(page.copy(topLeft = page.topRight, topRight = page.topLeft).fits(photo))
        assertFalse(PageCorners(page.topRight, page.topLeft, page.bottomLeft, page.bottomRight).fits(photo))
        assertFalse(page.copy(bottomRight = Point(1201f, 860f)).fits(photo))
        assertFalse(page.copy(bottomRight = Point(Float.NaN, 860f)).fits(photo))
        assertFalse(PageCorners(Point(0f, 0f), Point(600f, 0f), Point(1200f, 0f), Point(0f, 900f)).fits(photo))
    }

    @Test
    fun aFingerTakesTheNearestCornerBeforeASide() {
        val points = page.points
        assertEquals(PageGrab.BottomRight, pageGrab(points, Point(1140f, 850f), 24f))
        assertEquals(PageGrab.Bottom, pageGrab(points, Point(600f, 830f), 24f))
        assertEquals(PageGrab.Left, pageGrab(points, Point(80f, 400f), 24f))
        assertNull(pageGrab(points, Point(600f, 400f), 24f))
    }
}
