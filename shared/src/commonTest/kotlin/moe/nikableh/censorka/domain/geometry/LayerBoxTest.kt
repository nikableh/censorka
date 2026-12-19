package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayerBoxTest {
    private val size = ImageSize(1000, 800)

    @Test
    fun theShownBoxIsInOutputPixelsFromTheCropCorner() {
        val bar = stroke(Point(100f, 100f), Point(300f, 100f), width = 20f)
        assertClose(Rect(90f, 90f, 310f, 110f), bar.shownBounds(size, ImageTransform())!!)
        val cropped = ImageTransform(crop = Rect(50f, 50f, 600f, 600f))
        assertClose(Rect(40f, 40f, 260f, 60f), bar.shownBounds(size, cropped)!!)
        // A clockwise quarter turn puts source y = 100 at output x = 800 - 100
        assertClose(Rect(690f, 90f, 710f, 310f), bar.shownBounds(size, ImageTransform(quarterTurns = 1))!!)
    }

    @Test
    fun aBarsFlatCapsEndTheShownBoxAtItsEnds() {
        val bar = bar(Point(100f, 100f), Point(300f, 100f), width = 20f).copy(caps = EndCaps.Flat)
        assertClose(Rect(100f, 90f, 300f, 110f), bar.shownBounds(size, ImageTransform())!!)
        assertClose(Rect(690f, 100f, 710f, 300f), bar.shownBounds(size, ImageTransform(quarterTurns = 1))!!)
        // One 2 px Grow adds 2 at each end and each side
        assertClose(Rect(98f, 88f, 302f, 112f), bar.grown(2f).shownBounds(size, ImageTransform())!!)
        // A 3-4-5 slope puts each corner 8 across and 6 along from its end
        val tilted = bar.copy(paths = listOf(listOf(Point(100f, 100f), Point(400f, 500f))))
        assertClose(Rect(92f, 94f, 408f, 506f), tilted.shownBounds(size, ImageTransform())!!)
        val dot = bar.copy(paths = listOf(listOf(Point(100f, 100f))))
        assertClose(Rect(90f, 90f, 110f, 110f), dot.shownBounds(size, ImageTransform())!!)
        // A round join reaches past the corner it turns, a flat end does not
        val bent = bar.copy(paths = listOf(listOf(Point(100f, 100f), Point(200f, 200f), Point(100f, 300f))))
        assertClose(Rect(92.929f, 92.929f, 210f, 307.071f), bent.shownBounds(size, ImageTransform())!!)
    }

    @Test
    fun aFreehandStrokesFlatCapsEndTheShownBoxWithWholeSquares() {
        val tilted = stroke(Point(100f, 100f), Point(400f, 500f), width = 20f).copy(caps = EndCaps.Flat)
        assertClose(Rect(90f, 90f, 410f, 510f), tilted.shownBounds(size, ImageTransform())!!)
        // A quarter turn keeps the square upright, and source y = 90 lands at output x = 800 - 90
        assertClose(Rect(290f, 90f, 710f, 410f), tilted.shownBounds(size, ImageTransform(quarterTurns = 1))!!)
        // Straighten tilts the square with the image, so its corners reach further out than its side
        val straight = stroke(Point(100f, 100f), Point(300f, 100f), width = 20f).copy(caps = EndCaps.Flat)
        val box = straight.shownBounds(size, ImageTransform(straightenDegrees = 10f))!!
        val corners = listOf(Point(90f, 90f), Point(310f, 90f), Point(310f, 110f), Point(90f, 110f))
        assertClose(Rect.of(corners.map { sourceToOutput(it, size, ImageTransform(straightenDegrees = 10f)) }), box)
    }

    @Test
    fun aRegionsShownBoxCoversItsAddPartsOnly() {
        val shape = region(add(rectangle(100f, 100f, 200f, 150f)), subtract(rectangle(0f, 0f, 500f, 500f)))
        assertClose(Rect(100f, 100f, 200f, 150f), shape.shownBounds(size, ImageTransform())!!)
        val ellipse = region(add(RegionPrimitive.Ellipse(Point(500f, 400f), 200f, 100f)))
        assertClose(Rect(400f, 350f, 600f, 450f), ellipse.shownBounds(size, ImageTransform())!!, 0.5f)
    }

    @Test
    fun aShownMoveMapsThroughTurnsAndFlips() {
        assertClose(Point(-1f, 0f), shownDeltaToSource(Point(-1f, 0f), size, ImageTransform()))
        // Left on a clockwise turned image is up on the source
        assertClose(Point(0f, 1f), shownDeltaToSource(Point(-1f, 0f), size, ImageTransform(quarterTurns = 1)))
        assertClose(Point(1f, 0f), shownDeltaToSource(Point(-1f, 0f), size, ImageTransform(flipHorizontal = true)))
        val crop = ImageTransform(crop = Rect(100f, 100f, 300f, 300f))
        assertClose(Point(0f, 10f), shownDeltaToSource(Point(0f, 10f), size, crop))
    }

    @Test
    fun aTranslationIsFoundWithinTheSlackAndAnythingElseIsNot() {
        val shape =
            region(
                add(rectangle(100f, 100f, 200f, 150f)),
                subtract(RegionPrimitive.Lasso(listOf(Point(110f, 110f), Point(120f, 110f), Point(115f, 120f)))),
            )
        val moved = shape.translated(Point(12.5f, -3f))
        assertClose(Point(12.5f, -3f), shape.translationTo(moved)!!)
        assertNull(shape.translationTo(shape.grown(2f)))
        val bar = stroke(Point(0f, 0f), Point(10f, 0f))
        assertClose(Point(5f, 5f), bar.translationTo(bar.translated(Point(5f, 5f)))!!)
        assertNull(bar.translationTo(bar.copy(width = 11f)))
        assertNull(bar.translationTo(shape))
    }

    @Test
    fun aPrimitiveNeedsAreaAndFiniteNumbers() {
        assertTrue(rectangle(0f, 0f, 1f, 1f).hasArea())
        assertFalse(rectangle(0f, 0f, 0.5f, 10f).hasArea())
        assertFalse(RegionPrimitive.Ellipse(Point(Float.NaN, 0f), 10f, 10f).hasArea())
        assertFalse(RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(10f, 10f), Point(0f, 0f))).hasArea())
        assertFalse(RegionPrimitive.Polygon(listOf(Point(0f, 0f), Point(10f, 0f), Point(20f, 0f))).hasArea())
        assertTrue(RegionPrimitive.Polygon(listOf(Point(0f, 0f), Point(10f, 0f), Point(5f, 8f))).hasArea())
    }

    @Test
    fun aRegionStartsWithAnAddPart() {
        val square = rectangle(0f, 0f, 10f, 10f)
        assertTrue(listOf(RegionPart(CombineOp.Add, square), RegionPart(CombineOp.Subtract, square)).isValidRegion())
        assertFalse(listOf(RegionPart(CombineOp.Subtract, square)).isValidRegion())
        assertFalse(emptyList<RegionPart>().isValidRegion())
    }
}
