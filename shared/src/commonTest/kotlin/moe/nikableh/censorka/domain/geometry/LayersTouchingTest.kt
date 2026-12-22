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
class LayersTouchingTest {
    private val size = ImageSize(1000, 800)
    private val box = region(add(rectangle(100f, 100f, 200f, 200f)))
    private val line = stroke(Point(300f, 300f), Point(500f, 300f), width = 20f)

    private fun touched(
        frame: List<Point>,
        vararg layers: Layer,
        transform: ImageTransform = ImageTransform(),
    ): List<Long> = Document(size, transform, layers = layers.toList()).layersTouching(frame).map { it.value }

    private fun touches(
        frame: List<Point>,
        shape: LayerShape,
        transform: ImageTransform = ImageTransform(),
    ): Boolean = touched(frame, testLayer(1, shape), transform = transform).isNotEmpty()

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
    fun layersTheFrameTouchesCountBottomFirst() {
        val layers = arrayOf(testLayer(1, box), testLayer(2, line), testLayer(3, region(add(rectangle(600f, 100f, 700f, 200f)))))
        assertEquals(listOf(1L, 2L), touched(frame(150f, 150f, 350f, 310f), *layers))
        assertEquals(listOf(1L, 3L), touched(frame(190f, 120f, 610f, 140f), *layers))
        assertEquals(emptyList(), touched(frame(800f, 600f, 900f, 700f), *layers))
    }

    /** The user's case: one stroke of a layer is enough, wherever its others lie. */
    @Test
    fun oneStrokeOfALayerTakesTheLayer() {
        val two = strokeOf(listOf(listOf(Point(100f, 100f), Point(200f, 100f)), listOf(Point(700f, 600f), Point(900f, 600f))), width = 20f)
        assertEquals(true, touches(frame(80f, 80f, 220f, 120f), two))
        // Between the two strokes, inside the layer's box, there is nothing to touch
        assertEquals(false, touches(frame(300f, 200f, 600f, 500f), two))
    }

    @Test
    fun theNotchOfAnLShapeIsEmpty() {
        val ell =
            region(
                add(
                    RegionPrimitive.Lasso(
                        listOf(
                            Point(100f, 100f),
                            Point(400f, 100f),
                            Point(400f, 200f),
                            Point(200f, 200f),
                            Point(200f, 400f),
                            Point(100f, 400f),
                        ),
                    ),
                ),
            )
        assertEquals(false, touches(frame(250f, 250f, 390f, 390f), ell))
        assertEquals(true, touches(frame(190f, 250f, 390f, 390f), ell))
    }

    @Test
    fun aFrameBesideADiagonalStrokeTouchesNothing() {
        val diagonal = stroke(Point(100f, 100f), Point(500f, 500f), width = 20f)
        assertEquals(false, touches(frame(400f, 100f, 500f, 200f), diagonal))
        assertEquals(false, touches(frame(100f, 400f, 200f, 500f), diagonal))
        assertEquals(true, touches(frame(290f, 200f, 400f, 296f), diagonal))
    }

    @Test
    fun aStrokeTouchesWithItsWidthAndCaps() {
        assertEquals(true, touches(frame(300f, 309f, 500f, 330f), line))
        assertEquals(false, touches(frame(300f, 311f, 500f, 330f), line))
        // Round and flat caps both reach half the width past the end, and only a flat one fills the corner there
        for (stroke in listOf(line, line.withCaps(EndCaps.Flat))) {
            assertEquals(true, touches(frame(509f, 290f, 520f, 310f), stroke))
            assertEquals(false, touches(frame(511f, 290f, 520f, 310f), stroke))
        }
        val corner = frame(508f, 308f, 520f, 320f)
        assertEquals(false, touches(corner, line))
        assertEquals(true, touches(corner, line.withCaps(EndCaps.Flat)))
    }

