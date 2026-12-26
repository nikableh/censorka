package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.area
import moe.nikableh.censorka.domain.document.mergedWith
import moe.nikableh.censorka.domain.render.RedactionStrength
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StretchTest {
    private val anchor = Point(140f, 130f)
    private val bend = listOf(Point(100f, 100f), Point(160f, 110f), Point(200f, 170f))
    private val strokes: List<LayerShape.Stroke> =
        EndCaps.entries.flatMap { caps -> listOf(bend, bend.take(2), bend.take(1)).map { strokeOf(listOf(it), 20f, caps) } }
    private val erased = strokes[3].then(eraser(Point(130f, 80f), Point(130f, 150f), width = 16f, caps = EndCaps.Flat))
    private val shapes: List<LayerShape> =
        strokes + erased + strokes[0].mergedWith(region(add(rectangle(120f, 60f, 260f, 120f)))) +
            listOf(
                rectangle(200f, 100f, 300f, 200f),
                RegionPrimitive.Ellipse(Point(150f, 140f), 80f, 40f, 20f),
                RegionPrimitive.Rectangle(Point(150f, 140f), 80f, 40f, 20f),
                RegionPrimitive.Lasso(bend + Point(120f, 200f)),
            ).map { region(add(it)) }

    private class Step(
        val map: (Point) -> Point,
        val change: (LayerShape) -> LayerShape,
    )

    private fun stretch(
        times: Float,
        degrees: Float,
    ) = Stretch(times, degrees).let { by -> Step({ by.about(anchor, it) }, { it.stretched(anchor, by) }) }

    private fun turn(degrees: Float) = Step({ it.turnedAbout(anchor, degrees) }, { it.rotated(anchor, degrees) })

    /** Taller, turned and then wider, which leaves a square brush slanted, and some more. */
    private val steps =
        listOf(stretch(1.8f, 90f), turn(30f), stretch(2.5f, 0f), stretch(0.6f, 90f), turn(-75f), stretch(0.7f, 0f))

    private fun Rect.places(): List<Point> =
        (0..PLACES).flatMap { i -> (0..PLACES).map { Point(left + width * i / PLACES, top + height * it / PLACES) } }

    private fun LayerShape.isEdge(at: Point): Boolean {
        val near = listOf(-0.4f, 0f, 0.4f)
        return near.flatMap { x -> near.map { isHit(at + Point(x, it), 0f) } }.distinct().size > 1
    }

    @Test
    fun aStretchedShapeCoversWhatTheStretchMakesOfTheOldOne() {
        for (shape in shapes) {
            var now = shape
            val from = assertNotNull(shape.bounds()).inflate(9f).places().filterNot { shape.isEdge(it) }
            assertTrue(from.any { shape.isHit(it, 0f) } && from.any { !shape.isHit(it, 0f) })
            var at = from
            for (step in steps) {
                now = step.change(now)
                at = at.map(step.map)
                for (i in from.indices) assertEquals(shape.isHit(from[i], 0f), now.isHit(at[i], 0f), "${from[i]} of $shape in $now")
            }
        }
    }

    @Test
    fun theBoxesOfAStretchedShapeHoldItAndNoMore() {
        val turned = ImageTransform(quarterTurns = 1, straightenDegrees = 12f, flipHorizontal = true)
        for (shape in shapes - erased) {
            val now = steps.take(3).fold(shape) { was, step -> step.change(was) }
            val box = assertNotNull(now.bounds())
            val frame = SnapFrame.shown(ImageSize(800, 600), turned)
            val shown = assertNotNull(now.ownBox(ImageSize(800, 600), turned))
            val framed = if (now is LayerShape.Region) SnapFrame.of(now.parts, ImageSize(800, 600), turned) else frame
            val covered = box.inflate(20f).fine().filter { now.isHit(it, 0f) }
            assertClose(Rect.of(covered), box, 2f)
            assertClose(Rect.of(covered.map(framed::toFrame)), shown, 2f)
        }
    }

    private fun Rect.fine(): List<Point> =
        generateSequence(left) { it + 1f }
            .takeWhile { it <= right }
            .flatMap { x ->
                generateSequence(top) { it + 1f }.takeWhile { it <= bottom }.map { Point(x, it) }
            }.toList()

    @Test
    fun aStretchAndItsReturnGiveTheBrushBack() {
        for (stroke in strokes) {
            for (by in listOf(Stretch(3f, 90f), Stretch(0.4f, 0f), Stretch(2f, 25f))) {
                val there = stroke.stretched(anchor, by) as LayerShape.Stroke
                assertNotNull(there.paths.single().stretch)
                val back = (there.stretched(anchor, by.copy(times = 1 / by.times)) as LayerShape.Stroke).paths.single()
                assertNull(back.stretch)
                assertClose(20f, back.width)
                assertClose(0f, back.stampDegrees)
            }
        }
    }

    @Test
    fun aStrokesDraggedEdgesFollowTheFingerAndTheOthersStay() {
        val stroke =
            LayerShape.Stroke(
                listOf(
                    StrokePath(listOf(Point(100f, 100f), Point(220f, 160f)), 20f, EndCaps.Round),
                    StrokePath(listOf(Point(130f, 170f), Point(200f, 120f)), 12f, EndCaps.Flat),
                ),
            )
        val frame = SnapFrame(25f)
        val box = stroke.strokeBox(frame::toFrame)!!

        fun dragged(
            edges: Set<BoxEdge>,
            x: Float,
            y: Float,
        ) = (stroke.resized(box, frame, edges, frame.fromFrame(Point(x, y))) as LayerShape.Stroke).strokeBox(frame::toFrame)!!
        assertClose(box.copy(right = box.right + 60f), dragged(setOf(BoxEdge.Right), box.right + 60f, 999f), 0.05f)
        assertClose(box.copy(top = box.top + 30f), dragged(setOf(BoxEdge.Top), -999f, box.top + 30f), 0.05f)
        val corner = dragged(setOf(BoxEdge.Left, BoxEdge.Bottom), box.left - 40f, box.bottom + 15f)
        assertClose(box.copy(left = box.left - 40f, bottom = box.bottom + 15f), corner, 0.05f)
        // Pulled past the edge across from it, it stops on its own side of it
        val crossed = dragged(setOf(BoxEdge.Left), box.right + 80f, 0f)
        assertClose(box.right, crossed.right, 0.05f)
        assertTrue(crossed.width in 1f..box.width / 5, "$crossed")
    }

    @Test
    fun aStretchStopsWhereTheThinnestPartKeepsAPixel() {
        val slanted = steps.take(3).fold<Step, LayerShape>(strokes[3]) { was, step -> step.change(was) }
        for (shape in shapes + slanted) {
            for (degrees in listOf(0f, 90f)) {
                val least = shape.stretched(anchor, Stretch(1e-4f, degrees))
                assertTrue(least.leastStretch(degrees) > 0.99f, "$shape at $degrees")
                when (least) {
                    is LayerShape.Stroke -> assertTrue(least.paths.all { it.width >= 1f }, "$least")
                    is LayerShape.Region -> assertTrue(least.parts.isValidRegion(), "$least")
                    is LayerShape.Framed -> Unit
                }
                assertEquals(least, least.stretched(anchor, Stretch(Float.NaN, degrees)))
            }
        }
    }

    @Test
    fun aSquareStretchesToARectangleAndATurnedRectangleToAPolygon() {
        val square = region(add(rectangle(200f, 100f, 300f, 200f).copy(square = true)))
        val wide =
            assertIs<RegionPrimitive.Rectangle>((square.stretched(anchor, Stretch(1.5f, 0f)) as LayerShape.Region).parts[0].primitive)
        assertFalse(wide.square)
        assertEquals(150f to 100f, wide.width to wide.height)
        assertTrue((square.scaled(anchor, 1.5f) as LayerShape.Region).firstSquare)
        val tilted = region(add(RegionPrimitive.Rectangle(Point(150f, 140f), 80f, 40f, 20f))).stretched(anchor, Stretch(2f, 0f))
        assertIs<RegionPrimitive.Polygon>((tilted as LayerShape.Region).parts[0].primitive)
    }

    @Test
    fun anEllipseKeepsItsWidthTheNearerWayAsItStretches() {
        var last = RegionPrimitive.Ellipse(Point(150f, 140f), 80f, 78f, 20f)
        for (times in listOf(1.01f, 1.02f, 1.05f, 1.1f, 1.3f)) {
            val next = last.stretched(anchor, Stretch(times, 0f)) as RegionPrimitive.Ellipse
            assertTrue(next.rotationDegrees in -45f..45f, "$next")
            last = next
        }
    }

    @Test
    fun aStretchedStrokeIsAsStrongAsItIsThick() {
        val level = strokeOf(listOf(listOf(Point(100f, 100f), Point(300f, 100f))), 20f)
        assertClose(20f, RedactionStrength.referenceSize(level.stretched(anchor, Stretch(4f, 0f))))
        assertClose(80f, RedactionStrength.referenceSize(level.stretched(anchor, Stretch(4f, 90f))))
    }

    @Test
    fun aStretchedStrokeShowsOnlyWhereItReaches() {
        val photo = ImageSize(100, 100)
        for (caps in EndCaps.entries) {
            val beside = LayerShape.Stroke(listOf(StrokePath(listOf(Point(130f, 50f)), 10f, caps)))
            assertFalse(beside.stretched(Point(130f, 50f), Stretch(5.9f, 0f)).showsOnImage(photo, ImageTransform()))
            assertTrue(beside.stretched(Point(130f, 50f), Stretch(6.1f, 0f)).showsOnImage(photo, ImageTransform()))
            assertFalse(beside.stretched(Point(130f, 50f), Stretch(9f, 90f)).showsOnImage(photo, ImageTransform()))
        }
    }

    @Test
    fun aFingerNextToAStretchedStrokeHitsIt() {
        for (caps in EndCaps.entries) {
            val dot =
                LayerShape
                    .Stroke(
                        listOf(StrokePath(listOf(Point(100f, 100f)), 10f, caps)),
                    ).stretched(Point(100f, 100f), Stretch(6f, 0f))
            assertTrue(dot.isHit(Point(138f, 100f), 9f))
            assertFalse(dot.isHit(Point(138f, 100f), 7f))
            assertTrue(dot.isHit(Point(100f, 113f), 9f))
            assertFalse(dot.isHit(Point(100f, 113f), 7f))
        }
    }

    @Test
    fun theChangeToAStretchedShapeIsTheStretch() {
        for (shape in shapes) {
            // The app stretches a layer along its own sides
            val by = Stretch(1.7f, SnapFrame.of(shape.area.orEmpty(), ImageSize(800, 600), ImageTransform()).degrees)
            val warp = shape.warpTo(shape.stretched(anchor, by))
            val at = Point(170f, 90f)
            assertClose(by.about(anchor, at), warp.map(at), 1.5f, "$shape")
        }
    }

    private companion object {
        const val PLACES = 40
    }
}
