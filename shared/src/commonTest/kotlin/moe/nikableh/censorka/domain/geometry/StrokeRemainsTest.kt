package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What is left of a stroke layer after erases, for its box, hits, snapping and the edits that change it. */
class StrokeRemainsTest {
    private val line = stroke(Point(50f, 100f), Point(350f, 100f), width = 20f)
    private val size = ImageSize(400, 300)

    private fun LayerShape.box() = assertNotNull(shownBounds(size, ImageTransform()))

    private fun assertBox(
        expected: Rect,
        actual: Rect,
        within: Float = 0.5f,
    ) {
        assertEquals(expected.left, actual.left, within, "left of $actual")
        assertEquals(expected.top, actual.top, within, "top of $actual")
        assertEquals(expected.right, actual.right, within, "right of $actual")
        assertEquals(expected.bottom, actual.bottom, within, "bottom of $actual")
    }

    @Test
    fun theBoxIsRoundWhatIsLeft() {
        val half = line.then(eraser(Point(300f, 100f), width = 200f, caps = EndCaps.Flat))
        assertBox(Rect(40f, 90f, 200f, 110f), half.box())
        assertEquals(line.box(), line.then(eraser(Point(200f, 100f), width = 30f)).box())
        // Rendering still reads the whole of the strokes
        assertEquals(line.bounds(), half.bounds())
    }

    @Test
    fun anErasedSpotIsNotHitButItsEdgeIsInReach() {
        val gap = line.then(eraser(Point(200f, 60f), Point(200f, 140f), width = 60f))
        assertFalse(gap.isHit(Point(200f, 100f), 0f))
        assertFalse(gap.isHit(Point(200f, 100f), 20f))
        assertTrue(gap.isHit(Point(200f, 100f), 32f))
        assertTrue(gap.isHit(Point(100f, 115f), 8f))
        assertFalse(gap.isHit(Point(100f, 125f), 8f))
    }

    @Test
    fun nothingSnapsToWhatWasErased() {
        val low = line.then(StrokePath(listOf(Point(50f, 200f), Point(350f, 200f)), 20f, EndCaps.Round))
        val erased = low.then(eraser(Point(20f, 200f), Point(380f, 200f), width = 60f), eraser(Point(350f, 100f), width = 60f))
        val targets = snapTargets(Document(size).addLayer(erased).first, exclude = null)
        assertEquals(listOf(Point(50f, 100f)), targets.points)
        assertTrue(targets.y.none { it.position in 180f..220f }, "${targets.y}")
    }

    @Test
    fun aLayerErasedInManyStrokesIsEmpty() {
        val scribble = (0..60).map { Point(60f + it * 4.5f, 100f + 30f * sin(it / 3f)) }
        for (caps in EndCaps.entries) {
            val painted = LayerShape.Stroke.single(scribble, 24f, caps)
            assertTrue(painted.hasRemains())
            val rows = (0..8).map { eraser(Point(20f, 50f + it * 12f), Point(380f, 50f + it * 12f), width = 16f, caps = caps) }
            assertFalse(painted.then(*rows.toTypedArray()).hasRemains(), "$caps")
            assertTrue(painted.then(*rows.drop(4).toTypedArray()).hasRemains(), "$caps")
            // Its own path again, a pixel wider, takes all of it
            assertFalse(painted.then(painted.paths.single().copy(width = 26f, style = null)).hasRemains(), "$caps")
        }
    }

    @Test
    fun theSearchAgreesWithHitsOnAGrid() {
        val random = Random(3)
        repeat(40) { case ->
            fun point() = Point(random.nextFloat() * 100, random.nextFloat() * 100)

            fun path(erases: Boolean): StrokePath {
                val path = eraser(point(), point(), point(), width = 6f + random.nextFloat() * 40, caps = EndCaps.entries.random(random))
                return if (erases) path else path.copy(style = line.paths.single().style)
            }
            val shape = LayerShape.Stroke(listOf(path(false), path(true), path(false), path(true), path(true)))
            val reach = path(true)
            val left = mutableListOf<Point>()
            for (y in -120..440) for (x in -120..440) Point(x / 2f, y / 2f).let { if (shape.isHit(it, 0f)) left += it }
            if (left.isNotEmpty()) {
                assertTrue(shape.hasRemains(), "case $case")
                val box = assertNotNull(shape.strokeBox { it })
                assertTrue(
                    left.all { it.x in box.left - 0.5f..box.right + 0.5f && it.y in box.top - 0.5f..box.bottom + 0.5f },
                    "case $case",
                )
                assertBox(Rect.of(left), box, within = 2.5f)
            }
            val under = LayerShape.Stroke(listOf(reach.copy(style = line.paths.single().style)))
            if (left.any { under.isHit(it, -0.5f) }) assertTrue(shape.isLeftUnder(reach, corners(-60f, 220f)), "case $case")
        }
    }

    private fun LayerShape.Stroke.hasRemains() = remainsBox(bounds()!!) { it } != null

    private fun corners(
        from: Float,
        to: Float,
    ) = listOf(Point(from, from), Point(to, from), Point(to, to), Point(from, to))

    @Test
    fun growingUncoversNothingAndShrinkingCoversNothing() {
        val erased = line.then(eraser(Point(200f, 60f), Point(200f, 140f), width = 30f))
        for (amount in listOf(4f, -4f)) {
            val after = erased.grown(amount) as LayerShape.Stroke
            assertEquals(30f - 2 * amount, after.paths.last().width)
            assertEquals(erased.paths.last().points, after.paths.last().points)
            for (y in 80..120) {
                for (x in 30..370) {
                    val point = Point(x.toFloat(), y.toFloat())
                    val (small, large) = if (amount > 0) erased to after else after to erased
                    assertTrue(!small.isHit(point, 0f) || large.isHit(point, 0f), "$amount at $point")
                }
            }
        }
        // An erase with no width left goes, and a layer with only strokes is left
        assertFalse((erased.grown(15f) as LayerShape.Stroke).hasErases)
    }

    @Test
    fun movingTurningAndScalingTakeTheErasesAlong() {
        val erased = line.then(eraser(Point(200f, 60f), Point(200f, 140f), width = 30f))
        val moved = erased.translated(Point(30f, 50f))
        assertFalse(moved.isHit(Point(230f, 150f), 0f))
        assertTrue(moved.isHit(Point(200f, 150f), 0f))

        assertEquals(line.rotationPivot(), erased.rotationPivot())
        val turned = erased.rotated(erased.rotationPivot()!!, 90f)
        assertFalse(turned.isHit(Point(200f, 100f), 0f))
        assertTrue(turned.isHit(Point(200f, 130f), 0f))
    }

    @Test
    fun theBoxFollowsATurnedImage() {
        val half = line.then(eraser(Point(300f, 100f), width = 200f, caps = EndCaps.Flat))
        val radians = 0.5236f
        val box =
            assertNotNull(half.strokeBox { Point(it.x * cos(radians) - it.y * sin(radians), it.x * sin(radians) + it.y * cos(radians)) })
        val whole =
            assertNotNull(
                line.strokeBox {
                    Point(
                        it.x * cos(radians) - it.y * sin(radians),
                        it.x * sin(radians) + it.y * cos(radians),
                    )
                },
            )
        assertEquals(whole.left, box.left, 0.5f)
        assertTrue(box.right < whole.right - 100f)
        assertNull(stroke().strokeBox { it })
    }
}
