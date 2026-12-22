package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.assertClose
import moe.nikableh.censorka.domain.geometry.corners
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.domain.geometry.stroke
import moe.nikableh.censorka.domain.geometry.sweep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StrokeToolTest {
    private val size = ImageSize(800, 600)

    private fun tool(
        degrees: Float,
        place: RulerPlace,
        caps: EndCaps = EndCaps.Flat,
        style: RedactionStyle? = RedactionStyle.Solid(),
    ) = StrokeTool(Brush(sizePercent = 5f, caps = caps), style, StrokeTool.Ruler(degrees, place))

    /**
     * A finger over the band, seen from the ruler. The paint is one rectangle that touches the edge
     * and is as wide as the brush, whatever the image's flips and turns and the ruler's angle.
     */
    @Test
    fun aRunAlongTheEdgeIsACleanRectangleThatTouchesIt() {
        val transforms =
            listOf(
                ImageTransform(),
                ImageTransform(flipHorizontal = true),
                ImageTransform(flipVertical = true),
                ImageTransform(quarterTurns = 1),
                ImageTransform(quarterTurns = 3, flipHorizontal = true),
                ImageTransform(quarterTurns = 2, straightenDegrees = 7f),
            )
        for (transform in transforms) {
            for (degrees in listOf(0f, 15f, 45f, 90f, 200f, 312.5f)) {
                val centre = Point(300f, 300f)

                fun source(
                    along: Float,
                    above: Float,
                ) = outputToSource(centre + local(along, above, degrees), size, transform)
                val place = RulerPlace(outputToSource(centre, size, transform), halfHeight = 40f)
                val finger = listOf(source(-60f, 20f), source(0f, 5f), source(30f, -70f), source(70f, 38f))
                for (caps in EndCaps.entries) {
                    val path = Document(size, transform).strokePath(finger, tool(degrees, place, caps))
                    assertEquals(30f, path.width)
                    val drawn = path.points.map { sourceToOutput(it, size, transform) - centre }
                    val across = local(0f, 1f, degrees)
                    for (point in drawn) assertClose(55f, point.x * across.x + point.y * across.y, 0.05f, "$caps $degrees $transform")
                    if (caps == EndCaps.Round) continue
                    val along = local(1f, 0f, degrees)
                    val corners = path.sweep().flatMap { it.corners() }.map { sourceToOutput(it, size, transform) - centre }
                    val seen = corners.map { Point(it.x * along.x + it.y * along.y, it.x * across.x + it.y * across.y) }
                    assertClose(Rect(-75f, 40f, 85f, 70f), Rect.of(seen), 0.1f)
                }
            }
        }
    }

    @Test
    fun aBrushStrokeAlongTheRulerJoinsTheCurrentLayer() {
        val (document, layer) = Document(size).addLayer(stroke(Point(50f, 50f), Point(90f, 50f)))
        val place = RulerPlace(Point(400f, 300f), halfHeight = 40f)
        val points = listOf(Point(100f, 100f), Point(100f, 300f), Point(200f, 300f))
        val drawn = assertNotNull(document.drawStroke(points, tool(0f, place), CurrentLayer.Existing(layer.id)))
        assertTrue(drawn.joined)
        val paths = (drawn.layer.shape as LayerShape.Stroke).paths
        assertEquals(listOf(Point(100f, 100f), Point(100f, 245f), Point(100f, 245f), Point(200f, 245f)), paths.last().points)
    }

    @Test
    fun theEraserStopsAtTheRulerToo() {
        val (document, layer) = Document(size).addLayer(stroke(Point(100f, 250f), Point(500f, 250f), width = 100f))
        val place = RulerPlace(Point(400f, 300f), halfHeight = 40f)
        val erase = tool(0f, place, style = null)
        val drawn = assertNotNull(document.drawStroke(listOf(Point(200f, 290f), Point(400f, 310f)), erase, CurrentLayer.Existing(layer.id)))
        val left = drawn.document.layer(layer.id)!!.shape as LayerShape.Stroke
        assertFalse(left.isHit(Point(300f, 258f), 0f))
        assertTrue(left.isHit(Point(300f, 262f), 0f))
        assertTrue(left.isHit(Point(300f, 228f), 0f))
    }

    /** [along] the ruler and [above] it on screen, at [degrees] counterclockwise, as an offset with y down. */
    private fun local(
        along: Float,
        above: Float,
        degrees: Float,
    ): Point {
        val radians = degrees * PI / 180
        val c = cos(radians).toFloat()
        val s = sin(radians).toFloat()
        return Point(along * c - above * s, -along * s - above * c)
    }
}