    @Test
    fun aFrameWhollyInsideALargeShapeTouchesIt() {
        assertEquals(true, touches(frame(140f, 140f, 160f, 160f), box))
        assertEquals(true, touches(frame(140f, 140f, 160f, 160f), region(add(RegionPrimitive.Ellipse(Point(150f, 150f), 300f, 200f)))))
    }

    @Test
    fun hiddenAndLockedLayersStayOut() {
        val all = frame(0f, 0f, 1000f, 800f)
        assertEquals(listOf(3L), touched(all, testLayer(1, box, hidden = true), testLayer(2, box, locked = true), testLayer(3, box)))
    }

    @Test
    fun theCornersMayRunEitherWayAndTheFrameMayBeTurned() {
        val round = region(add(RegionPrimitive.Ellipse(Point(500f, 400f), 200f, 200f)))
        // In the corner of the ellipse's box, but outside the ellipse
        val corner = frame(580f, 480f, 600f, 500f).turned(45f)
        assertEquals(false, touches(corner, round))
        assertEquals(false, touches(corner.reversed(), round))
        val near = frame(550f, 450f, 570f, 470f).turned(45f)
        assertEquals(true, touches(near, round))
        assertEquals(true, touches(near.reversed(), round))
    }

    @Test
    fun whatAnEraseTookAwayTouchesNothing() {
        val erased = line.then(eraser(Point(460f, 300f), width = 120f, caps = EndCaps.Flat))
        val gap = frame(420f, 280f, 500f, 320f)
        assertEquals(true, touches(gap, line))
        assertEquals(false, touches(gap, erased))
        assertEquals(true, touches(frame(380f, 280f, 500f, 320f), erased))
    }

    @Test
    fun aLayerWithNothingLeftTouchesNothing() {
        val gone = line.then(line.paths.single().copy(width = 24f, style = null))
        assertEquals(false, touches(frame(0f, 0f, 1000f, 800f), gone))
    }

    @Test
    fun whatTheCropCutsAwayTouchesNothing() {
        val crop = ImageTransform(crop = Rect(0f, 0f, 400f, 800f))
        assertEquals(false, touches(frame(420f, 280f, 520f, 320f), line, crop))
        assertEquals(true, touches(frame(380f, 280f, 520f, 320f), line, crop))
    }

    @Test
    fun turnedFlippedAndStraightenedImagesShowTheSameLayers() {
        val view = ImageTransform(quarterTurns = 1, flipHorizontal = true, straightenDegrees = 10f)
        assertEquals(true, touches(frame(390f, 290f, 410f, 310f), line, view))
        assertEquals(false, touches(frame(390f, 320f, 410f, 340f), line, view))
    }

    @Test
    fun everyPartOfAMergedLayerCounts() {
        val merged = box.mergedWith(line)
        assertEquals(true, touches(frame(90f, 90f, 110f, 110f), merged))
        assertEquals(true, touches(frame(450f, 290f, 460f, 310f), merged))
        assertEquals(false, touches(frame(250f, 150f, 280f, 250f), merged))
    }

    @Test
    fun aDenseLayerIsSettled() {
        val scribbles =
            (0 until 60).map { row ->
                (0..100).map { Point(300f + it * 4f, 220f + row * 6f + 5f * sin(it / 2f)) }
            }
        val dense = strokeOf(scribbles, width = 4f)
        assertEquals(true, touches(frame(500f, 400f, 510f, 410f).turned(30f), dense))
        // Right beside the ends of every line, which the search has to run along
        assertEquals(false, touches(frame(704f, 150f, 800f, 650f), dense))
        assertEquals(false, touches(frame(720f, 150f, 800f, 650f).turned(3f), dense))
        assertEquals(true, touches(frame(700f, 150f, 800f, 650f).turned(3f), dense))
    }

    @Test
    fun aFrameWithNoSizeHoldsNothing() {
        assertEquals(false, touches(List(4) { Point(400f, 300f) }, line))
        assertEquals(false, touches(frame(0f, 300f, 1000f, 300f), line))
    }
}
