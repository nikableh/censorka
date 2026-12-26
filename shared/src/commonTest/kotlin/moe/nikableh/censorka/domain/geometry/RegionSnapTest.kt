package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RegionSnapTest {
    private val size = ImageSize(1000, 800)
    private val identity = ImageTransform()
    private val upright = SnapFrame(0f)

    private fun assertDegrees(
        expected: Float,
        actual: Float,
    ) {
        val off = (actual - expected).mod(360f)
        assertTrue(off < 0.01f || off > 359.99f, "Expected $expected degrees but was $actual")
    }

    @Test
    fun aFrameMapsThereAndBack() {
        val frame = SnapFrame(-23f)
        val point = Point(312f, -48f)
        assertClose(point, frame.fromFrame(frame.toFrame(point)))
        assertClose(Point(1f, 0f), frame.toFrame(Point(0.92050487f, -0.39073113f)))
    }

    @Test
    fun theShownFrameFollowsStraightenTurnsAndFlips() {
        assertDegrees(0f, SnapFrame.shown(size, identity).degrees)
        // The image turns clockwise by 10, so a shape upright on screen turns counterclockwise on the source
        assertDegrees(-10f, SnapFrame.shown(size, ImageTransform(straightenDegrees = 10f)).degrees)
        assertDegrees(-90f, SnapFrame.shown(size, ImageTransform(quarterTurns = 1)).degrees)
        assertDegrees(180f, SnapFrame.shown(size, ImageTransform(flipHorizontal = true)).degrees)
        assertDegrees(0f, SnapFrame.shown(size, ImageTransform(flipVertical = true)).degrees)
    }

    @Test
    fun theRulerFrameLiesAlongTheRuler() {
        // The ruler reads counterclockwise on screen, rotations clockwise
        assertDegrees(-30f, SnapFrame.ruler(30f, size, identity).degrees)
        // The ruler turns the full way round, and a shape drawn along it at 210 is the one drawn at 30
        assertEquals(SnapFrame.ruler(30f, size, identity), SnapFrame.ruler(210f, size, identity))
        assertEquals(
            SnapFrame.ruler(30f, size, ImageTransform(flipHorizontal = true)),
            SnapFrame.ruler(210f, size, ImageTransform(flipHorizontal = true)),
        )
        // A horizontal flip mirrors the ruler on the source
        assertDegrees(-150f, SnapFrame.ruler(30f, size, ImageTransform(flipHorizontal = true)).degrees)
    }

    @Test
    fun aRegionUsesItsFirstShapesRotationOrTheShownFrame() {
        val turned = listOf(part(add(RegionPrimitive.Ellipse(Point(10f, 10f), 20f, 10f, 12f))))
        assertDegrees(12f, SnapFrame.of(turned, size, identity).degrees)
        val lasso = listOf(part(add(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(10f, 0f), Point(0f, 10f))))))
        assertDegrees(-10f, SnapFrame.of(lasso, size, ImageTransform(straightenDegrees = 10f)).degrees)
    }

    @Test
    fun aDraggedRectangleIsUprightInItsFrame() {
        val frame = SnapFrame(-30f)
        val anchor = frame.fromFrame(Point(100f, 100f))
        val finger = frame.fromFrame(Point(300f, 160f))
        val drawn = drawnPrimitive(SelectionShape.Rectangle, anchor, finger, frame)
        val rectangle = assertIs<RegionPrimitive.Rectangle>(drawn.primitive)
        assertClose(200f, rectangle.width)
        assertClose(60f, rectangle.height)
        assertEquals(-30f, rectangle.rotationDegrees)
        assertClose(frame.fromFrame(Point(200f, 130f)), rectangle.center)
        assertFalse(drawn.snapped)

        val ellipse = drawnPrimitive(SelectionShape.Ellipse, finger, anchor, frame).primitive
        assertIs<RegionPrimitive.Ellipse>(ellipse)
        assertClose(200f, ellipse.width)
    }

    @Test
    fun aDraggedEdgeSnapsToAnAlignedRectangle() {
        val document = Document(size, layers = listOf(testLayer(1, region(add(rectangle(400f, 100f, 500f, 200f))))))
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        val drawn = drawnPrimitive(SelectionShape.Rectangle, Point(100f, 300f), Point(395f, 350f), upright, targets, tolerance = 8f)
        val rectangle = assertIs<RegionPrimitive.Rectangle>(drawn.primitive)
        assertClose(400f, rectangle.center.x + rectangle.width / 2)
        assertTrue(drawn.snapped)
        // The guide runs down the shared edge from the target to the new rectangle
        val guide = drawn.guides.single()
        assertClose(400f, guide.start.x)
        assertClose(100f, minOf(guide.start.y, guide.end.y))
        assertClose(350f, maxOf(guide.start.y, guide.end.y))
    }

    /** A box along tilted paper: its own box edges sit where nothing on screen marks them. */
    @Test
    fun aTiltedRectangleOffersItsCornersAndNotItsBox() {
        val tilted = RegionPrimitive.Rectangle(Point(200f, 200f), 200f, 40f, rotationDegrees = 30f)
        val targets = snapTargetsIn(Document(size, layers = listOf(testLayer(1, region(add(tilted))))), upright, exclude = emptySet())
        val corner = Point(200f + 100f * 0.8660254f - 20f * 0.5f, 200f + 100f * 0.5f + 20f * 0.8660254f)
        assertEquals(4, targets.x.size)
        assertTrue(targets.x.all { it.from == it.to })
        assertTrue(targets.x.any { abs(it.position - corner.x) < 0.01f && abs(it.from - corner.y) < 0.01f })

        // Its left edge is 3 px from the corner's line. The corner catches it only when the rectangle reaches it
        val left = corner.x + 3f
        val far = drawnPrimitive(SelectionShape.Rectangle, Point(400f, 600f), Point(left, 500f), upright, targets, 8f)
        assertFalse(far.snapped)
        val near = drawnPrimitive(SelectionShape.Rectangle, Point(400f, 600f), Point(left, corner.y - 20f), upright, targets, 8f)
        assertTrue(near.snapped)
        val rectangle = assertIs<RegionPrimitive.Rectangle>(near.primitive)
        assertClose(corner.x, rectangle.center.x - rectangle.width / 2, 0.01f)
    }

    /**
     * On an image straightened by 10 degrees a source upright rectangle shows tilted, and its edges catch nothing a
     * shape upright on screen lines up with. A rectangle drawn upright on screen earlier does.
     */
    @Test
    fun onAStraightenedImageOnlyShapesUprightOnScreenSnapTheirEdges() {
        val transform = ImageTransform(straightenDegrees = 10f)
        val frame = SnapFrame.shown(size, transform)
        val tilted = rectangle(500f, 100f, 700f, 300f)
        val onScreen = RegionPrimitive.Rectangle(frame.fromFrame(Point(300f, 600f)), 100f, 100f, frame.degrees)
        val document =
            Document(size, transform, layers = listOf(testLayer(1, region(add(tilted))), testLayer(2, region(add(onScreen)))))
        val targets = snapTargetsIn(document, frame, exclude = emptySet())

        // Squares upright on screen whose source box edges come within reach of the tilted rectangle's source box,
        // while their own edges stay out of reach of its corners on screen: source axis snap would catch them all
        val tiltedOnly = snapTargetsIn(Document(size, transform, layers = listOf(testLayer(1, region(add(tilted))))), frame, emptySet())
        val sourceAxes =
            SnapTargets(
                x = listOf(SnapLine(500f, 100f, 300f), SnapLine(700f, 100f, 300f)),
                y = listOf(SnapLine(100f, 500f, 700f), SnapLine(300f, 500f, 700f)),
            )
        var cases = 0
        for (fx in 300..900 step 7) {
            for (fy in 0..500 step 7) {
                val anchor = frame.fromFrame(Point(fx.toFloat(), fy.toFloat()))
                val finger = frame.fromFrame(Point(fx + 40f, fy + 40f))
                val square = drawnPrimitive(SelectionShape.Rectangle, anchor, finger, frame).primitive
                val sourceBox = square.bounds()!!
                if (!snapResize(sourceBox, BoxEdge.entries.toSet(), sourceAxes, 8f).snapped) continue
                val box = square.extentIn(frame)!!
                val edgesX = listOf(box.left, box.right)
                val edgesY = listOf(box.top, box.bottom)
                if (tiltedOnly.x.any { corner -> edgesX.any { abs(it - corner.position) <= 8f } }) continue
                if (tiltedOnly.y.any { corner -> edgesY.any { abs(it - corner.position) <= 8f } }) continue
                cases++
                assertFalse(drawnPrimitive(SelectionShape.Rectangle, anchor, finger, frame, tiltedOnly, 8f).snapped, "Square at $fx, $fy")
            }
        }
        assertTrue(cases > 20, "Only $cases squares tested")

        // The upright one's right edge is at frame x 350
        val hit =
            drawnPrimitive(
                SelectionShape.Rectangle,
                frame.fromFrame(Point(355f, 700f)),
                frame.fromFrame(Point(420f, 760f)),
                frame,
                targets,
                8f,
            )
        assertTrue(hit.snapped)
        val box = hit.primitive.extentIn(frame)!!
        assertClose(350f, box.left, 0.01f)
    }

    @Test
    fun hiddenExcludedAndLassoLayersOfferNothing() {
        val lasso = RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(50f, 0f), Point(50f, 50f)))
        val document =
            Document(
                size,
                layers =
                    listOf(
                        testLayer(1, region(add(rectangle(0f, 0f, 10f, 10f))), hidden = true),
                        testLayer(2, region(add(rectangle(20f, 0f, 30f, 10f)))),
                        testLayer(3, region(add(lasso))),
                    ),
            )
        assertEquals(SnapTargets(emptyList(), emptyList()), snapTargetsIn(document, upright, exclude = setOf(LayerId(2))))
    }

    /** Several strokes scribbled over one spot hold ends that nothing on screen marks. */
    @Test
    fun anAreaDraggedOverFreehandStrokesNeverSnaps() {
        val scribble =
            strokeOf(
                listOf(
                    listOf(Point(300f, 300f), Point(420f, 330f)),
                    listOf(Point(310f, 340f), Point(430f, 360f)),
                    listOf(Point(350f, 380f)),
                ),
                46f,
            )
        val document = Document(size, layers = listOf(testLayer(1, scribble), testLayer(2, stroke(Point(300f, 500f), Point(400f, 500f)))))
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        val parts = region(add(rectangle(0f, 0f, 150f, 200f))).parts
        for (x in 100..450 step 3) {
            for (y in 100..450 step 3) {
                assertFalse(moveRegion(parts, Point(x.toFloat(), y.toFloat()), upright, targets, tolerance = 8f).snapped, "Area at $x, $y")
            }
        }
        assertEquals(SnapTargets.None, targets)
    }

    @Test
    fun aGroupSnapsByTheBoxRoundIt() {
        val left = testLayer(1, region(add(rectangle(100f, 300f, 150f, 350f))))
        val right = testLayer(2, region(add(rectangle(200f, 395f, 240f, 405f))))
        val document = Document(size, layers = listOf(left, right, testLayer(3, region(add(rectangle(400f, 100f, 500f, 200f))))))
        val targets = snapTargetsIn(document, upright, exclude = setOf(left.id, right.id))
        val box = groupBox(listOf(left.shape, right.shape), upright)
        assertEquals(Rect(100f, 300f, 240f, 405f), box)

        // The second region's right edge is the group's, 5 from the other region's left one
        val moved = moveGroup(box, Point(155f, 60f), upright, targets, tolerance = 8f)
        assertClose(Point(160f, 60f), moved.delta)
        assertEquals(listOf(Segment(Point(400f, 100f), Point(400f, 465f))), moved.guides)
        assertEquals(MoveSnap(Point(130f, 60f), emptyList()), moveGroup(box, Point(130f, 60f), upright, targets, tolerance = 8f))
        assertEquals(MoveSnap(Point(155f, 60f), emptyList()), moveGroup(box, Point(155f, 60f), upright, targets = null))
    }

    @Test
    fun strokesInAGroupDoNotSnap() {
        val line = stroke(Point(0f, 0f), Point(100f, 0f))
        assertEquals(null, groupBox(listOf(line), upright))
        assertEquals(Rect(200f, 0f, 250f, 50f), groupBox(listOf(line, region(add(rectangle(200f, 0f, 250f, 50f)))), upright))
    }

    @Test
    fun aMovedRegionSnapsItsBoxAndCarriesEveryPart() {
        val document = Document(size, layers = listOf(testLayer(1, region(add(rectangle(400f, 100f, 500f, 200f))))))
        val parts = region(add(rectangle(100f, 100f, 200f, 150f)), subtract(rectangle(120f, 110f, 130f, 120f))).parts
        val targets = snapTargetsIn(document, upright, exclude = emptySet())

        val moved = moveRegion(parts, Point(194f, 3f), upright, targets, tolerance = 8f)
        assertTrue(moved.snapped)
        assertClose(Rect(300f, 100f, 400f, 150f), regionBox(moved.parts, upright)!!)
        val hole = assertIs<RegionPrimitive.Rectangle>(moved.parts[1].primitive)
        assertClose(Point(325f, 115f), hole.center)

        val plain = moveRegion(parts, Point(194f, 3f), upright)
        assertFalse(plain.snapped)
        assertClose(Rect(294f, 103f, 394f, 153f), regionBox(plain.parts, upright)!!)
    }

    @Test
    fun handlesSitOnTheCornersAndSidesOfATurnedBox() {
        val frame = SnapFrame(30f)
        val rectangle = RegionPrimitive.Rectangle(Point(500f, 400f), 200f, 100f, 30f)
        val handles = region(add(rectangle)).parts.handles(frame)
        assertEquals(8, handles.size)
        assertClose(frame.fromFrame(frame.toFrame(Point(500f, 400f)) + Point(100f, 50f)), handles[2].position, 0.01f)
        assertEquals(setOf(BoxEdge.Right, BoxEdge.Bottom), handles[2].edges)
        assertEquals(setOf(BoxEdge.Top), handles[4].edges)
    }

    @Test
    fun aResizeStretchesAlongTheFrameAndStopsShortOfTheOppositeEdge() {
        val frame = SnapFrame(30f)
        val rectangle = RegionPrimitive.Rectangle(Point(500f, 400f), 200f, 100f, 30f)
        val parts = region(add(rectangle)).parts
        val centre = frame.toFrame(rectangle.center)

        val wider = resizeRegion(parts, frame, setOf(BoxEdge.Right), frame.fromFrame(centre + Point(150f, 999f)))
        val stretched = assertIs<RegionPrimitive.Rectangle>(wider.parts.single().primitive)
        assertClose(250f, stretched.width, 0.01f)
        assertClose(100f, stretched.height, 0.01f)
        assertEquals(30f, stretched.rotationDegrees)
        assertClose(frame.fromFrame(centre + Point(25f, 0f)), stretched.center, 0.01f)

        val crossed = resizeRegion(parts, frame, setOf(BoxEdge.Left, BoxEdge.Top), frame.fromFrame(centre + Point(500f, 500f)))
        val floor = assertIs<RegionPrimitive.Rectangle>(crossed.parts.single().primitive)
        assertClose(MIN_LAYER_SIZE, floor.width, 0.01f)
        assertClose(MIN_LAYER_SIZE, floor.height, 0.01f)
    }

    @Test
    fun aResizeStopsWhereTheNarrowestPartKeepsOnePixel() {
        // 100 px wide in all, one part 10 px wide, so the box stops at 10 px rather than 1
        val parts = region(add(rectangle(0f, 0f, 90f, 50f)), add(rectangle(90f, 0f, 100f, 50f))).parts

        val squeezed = resizeRegion(parts, upright, setOf(BoxEdge.Right), Point(6f, 25f))
        assertTrue(squeezed.parts.isValidRegion())
        val narrow = assertIs<RegionPrimitive.Rectangle>(squeezed.parts[1].primitive)
        assertClose(MIN_LAYER_SIZE, narrow.width, 0.01f)
        assertClose(10f, regionBox(squeezed.parts, upright)!!.width, 0.01f)
    }

    @Test
    fun aResizeMovesOutlinePointsAndSnapsTheMovingEdge() {
        val lasso = RegionPrimitive.Lasso(listOf(Point(100f, 100f), Point(200f, 100f), Point(150f, 200f)))
        val document = Document(size, layers = listOf(testLayer(1, region(add(rectangle(300f, 0f, 400f, 50f))))))
        val targets = snapTargetsIn(document, upright, exclude = emptySet())

        val resized = resizeRegion(region(add(lasso)).parts, upright, setOf(BoxEdge.Right), Point(296f, 150f), targets, 8f)
        assertTrue(resized.snapped)
        val points = assertIs<RegionPrimitive.Lasso>(resized.parts.single().primitive).points
        assertClose(Point(100f, 100f), points[0])
        assertClose(Point(300f, 100f), points[1])
        assertClose(Point(200f, 200f), points[2])
    }

    @Test
    fun aSquareGrowsFromWhereTheFingerLandedByItsLongerReach() {
        val frame = SnapFrame(-30f)
        val anchor = frame.fromFrame(Point(100f, 100f))
        // Up and left of the anchor, 40 across and 70 up in the frame
        val drawn = drawnPrimitive(SelectionShape.Rectangle, anchor, frame.fromFrame(Point(60f, 30f)), frame, square = true)
        val square = assertIs<RegionPrimitive.Rectangle>(drawn.primitive)
        assertTrue(square.square)
        assertEquals(square.width, square.height)
        assertClose(70f, square.width)
        assertEquals(-30f, square.rotationDegrees)
        assertClose(frame.fromFrame(Point(65f, 65f)), square.center)

        val circle = drawnPrimitive(SelectionShape.Ellipse, anchor, frame.fromFrame(Point(190f, 120f)), frame, square = true).primitive
        assertIs<RegionPrimitive.Ellipse>(circle)
        assertTrue(circle.square)
        assertEquals(circle.width, circle.height)
        assertClose(90f, circle.width)
        assertClose(frame.fromFrame(Point(145f, 145f)), circle.center)
    }

    @Test
    fun aDrawnSquareSnapsItsCornerToTheNearerLine() {
        // The finger's longer reach is 205 across, so the dragged corner lands at (305, 305), 5 from the edge at x 300
        // and 3 from the one at y 302
        val document =
            Document(
                size,
                layers =
                    listOf(
                        testLayer(1, region(add(rectangle(300f, 0f, 400f, 50f)))),
                        testLayer(2, region(add(rectangle(0f, 302f, 50f, 400f)))),
                    ),
            )
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        val drawn = drawnPrimitive(SelectionShape.Rectangle, Point(100f, 100f), Point(305f, 292f), upright, targets, 8f, square = true)
        val square = assertIs<RegionPrimitive.Rectangle>(drawn.primitive)
        assertTrue(drawn.snapped)
        assertClose(202f, square.width)
        assertEquals(square.width, square.height)
        assertClose(Point(201f, 201f), square.center)
        val guide = drawn.guides.single()
        assertClose(302f, guide.start.y)
        assertClose(302f, guide.end.y)
    }

    @Test
    fun aRegionWithASquarePartHasOnlyCornerHandles() {
        val square = RegionPrimitive.Rectangle(Point(100f, 100f), 50f, 50f, square = true)
        assertEquals(4, region(add(square)).parts.handles(upright).size)
        assertEquals(4, region(add(rectangle(0f, 0f, 300f, 20f)), add(square)).parts.handles(upright).size)
        // A square cut out of a rectangle leaves it free to stretch
        assertEquals(8, region(add(rectangle(0f, 0f, 300f, 200f)), subtract(square)).parts.handles(upright).size)
    }

    @Test
    fun linkedSidesScaleARectangleAndUnlinkedOnesStretchASquare() {
        val rectangle = region(add(rectangle(100f, 100f, 300f, 200f))).parts
        assertEquals(4, rectangle.handles(upright, linked = true).size)
        val corner = setOf(BoxEdge.Right, BoxEdge.Bottom)
        val scaled = resizeRegion(rectangle, upright, corner, Point(400f, 210f), linked = true)
        assertClose(Rect(100f, 100f, 400f, 250f), regionBox(scaled.parts, upright)!!, 0.01f)

        val square = region(add(RegionPrimitive.Rectangle(Point(150f, 150f), 100f, 100f, square = true))).parts
        assertEquals(8, square.handles(upright, linked = false).size)
        val wide = resizeRegion(square, upright, setOf(BoxEdge.Right), Point(260f, 0f), linked = false)
        assertEquals(RegionPrimitive.Rectangle(Point(180f, 150f), 160f, 100f), wide.parts.single().primitive)
    }

    @Test
    fun aCornerScalesASquareRegionAboutTheOppositeCorner() {
        val frame = SnapFrame(20f)
        val circle = RegionPrimitive.Ellipse(frame.fromFrame(Point(150f, 150f)), 100f, 100f, 20f, square = true)
        val bar = RegionPrimitive.Rectangle(frame.fromFrame(Point(300f, 110f)), 100f, 20f, 20f)
        val parts = region(add(circle), add(bar)).parts
        // The box runs from (100, 100) to (350, 200) in the frame. The finger pulls the bottom right corner 50 across
        // and 60 down, so the box grows by its longer reach, 60 down on 100, while the top left stays
        val scaled = resizeRegion(parts, frame, setOf(BoxEdge.Right, BoxEdge.Bottom), frame.fromFrame(Point(400f, 260f)))
        assertClose(Rect(100f, 100f, 500f, 260f), regionBox(scaled.parts, frame)!!, 0.01f)
        val grown = assertIs<RegionPrimitive.Ellipse>(scaled.parts[0].primitive)
        assertEquals(grown.width, grown.height)
        assertClose(160f, grown.width, 0.01f)
        assertTrue(grown.square)
        val stretched = assertIs<RegionPrimitive.Rectangle>(scaled.parts[1].primitive)
        assertClose(160f, stretched.width, 0.01f)
        assertClose(32f, stretched.height, 0.01f)

        // Dragged past the opposite corner it stops where the bar keeps 1 pixel, still in proportion
        val crossed = resizeRegion(parts, frame, setOf(BoxEdge.Left, BoxEdge.Top), frame.fromFrame(Point(900f, 900f)))
        val floor = assertIs<RegionPrimitive.Rectangle>(crossed.parts[1].primitive)
        assertClose(MIN_LAYER_SIZE, floor.height, 0.01f)
        assertClose(5f, floor.width, 0.01f)
        assertClose(Point(350f, 200f), Point(regionBox(crossed.parts, frame)!!.right, regionBox(crossed.parts, frame)!!.bottom), 0.01f)

        // Moved, it is still a square region
        assertTrue(moveRegion(parts, Point(30f, -40f), frame).parts.keepsSquare())

        // A side alone changes nothing
        assertEquals(parts, resizeRegion(parts, frame, setOf(BoxEdge.Right), frame.fromFrame(Point(400f, 150f))).parts)
    }

    @Test
    fun aSquareCornerSnapsToTheNearerLineAndTheOtherSideFollows() {
        val document = Document(size, layers = listOf(testLayer(1, region(add(rectangle(0f, 0f, 50f, 157f))))))
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        val square = region(add(RegionPrimitive.Rectangle(Point(150f, 150f), 100f, 100f, square = true))).parts
        // The top left corner pulled to (52, 52) is 2 from the edge at x 50, and the top follows it to y 50
        val snapped = resizeRegion(square, upright, setOf(BoxEdge.Left, BoxEdge.Top), Point(52f, 52f), targets, 8f)
        assertTrue(snapped.snapped)
        assertClose(Rect(50f, 50f, 200f, 200f), regionBox(snapped.parts, upright)!!, 0.01f)
        val result = assertIs<RegionPrimitive.Rectangle>(snapped.parts.single().primitive)
        assertEquals(result.width, result.height)
    }

    @Test
    fun aPolygonCornerSnapsOnEachAxis() {
        val document = Document(size, layers = listOf(testLayer(1, region(add(rectangle(300f, 100f, 400f, 200f))))))
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        val snap = snapCorner(Point(303f, 500f), upright, targets, 8f)
        assertTrue(snap.snapped)
        assertClose(Point(300f, 500f), snap.point)
        assertEquals(Point(303f, 500f), snapCorner(Point(303f, 500f), upright, null, 8f).point)
    }

    @Test
    fun anAlignedEllipseOffersItsBoxAndATurnedOneNothing() {
        val document =
            Document(
                size,
                layers =
                    listOf(
                        testLayer(1, region(add(RegionPrimitive.Ellipse(Point(100f, 100f), 40f, 20f, 90f)))),
                        testLayer(2, region(add(RegionPrimitive.Ellipse(Point(500f, 500f), 40f, 20f, 45f)))),
                    ),
            )
        val targets = snapTargetsIn(document, upright, exclude = emptySet())
        // A quarter turn swaps the ellipse's width and height in the frame
        assertEquals(listOf(90f, 110f), targets.x.map { it.position })
        assertEquals(listOf(80f, 120f), targets.y.map { it.position })
    }

    private fun List<RegionPart>.handles(
        frame: SnapFrame,
        linked: Boolean = keepsSquare(),
    ) = boxHandles(regionBox(this, frame)!!, frame, linked)

    private fun part(pair: Pair<CombineOp, RegionPrimitive>) = RegionPart(pair.first, pair.second)
}
