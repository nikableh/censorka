package moe.nikableh.censorka.editor

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.rotationPivot
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frame 10's outline on a handles stroke, which holds the same box as the numbers of the transform menu. */
class EditOutlineTest {
    private val size = ImageSize(400, 300)
    private val curve = listOf(Point(100f, 100f), Point(150f, 130f), Point(200f, 130f), Point(250f, 100f))

    @Test
    fun aCurvedStrokeIsOutlinedAtItsBox() {
        val transforms = listOf(ImageTransform(), ImageTransform(straightenDegrees = 20f), ImageTransform(quarterTurns = 1))
        for (transform in transforms) {
            for (caps in EndCaps.entries) {
                val stroke = LayerShape.Stroke.single(curve, width = 40f, caps = caps)
                val corners = editOutline(stroke, Document(size, transform), gap = 0f)!!.corners
                assertSame(stroke.shownBounds(size, transform)!!, Rect.of(corners.map { sourceToOutput(it, size, transform) }))
            }
        }
    }

    @Test
    fun flatCapsEndTheOutlineWithWholeSquares() {
        val level = listOf(Point(100f, 100f), Point(150f, 100f), Point(200f, 140f), Point(250f, 140f))
        val stroke = LayerShape.Stroke.single(level, width = 40f, caps = EndCaps.Flat)
        assertSame(Rect(80f, 80f, 270f, 160f), Rect.of(editOutline(stroke, Document(size), gap = 0f)!!.corners))
    }

    @Test
    fun aStrokeLayerScalesFromItsCorners() {
        val level = listOf(Point(100f, 100f), Point(250f, 100f))
        val handles = editOutline(LayerShape.Stroke.single(level, 20f, EndCaps.Round), Document(size), gap = 0f)!!.handles
        val corners = listOf(Point(90f, 90f), Point(260f, 90f), Point(260f, 110f), Point(90f, 110f))
        assertEquals(corners, handles.filterIsInstance<EditHandle.Scale>().map { it.knob })
        assertEquals(corners, handles.filterIsInstance<EditHandle.Scale>().map { it.corner })
        assertEquals(corners.drop(2) + corners.take(2), handles.filterIsInstance<EditHandle.Scale>().map { it.anchor })
    }

    @Test
    fun anImageScalesFromItsCornersAndHasNoSideHandles() {
        val image = LayerShape.Image(ImageId("a"), ImageSize(100, 60), RegionPrimitive.Rectangle(Point(200f, 150f), 50f, 30f, 90f))
        val handles = editOutline(image, Document(size), gap = 0f, middleSide = 1f, stem = 30f)!!.handles
        assertEquals(5, handles.size)
        val corners = handles.filterIsInstance<EditHandle.Scale>()
        assertSame(Rect(185f, 125f, 215f, 175f), Rect.of(corners.map { it.corner }))
        for (corner in corners) assertEquals(0f, (corner.corner + corner.anchor).distanceTo(Point(400f, 300f)), TOLERANCE)
        assertEquals(1, handles.filterIsInstance<EditHandle.Rotate>().size)
    }

    @Test
    fun everyUnlinkedLayerHasAHandleOnEachCornerAndSide() {
        val stroke = LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(250f, 100f)), 20f, EndCaps.Round)
        val image = LayerShape.Image(ImageId("a"), ImageSize(100, 60), RegionPrimitive.Rectangle(Point(200f, 150f), 50f, 30f, 90f))
        for ((shape, box) in listOf(stroke to Rect(90f, 90f, 260f, 110f), image to Rect(185f, 125f, 215f, 175f))) {
            val edges = editOutline(shape, Document(size), gap = 3f, linked = false)!!.handles.filterIsInstance<EditHandle.Edges>()
            assertEquals(8, edges.map { it.edges }.toSet().size)
            assertSame(box, Rect.of(edges.map { it.at }))
            assertSame(box.inflate(3f), Rect.of(edges.map { it.knob }))
        }
    }

    @Test
    fun everyShapeHasARotateKnobOnAStemAboveItsOutline() {
        val shapes =
            listOf(
                LayerShape.Stroke.single(curve, width = 40f, caps = EndCaps.Round),
                LayerShape.Stroke.single(curve, width = 40f, caps = EndCaps.Flat),
                LayerShape.Stroke(listOf(StrokePath(curve, 40f, EndCaps.Flat), StrokePath(listOf(Point(300f, 200f)), 12f, EndCaps.Round))),
                LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(250f, 100f)), 20f, EndCaps.Flat),
                region(RegionPrimitive.Rectangle(Point(200f, 150f), 100f, 60f)),
                region(RegionPrimitive.Lasso(curve + Point(180f, 200f))),
            )
        for (shape in shapes) {
            val handles = editOutline(shape, Document(size), gap = 2f, stem = 30f)!!.handles
            val rotate = handles.filterIsInstance<EditHandle.Rotate>().single()
            assertEquals(shape.rotationPivot(), rotate.pivot)
            assertEquals(30f, rotate.base.distanceTo(rotate.knob), TOLERANCE)
        }
        val rectangle = region(RegionPrimitive.Rectangle(Point(200f, 150f), 100f, 60f))
        val rotate = editOutline(rectangle, Document(size), gap = 2f, stem = 30f)!!.handles.filterIsInstance<EditHandle.Rotate>().single()
        assertEquals(Point(200f, 118f), rotate.base)
        assertEquals(Point(200f, 88f), rotate.knob)
    }

    @Test
    fun aPolygonWhoseCornersAreEditedHasNoRotateKnob() {
        val polygon = region(RegionPrimitive.Polygon(curve + Point(180f, 200f)))
        val handles = editOutline(polygon, Document(size), gap = 2f, middleSide = 10f, stem = 30f)!!.handles
        assertTrue(handles.none { it is EditHandle.Rotate })
    }

    @Test
    fun aTurnedOutlineTurnsItsKnobsAboutThePivot() {
        val rectangle = region(RegionPrimitive.Rectangle(Point(200f, 150f), 100f, 60f))
        val outline = editOutline(rectangle, Document(size), gap = 0f, stem = 30f)!!
        val turned = outline.turned(Point(200f, 150f), 90f)
        val knob =
            turned.handles
                .filterIsInstance<EditHandle.Rotate>()
                .single()
                .knob
        // 90 clockwise takes the knob above the centre to its right
        assertEquals(260f, knob.x, TOLERANCE)
        assertEquals(150f, knob.y, TOLERANCE)
        assertSame(Rect(170f, 100f, 230f, 200f), Rect.of(turned.corners))
    }

    private fun region(primitive: RegionPrimitive) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)))

    private fun assertSame(
        expected: Rect,
        actual: Rect,
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE)
        assertEquals(expected.top, actual.top, TOLERANCE)
        assertEquals(expected.right, actual.right, TOLERANCE)
        assertEquals(expected.bottom, actual.bottom, TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
