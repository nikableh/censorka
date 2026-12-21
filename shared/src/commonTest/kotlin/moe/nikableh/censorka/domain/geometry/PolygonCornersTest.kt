package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PolygonCornersTest {
    private val upright = SnapFrame(0f)
    private val square = listOf(Point(100f, 100f), Point(200f, 100f), Point(200f, 200f), Point(100f, 200f))

    @Test
    fun onlyOneAddPolygonPartIsASinglePolygon() {
        val polygon = RegionPrimitive.Polygon(square)
        assertEquals(polygon, polygonRegion(square, RedactionStyle.Solid()).singlePolygon())
        val hole = RegionPart(CombineOp.Subtract, rectangle(120f, 120f, 140f, 140f))
        assertNull(LayerShape.Region(listOf(RegionPart(CombineOp.Add, polygon), hole)).singlePolygon())
        assertNull(LayerShape.Region(listOf(RegionPart(CombineOp.Add, polygon), RegionPart(CombineOp.Add, polygon))).singlePolygon())
        assertNull(LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Lasso(square)))).singlePolygon())
        assertNull(region(add(rectangle(0f, 0f, 10f, 10f))).singlePolygon())
    }

    @Test
    fun sideMiddlesFollowTheCornersAndCloseTheLoop() {
        assertEquals(
            listOf(Point(150f, 100f), Point(200f, 150f), Point(150f, 200f), Point(100f, 150f)),
            sideMiddles(square),
        )
    }

    @Test
    fun aMovedCornerSnapsAndTheOthersStay() {
        val document = Document(ImageSize(1000, 800), layers = listOf(testLayer(1, region(add(rectangle(300f, 400f, 400f, 500f))))))
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        val moved = moveCorner(square, 2, Point(303f, 250f), upright, targets, tolerance = 8f)
        assertClose(Point(300f, 250f), moved.points[2])
        assertEquals(square.filterIndexed { i, _ -> i != 2 }, moved.points.filterIndexed { i, _ -> i != 2 })
        assertTrue(moved.guides.isNotEmpty())

        val free = moveCorner(square, 2, Point(303f, 250f), upright)
        assertEquals(Point(303f, 250f), free.points[2])
        assertEquals(emptyList(), free.guides)
    }

    @Test
    fun aCornerMoveThatLeavesNoAreaKeepsTheCorners() {
        val triangle = listOf(Point(100f, 100f), Point(200f, 100f), Point(150f, 200f))
        // On top of another corner, only two distinct points are left
        val merged = moveCorner(triangle, 2, Point(200f, 100f), upright)
        assertEquals(triangle, merged.points)
        assertEquals(emptyList(), merged.guides)
    }

    @Test
    fun aCornerGoesInAfterTheSideItStartsFrom() {
        assertEquals(
            listOf(Point(100f, 100f), Point(200f, 100f), Point(200f, 200f), Point(100f, 200f), Point(100f, 150f)),
            insertCorner(square, 3, Point(100f, 150f)),
        )
        assertEquals(square, insertCorner(square, 4, Point(0f, 0f)))
    }

    @Test
    fun aCornerIsRemovedDownToThree() {
        val triangle = assertNotNull(removeCorner(square, 1))
        assertEquals(listOf(Point(100f, 100f), Point(200f, 200f), Point(100f, 200f)), triangle)
        assertNull(removeCorner(triangle, 0))
        assertNull(removeCorner(square, 7))
    }
}
