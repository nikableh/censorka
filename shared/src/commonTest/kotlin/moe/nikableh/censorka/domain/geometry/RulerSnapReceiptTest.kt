package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TipShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Frames 7 and 18's receipt: paper turned 30 degrees on the photo, with three bars along its lines. The paper's x axis
 * runs along a 30 degree ruler and its y axis across it, so the expected snaps are worked out in paper units, apart
 * from the code under test. One paper unit is two source pixels, as in the app's screenshot fixture.
 */
class RulerSnapReceiptTest {
    private val size = ImageSize(716, 956)
    private val identity = ImageTransform()

    // 8 dp at the 0.5 dp per pixel the frames show the image at
    private val tolerance = 16f
    private val paperTolerance = tolerance / SCALE

    private val bars = listOf(88.5f to 140f, 110.5f to 172f, 132.5f to 128f)
    private val alongFeatures = listOf(16f) + bars.map { it.second }
    private val acrossFeatures = bars.map { it.first }

    // Every bar's start and end as paper (along, across)
    private val features = bars.flatMap { (y, end) -> listOf(Point(16f, y), Point(end, y)) }
    private val document =
        Document(
            size,
            layers =
                bars.mapIndexed { i, (y, end) ->
                    testLayer(
                        i + 1L,
                        LayerShape.Stroke(listOf(paper(16f, y), paper(end, y)), 34f, TipShape.Square, EndCaps.Flat),
                    )
                },
        )
    private val targets = snapTargets(document, exclude = null)

    private fun nearest(
        value: Float,
        features: List<Float>,
    ): Float = features.minOf { abs(it - value) }

    // Ends within a hair of the reach, or halfway between two features, can go either way through float rounding
    private fun borderline(
        value: Float,
        features: List<Float>,
    ): Boolean {
        val distances = features.map { abs(it - value) }.sorted()
        return distances.any { abs(it - paperTolerance) < 0.05f } || distances[1] - distances[0] < 0.05f
    }

    // Of the ends within reach along the ruler, the one nearest the new bar's line across it
    private fun expectedEnd(
        x: Float,
        row: Float,
    ): Float? =
        features
            .filter { abs(it.x - x) <= paperTolerance }
            .minWithOrNull(compareBy<Point> { abs(it.y - row) }.thenBy { abs(it.x - x) })
            ?.x

    @Test
    fun aBarEndSnapsOnlyNearABarEndAlongTheRuler() {
        var snapped = 0
        var expected = 0
        var checked = 0
        for (row in listOf(160f, 168.5f, 190f, 230f, 270f)) {
            val start = paper(40f, row)
            var x = 44f
            while (x <= 240f) {
                if (!borderline(x, alongFeatures)) {
                    checked++
                    val want = expectedEnd(x, row)
                    val near = want != null
                    val result = rulerStroke(listOf(start, paper(x, row + 7f)), 30f, size, identity, targets, tolerance)
                    val end = toPaper(result.points.last())
                    assertEquals(near, result.snapped, "end at paper $x, $row")
                    assertClose(row, end.y, tolerance = 1e-2f, message = "end at paper $x, $row stays on the line")
                    if (want != null) {
                        expected++
                        assertClose(want, end.x, tolerance = 1e-2f, message = "end at paper $x, $row")
                    }
                    if (result.snapped) snapped++
                }
                x += 0.5f
            }
        }
        assertEquals(expected, snapped)
        // Three bar ends 8 paper units either side cover a quarter of the 196 unit sweep.
        assertTrue(snapped < checked / 4, "$snapped of $checked ends snapped")
    }

    @Test
    fun aBarStartSnapsOnlyNearABarEndAlongOrAcrossTheRuler() {
        var snapped = 0
        var checked = 0
        var x = -20f
        while (x <= 240f) {
            var y = 0f
            while (y <= 290f) {
                if (!borderline(x, alongFeatures) && !borderline(y, acrossFeatures)) {
                    checked++
                    val nearAlong = nearest(x, alongFeatures) <= paperTolerance
                    val nearAcross = nearest(y, acrossFeatures) <= paperTolerance
                    val result = rulerStroke(listOf(paper(x, y)), 30f, size, identity, targets, tolerance)
                    val start = toPaper(result.points.single())
                    assertEquals(nearAlong || nearAcross, result.snapped, "start at paper $x, $y")
                    assertTrue(result.guides.isEmpty(), "start at paper $x, $y draws no guide")
                    val wantX = if (nearAlong) alongFeatures.minBy { abs(it - x) } else x
                    val wantY = if (nearAcross) acrossFeatures.minBy { abs(it - y) } else y
                    assertClose(Point(wantX, wantY), start, tolerance = 1e-2f, message = "start at paper $x, $y")
                    if (result.snapped) snapped++
                }
                y += 2f
            }
            x += 2f
        }
        assertTrue(snapped < checked / 2, "$snapped of $checked starts snapped")
    }

    @Test
    fun frame18TheEndMeetsTheBarAboveWithAGuideTiltedWithThePaper() {
        // Frame 18's finger at 135 is 7 units from the bar above's end at 128 and 5 from bar 1's end at 140, two rows up
        val result = rulerStroke(listOf(paper(16f, 168.5f), paper(135f, 192.5f)), 30f, size, identity, targets, tolerance)
        assertTrue(result.snapped)
        assertClose(Point(16f, 168.5f), toPaper(result.points[0]), tolerance = 1e-2f)
        assertClose(Point(128f, 168.5f), toPaper(result.points[1]), tolerance = 1e-2f)
        // One guide, as the frame draws: the start in the column of bar starts snaps without one
        val guide = result.guides.single()
        assertClose(Point(128f, 132.5f), toPaper(guide.start), tolerance = 1e-2f)
        assertClose(Point(128f, 168.5f), toPaper(guide.end), tolerance = 1e-2f)
        val again = rulerStroke(result.points, 30f, size, identity, targets, tolerance)
        assertClose(result.points[1], again.points[1], tolerance = 1e-2f)
    }

    @Test
    fun frame7TheEndClearOfEveryBarEndDoesNotSnap() {
        val result = rulerStroke(listOf(paper(16f, 168.5f), paper(104f, 198.5f)), 30f, size, identity, targets, tolerance)
        assertClose(Point(104f, 168.5f), toPaper(result.points[1]), tolerance = 1e-2f)
        assertTrue(result.guides.isEmpty())
    }

    private fun paper(
        x: Float,
        y: Float,
    ): Point {
        val dx = x - PAPER_WIDTH / 2
        val dy = y - PAPER_HEIGHT / 2
        val rx = dx * COS + dy * SIN
        val ry = -dx * SIN + dy * COS
        return Point(((PAPER_CENTRE_X + rx) * SCALE).toFloat(), ((PAPER_CENTRE_Y + ry) * SCALE).toFloat())
    }

    private fun toPaper(point: Point): Point {
        val rx = point.x / SCALE - PAPER_CENTRE_X
        val ry = point.y / SCALE - PAPER_CENTRE_Y
        return Point((rx * COS - ry * SIN + PAPER_WIDTH / 2).toFloat(), (rx * SIN + ry * COS + PAPER_HEIGHT / 2).toFloat())
    }

    private companion object {
        const val SCALE = 2f
        const val PAPER_WIDTH = 220f
        const val PAPER_HEIGHT = 290f
        const val PAPER_CENTRE_X = 69.0 + PAPER_WIDTH / 2
        const val PAPER_CENTRE_Y = 87.0 + PAPER_HEIGHT / 2
        val COS = cos(30.0 * PI / 180.0)
        val SIN = sin(30.0 * PI / 180.0)
    }
}
