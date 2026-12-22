package moe.nikableh.censorka.domain.geometry

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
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
    fun aPageThatFacesTheCameraKeepsItsPixels() {
        assertEquals(photo, PageCorners.whole(photo).flatSize(photo))
        val upright = PageCorners(Point(100f, 50f), Point(733f, 50f), Point(733f, 850f), Point(100f, 850f))
        assertEquals(ImageSize(633, 800), upright.flatSize(photo))
        val turned = PageCorners(Point(400f, 100f), Point(800f, 400f), Point(500f, 800f), Point(100f, 500f))
        assertEquals(ImageSize(500, 500), turned.flatSize(photo))
    }

    @Test
    fun aPageAtAnAngleComesOutInItsOwnProportions() {
        // Leaning both ways the corners give the focal length, here those of a wide, a main and a 2x camera
        for (focal in listOf(0.45, 0.6, 1.2)) {
            for (ratio in listOf(1 / sqrt(2.0), 1.0, sqrt(2.0))) {
                assertEquals(ratio, flatRatio(photographed(ratio, focal, tilt = 40.0, turn = 25.0)), ratio * 0.03, "$ratio at $focal")
            }
        }
        // Leaning one way they do not, and a phone's main camera is taken for granted
        for (tilt in listOf(-50.0, 20.0, 50.0)) {
            val ratio = 1 / sqrt(2.0)
            assertEquals(ratio, flatRatio(photographed(ratio, focal = 0.65, tilt = tilt, turn = 0.0)), ratio * 0.01, "tilted $tilt")
        }
    }

    @Test
    fun theFlatPageLosesNoDetailAndStaysWithinThePhotosSize() {
        val far = photographed(ratio = 0.7, focal = 0.65, tilt = 40.0, turn = 10.0, distance = 4.0)
        val flat = far.flatSize(photo)
        assertTrue(flat.width >= far.bottomLeft.distanceTo(far.bottomRight) - 1)
        assertTrue(flat.height >= far.topLeft.distanceTo(far.bottomLeft) - 1)

        val edgeOn = PageCorners(Point(500f, 440f), Point(700f, 440f), Point(1200f, 460f), Point(0f, 460f)).flatSize(photo)
        assertTrue(edgeOn.width * edgeOn.height <= photo.width * photo.height + edgeOn.width + edgeOn.height, "$edgeOn")
        assertTrue(edgeOn.width <= 1501 && edgeOn.height <= 1501, "$edgeOn")
    }

    private fun flatRatio(corners: PageCorners): Double = corners.flatSize(photo).let { it.width.toDouble() / it.height }

    /**
     * A page 1 high and [ratio] wide, [distance] away from a camera of [focal] photo diagonals, with its top leaning back by
     * [tilt] degrees and its right side by [turn].
     */
    private fun photographed(
        ratio: Double,
        focal: Double,
        tilt: Double,
        turn: Double,
        distance: Double = 3.0,
    ): PageCorners {
        val (sinTilt, cosTilt) = (tilt * PI / 180).let { sin(it) to cos(it) }
        val (sinTurn, cosTurn) = (turn * PI / 180).let { sin(it) to cos(it) }
        val (a, b, c, d) =
            listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).map { (across, down) ->
                val x = across * ratio / 2
                val y = down / 2.0
                val away = distance - y * sinTilt
                val depth = x * sinTurn + away * cosTurn
                val scale = focal * PHOTO_DIAGONAL / depth
                Point((600 + (x * cosTurn - (away - distance) * sinTurn) * scale).toFloat(), (450 + y * cosTilt * scale).toFloat())
            }
        return PageCorners(a, b, c, d)
    }

    @Test
    fun theMapTakesEachCornerToThatOfTheFlatPageAndBack() {
        val flat = PageCorners.whole(page.flatSize(photo)).points
        page.points.zip(flat).forEach { (corner, upright) ->
            assertClose(upright, page.toFlat(photo).map(corner), 0.01f)
            assertClose(corner, page.toPhoto(photo).map(upright), 0.01f)
        }
    }

    @Test
    fun straightLinesStayStraight() {
        val map = page.toFlat(photo)
        val (a, b, c) = listOf(Point(200f, 200f), Point(500f, 350f), Point(1000f, 600f)).map(map::map)
        assertEquals(0f, distanceToPolyline(b, listOf(a, c), closed = false).toFloat(), 0.01f)
    }

    @Test
    fun oneMapAfterAnotherIsTheirProduct() {
        val there = page.toFlat(photo)
        val back = page.toPhoto(photo)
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

    private companion object {
        const val PHOTO_DIAGONAL = 1500.0
    }
}
