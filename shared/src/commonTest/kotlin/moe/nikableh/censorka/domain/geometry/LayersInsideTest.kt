package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.mergedWith
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which layers a rectangle drawn with a held finger selects. */
class LayersInsideTest {
    private val size = ImageSize(1000, 800)
    private val box = region(add(rectangle(100f, 100f, 200f, 200f)))
    private val line = stroke(Point(300f, 300f), Point(500f, 300f), width = 20f)

    private fun inside(
        frame: List<Point>,
        vararg layers: Layer,
        transform: ImageTransform = ImageTransform(),
    ): List<Long> = Document(size, transform, layers = layers.toList()).layersInside(frame).map { it.value }

    private fun inside(
        frame: List<Point>,
        shape: LayerShape,
        transform: ImageTransform = ImageTransform(),
    ): Boolean = inside(frame, testLayer(1, shape), transform = transform).isNotEmpty()

    private fun frame(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = Rect(left, top, right, bottom).corners()

    private fun List<Point>.turned(degrees: Float): List<Point> {
        val middle = Rect.of(this).center
        return map { it.turnedAbout(middle, degrees) }
    }

    @Test
    fun onlyLayersWhollyInsideCountBottomFirst() {
        val layers = arrayOf(testLayer(1, box), testLayer(2, line), testLayer(3, region(add(rectangle(600f, 100f, 700f, 200f)))))
        assertEquals(listOf(1L, 2L), inside(frame(90f, 90f, 520f, 400f), *layers))
        // The third is touched and left out
        assertEquals(listOf(1L, 2L), inside(frame(90f, 90f, 650f, 400f), *layers))
        assertEquals(emptyList(), inside(frame(150f, 150f, 180f, 180f), *layers))
        assertEquals(emptyList(), inside(frame(800f, 600f, 900f, 700f), *layers))
    }

    @Test
    fun aStrokeCountsWithItsWidthAndCaps() {
        assertEquals(true, inside(frame(289f, 289f, 511f, 311f), line))
        assertEquals(false, inside(frame(295f, 289f, 511f, 311f), line))
        assertEquals(false, inside(frame(289f, 295f, 511f, 311f), line))
        // Flat caps on a bar end at its ends
        val bar = bar(Point(300f, 300f), Point(500f, 300f), width = 20f).withCaps(EndCaps.Flat)
        assertEquals(true, inside(frame(299f, 289f, 501f, 311f), bar))
    }

    @Test
    fun hiddenAndLockedLayersStayOut() {
        val all = frame(0f, 0f, 1000f, 800f)
        assertEquals(listOf(3L), inside(all, testLayer(1, box, hidden = true), testLayer(2, box, locked = true), testLayer(3, box)))
    }

    @Test
    fun theCornersMayRunEitherWayAndTheFrameMayBeTurned() {
        val round = region(add(RegionPrimitive.Ellipse(Point(500f, 400f), 200f, 200f)))
        val turned = frame(395f, 295f, 605f, 505f).turned(45f)
        // The ellipse's box reaches past the turned frame, the ellipse does not
        assertEquals(true, inside(turned, round))
        assertEquals(true, inside(turned.reversed(), round))
        assertEquals(false, inside(turned, region(add(rectangle(400f, 300f, 600f, 500f)))))
        assertEquals(false, inside(turned.reversed(), region(add(rectangle(400f, 300f, 600f, 500f)))))
    }

    @Test
    fun whatAnEraseTookAwayMayLieOutside() {
        val erased = line.then(eraser(Point(460f, 300f), width = 120f, caps = EndCaps.Flat))
        val left = frame(280f, 280f, 410f, 320f)
        assertEquals(false, inside(left, line))
        assertEquals(true, inside(left, erased))
        assertEquals(false, inside(left, erased.then(line.paths.single().copy(points = listOf(Point(450f, 300f))))))
    }

    @Test
    fun aLayerWithNothingLeftIsNeverInside() {
        val gone = line.then(line.paths.single().copy(width = 24f, style = null))
        assertEquals(false, inside(frame(0f, 0f, 1000f, 800f), gone))
    }

    @Test
    fun whatTheCropCutsAwayMayLieOutside() {
        val crop = ImageTransform(crop = Rect(0f, 0f, 400f, 800f))
        assertEquals(false, inside(frame(280f, 280f, 401f, 320f), line))
        assertEquals(true, inside(frame(280f, 280f, 401f, 320f), line, crop))
        // Nothing of the layer shows
        assertEquals(false, inside(frame(0f, 0f, 1000f, 800f), region(add(rectangle(600f, 100f, 700f, 200f))), crop))
    }

    @Test
    fun everyPartOfAMergedLayerCounts() {
        val merged = box.mergedWith(line)
        assertEquals(false, inside(frame(90f, 90f, 210f, 210f), merged))
        assertEquals(false, inside(frame(280f, 280f, 520f, 320f), merged))
        assertEquals(true, inside(frame(90f, 90f, 520f, 320f), merged))
    }

    @Test
    fun aDenseLayerIsSettled() {
        val scribbles =
            (0 until 60).map { row ->
                (0..100).map { Point(300f + it * 4f, 220f + row * 6f + 5f * sin(it / 2f)) }
            }
        val dense = strokeOf(scribbles, width = 4f)
        val turned = frame(200f, 100f, 800f, 700f).turned(30f)
        assertEquals(true, inside(turned, dense))
        assertEquals(false, inside(frame(200f, 230f, 800f, 700f).turned(3f), dense))
        // Its box pokes out of this one, so the search decides
        val tight = frame(270f, 185f, 730f, 600f).turned(4f)
        assertEquals(true, inside(tight, dense))
    }

    @Test
    fun aFrameWithNoSizeHoldsNothing() {
        assertEquals(false, inside(List(4) { Point(300f, 300f) }, line))
        assertEquals(false, inside(frame(0f, 300f, 1000f, 300f), line))
    }
}
