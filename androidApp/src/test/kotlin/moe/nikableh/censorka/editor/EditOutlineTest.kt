package moe.nikableh.censorka.editor

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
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

/** Frame 10's outline on a freehand stroke, which holds the same box as the numbers of the adjust panel. */
class EditOutlineTest {
    private val size = ImageSize(400, 300)
    private val curve = listOf(Point(100f, 100f), Point(150f, 130f), Point(200f, 130f), Point(250f, 100f))

    @Test
    fun aCurvedStrokeIsOutlinedAtItsAdjustBox() {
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
        val bar = LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(250f, 100f)), width = 40f, caps = EndCaps.Flat, ruler = true)
        assertSame(Rect(100f, 80f, 250f, 120f), Rect.of(editOutline(bar, Document(size), gap = 0f)!!.corners))
    }

    @Test
    fun aBarHasEndAndSideHandlesAndAFreehandLayerScalesFromItsCorners() {
        val level = listOf(Point(100f, 100f), Point(250f, 100f))
        val freehand = editOutline(LayerShape.Stroke.single(level, 20f, EndCaps.Round), Document(size), gap = 0f)!!.handles
        val corners = listOf(Point(90f, 90f), Point(260f, 90f), Point(260f, 110f), Point(90f, 110f))
        assertEquals(corners, freehand.filterIsInstance<EditHandle.Scale>().map { it.knob })
        assertEquals(corners, freehand.filterIsInstance<EditHandle.Scale>().map { it.corner })
        assertEquals(corners.drop(2) + corners.take(2), freehand.filterIsInstance<EditHandle.Scale>().map { it.anchor })
        val handles = editOutline(LayerShape.Stroke.single(level, 20f, EndCaps.Flat, ruler = true), Document(size), gap = 2f)!!.handles
        assertEquals(listOf(Point(98f, 100f), Point(252f, 100f)), handles.filterIsInstance<EditHandle.End>().map { it.knob })
        val sides = handles.filterIsInstance<EditHandle.Side>()
        // The bar runs right, so its right side is the lower one on screen
        assertEquals(listOf(true to Point(175f, 112f), false to Point(175f, 88f)), sides.map { it.right to it.knob })
        assertEquals(listOf(Point(175f, 110f), Point(175f, 90f)), sides.map { it.edge })
    }

    @Test
    fun everyShapeHasARotateKnobOnAStemAboveItsOutline() {
        val shapes =
            listOf(
                LayerShape.Stroke.single(curve, width = 40f, caps = EndCaps.Round),
                LayerShape.Stroke.single(curve, width = 40f, caps = EndCaps.Flat),
                LayerShape.Stroke(listOf(StrokePath(curve, 40f, EndCaps.Flat), StrokePath(listOf(Point(300f, 200f)), 12f, EndCaps.Round))),
                LayerShape.Stroke.single(listOf(Point(100f, 100f), Point(250f, 100f)), 20f, EndCaps.Flat, ruler = true),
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
