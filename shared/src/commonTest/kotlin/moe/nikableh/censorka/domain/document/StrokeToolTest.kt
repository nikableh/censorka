package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class StrokeToolTest {
    private val document = Document(ImageSize(400, 300))
    private val flat = Brush(caps = EndCaps.Flat)
    private val style = RedactionStyle.Solid()

    private fun Document.path(
        tool: StrokeTool,
        vararg points: Point,
    ): StrokePath {
        val drawn = assertNotNull(drawStroke(points.toList(), tool, CurrentLayer.Pending()))
        return (
            drawn.document.layers
                .last()
                .shape as LayerShape.Stroke
        ).paths.last()
    }

    @Test
    fun aFreehandSquareStaysUprightInTheImage() {
        val tool = StrokeTool(flat, style)
        assertEquals(0f, tool.stampDegrees(document))
        assertEquals(0f, document.path(tool, Point(200f, 150f)).stampDegrees)
    }

    @Test
    fun aTapOnTheRulerLeavesASquareAlongIt() {
        val tool = StrokeTool(flat, style, StrokeTool.Ruler(30f))
        // Ruler angles count counterclockwise and stamps clockwise
        assertEquals(-30f, tool.stampDegrees(document), 1e-3f)
        assertEquals(-30f, document.path(tool, Point(200f, 150f)).stampDegrees, 1e-3f)
        assertEquals(0f, document.path(tool, Point(200f, 150f), Point(300f, 150f)).stampDegrees)
    }

    @Test
    fun theSquareFollowsTheRulerOnATurnedImage() {
        val turned = document.copy(transform = ImageTransform(quarterTurns = 1))
        val degrees = StrokeTool(flat, style, StrokeTool.Ruler(30f)).stampDegrees(turned)
        // A quarter turn more or less is the same square
        assertEquals(0f, abs(degrees - 60f) % 90f, 1e-3f)
    }
}
