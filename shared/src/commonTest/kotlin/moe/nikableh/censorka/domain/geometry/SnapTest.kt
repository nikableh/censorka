package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SnapTest {
    private val box = testLayer(1, region(add(rectangle(100f, 100f, 200f, 150f))))
    private val line = testLayer(2, bar(Point(300f, 400f), Point(350f, 420f), width = 2f))

    private val targets = snapTargets(Document(ImageSize(1000, 1000), layers = listOf(box, line)), exclude = null)

    @Test
    fun targetsAreBoxEdgesAndStrokeEnds() {
        assertEquals(
            listOf(100f, 200f, 299f, 351f, 300f, 350f),
            targets.x.map { it.position },
        )
        assertEquals(SnapLine(100f, 100f, 150f), targets.x.first())
        assertEquals(SnapLine(400f, 300f, 300f), targets.y.first { it.position == 400f })
    }

    @Test
    fun rulerFeaturesAreBoxCornersOfRegionsAndStrokeEnds() {
        assertEquals(
            listOf(Point(100f, 100f), Point(200f, 100f), Point(200f, 150f), Point(100f, 150f), Point(300f, 400f), Point(350f, 420f)),
            targets.points,
        )
    }

    @Test
    fun targetsSkipHiddenLayersAndTheMovingOne() {
        val hidden = testLayer(3, region(add(rectangle(0f, 0f, 10f, 10f))), hidden = true)
        val result = snapTargets(Document(ImageSize(1000, 1000), layers = listOf(box, line, hidden)), exclude = LayerId(2))
        assertEquals(listOf(100f, 200f), result.x.map { it.position })
        assertEquals(listOf(100f, 150f), result.y.map { it.position })
    }

    @Test
    fun aFreehandStrokeOffersNothing() {
        val scribble = testLayer(3, stroke(Point(500f, 500f), Point(600f, 500f)))
        assertEquals(targets, snapTargets(Document(ImageSize(1000, 1000), layers = listOf(box, line, scribble)), exclude = null))
    }

    @Test
    fun pointSnapsEachAxisToItsNearestTarget() {
        val result = snapPoint(Point(203f, 402.5f), targets, tolerance = 4f)
        assertEquals(Point(200f, 400f), result.point)
        assertTrue(result.snapped)
        assertEquals(
            listOf(
                Segment(Point(200f, 100f), Point(200f, 400f)),
                Segment(Point(200f, 400f), Point(300f, 400f)),
            ),
            result.guides,
        )
    }

    @Test
    fun pointOutsideToleranceStaysPut() {
        val result = snapPoint(Point(205f, 390f), targets, tolerance = 4f)
        assertEquals(Point(205f, 390f), result.point)
        assertFalse(result.snapped)
        assertEquals(emptyList(), result.guides)
    }

    @Test
    fun pointSnapsOneAxisAlone() {
        val result = snapPoint(Point(301.5f, 600f), targets, tolerance = 4f)
        assertEquals(Point(300f, 600f), result.point)
        assertEquals(listOf(Segment(Point(300f, 400f), Point(300f, 600f))), result.guides)
    }

    @Test
    fun movedBoxSnapsByTheNearerEdge() {
        // The right edge is 2 from 200 and the left edge 3 from 100, so the right edge wins
        val result = snapMove(Rect(97f, 500f, 202f, 520f), targets, tolerance = 4f)
        assertEquals(Rect(95f, 500f, 200f, 520f), result.box)
        assertTrue(result.snapped)
        assertEquals(listOf(Segment(Point(200f, 100f), Point(200f, 520f))), result.guides)
    }

    @Test
    fun movedBoxThatLinesUpBothEdgesShowsBothGuides() {
        val result = snapMove(Rect(101f, 300f, 201f, 310f), targets, tolerance = 4f)
        assertEquals(Rect(100f, 300f, 200f, 310f), result.box)
        assertEquals(2, result.guides.size)
    }

    @Test
    fun resizeMovesOnlyTheDraggedEdges() {
        val result = snapResize(Rect(150f, 500f, 197f, 600f), setOf(BoxEdge.Right, BoxEdge.Bottom), targets, tolerance = 4f)
        assertEquals(Rect(150f, 500f, 200f, 600f), result.box)
        assertTrue(result.snapped)
        val untouched = snapResize(Rect(98f, 500f, 150f, 600f), setOf(BoxEdge.Right), targets, tolerance = 4f)
        assertEquals(Rect(98f, 500f, 150f, 600f), untouched.box)
        assertFalse(untouched.snapped)
    }

    @Test
    fun resizeNeverSnapsAnEdgePastTheOtherOne() {
        val result = snapResize(Rect(199.5f, 500f, 200.2f, 600f), setOf(BoxEdge.Left), targets, tolerance = 4f)
        assertEquals(Rect(199.5f, 500f, 200.2f, 600f), result.box)
        assertFalse(result.snapped)
        val crossing = snapResize(Rect(198f, 500f, 201f, 600f), setOf(BoxEdge.Left, BoxEdge.Right), targets, tolerance = 4f)
        assertEquals(Rect(198f, 500f, 201f, 600f), crossing.box)
    }
}
