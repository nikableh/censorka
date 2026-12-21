package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.eraser
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.region
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.stroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An erase goes into the current stroke layer as a path of its own, and only where that layer still shows something. */
class EraseTest {
    private val line = stroke(Point(50f, 100f), Point(350f, 100f), width = 20f)
    private val opened = Document(ImageSize(400, 300)).addLayer(line)
    private val document = opened.first
    private val layer = opened.second.id
    private val current = CurrentLayer.Existing(layer)
    private val across = eraser(Point(200f, 60f), Point(200f, 140f), width = 30f)

    private fun Document.shape() = layer(layer)!!.shape as LayerShape.Stroke

    @Test
    fun anEraseIsAPathInTheCurrentLayer() {
        val covered = document.addLayer(line).first
        val drawn = assertNotNull(covered.erase(across, current))
        assertEquals(line.paths + across, drawn.document.shape().paths)
        assertEquals(covered.layers.last(), drawn.document.layers.last())
        assertTrue(drawn.joined)
        assertFalse(drawn.document.shape().isHit(Point(200f, 100f), 0f))
        assertTrue(drawn.document.shape().isHit(Point(120f, 100f), 0f))
    }

    @Test
    fun aStrokeAfterAnEraseCoversTheSpotAgain() {
        val erased = document.erase(across, current)!!.document
        val again = erased.draw(line, current)!!.document
        assertTrue(again.shape().isHit(Point(200f, 100f), 0f))
        assertFalse(
            again
                .erase(across, current)!!
                .document
                .shape()
                .isHit(Point(200f, 100f), 0f),
        )
    }

    @Test
    fun anEraseThatTouchesNothingIsNoErase() {
        assertNull(document.erase(eraser(Point(50f, 200f), Point(350f, 200f), width = 30f), current))
        // The box of the layer reaches there, its strokes do not
        val corner = document.addPath(layer, StrokePath(listOf(Point(50f, 250f)), 20f, EndCaps.Round))
        assertNull(corner.erase(eraser(Point(300f, 200f), width = 30f), current))
        val erased = document.erase(across, current)!!.document
        assertNull(erased.erase(eraser(Point(200f, 90f), Point(200f, 110f), width = 20f), current))
    }

    @Test
    fun anEraseOutsideTheShownImageIsNoErase() {
        val cropped = document.copy(transform = ImageTransform(crop = Rect(0f, 0f, 150f, 300f)))
        assertNull(cropped.erase(across, current))
        assertNotNull(cropped.erase(eraser(Point(100f, 100f), width = 30f), current))
    }

    @Test
    fun aLayerThatCannotBeErasedFromSaysWhy() {
        val (withRegion, region) = document.addLayer(region(CombineOp.Add to rectangle(10f, 10f, 90f, 90f)))
        val (withBar, bar) = withRegion.addLayer(line.copy(ruler = true))

        fun refusal(
            document: Document,
            current: CurrentLayer,
        ): UnavailableReason? {
            assertNull(document.erase(across, current))
            return document.eraseRefusal(current)
        }
        assertEquals(UnavailableReason.OnlyStrokesErase, refusal(withBar, CurrentLayer.Existing(region.id)))
        assertEquals(UnavailableReason.OnlyStrokesErase, refusal(withBar, CurrentLayer.Existing(bar.id)))
        assertEquals(UnavailableReason.LayerHidden, refusal(document.updateLayer(layer) { it.copy(hidden = true) }, current))
        assertEquals(UnavailableReason.LayerLocked, refusal(document.updateLayer(layer) { it.copy(locked = true) }, current))
        assertNull(document.eraseRefusal(current))
    }

    @Test
    fun aPendingLayerTakesAnEraseThatChangesNothing() {
        val pending = CurrentLayer.Pending(below = layer)
        assertNull(document.eraseRefusal(pending))
        assertNull(document.erase(across, pending))
    }

    @Test
    fun aLayerErasedWholeStaysAndTakesStrokesAndErases() {
        val empty = document.erase(eraser(Point(20f, 100f), Point(380f, 100f), width = 60f), current)!!.document
        assertNull(empty.eraseRefusal(current))
        assertNull(empty.erase(across, current))
        assertEquals(PaintTarget.Join(empty.layer(layer)!!), empty.paintTarget(current))
        // Still to be found where it was
        assertEquals(
            document.shape().shownBounds(document.imageSize, document.transform),
            empty.shape().shownBounds(document.imageSize, document.transform),
        )
        val again = empty.draw(line, current)!!.document
        assertNotNull(again.erase(across, current))
    }

    @Test
    fun theEraserFollowsTheRuler() {
        val tool = StrokeTool(Brush(sizePercent = 10f, caps = EndCaps.Flat), style = null, StrokeTool.Ruler(0f))
        val drawn = assertNotNull(document.drawStroke(listOf(Point(100f, 100f), Point(180f, 104f), Point(260f, 100f)), tool, current))
        assertEquals(listOf(layer), drawn.document.layers.map { it.id })
        val erased = drawn.document.shape()
        assertFalse(erased.ruler)
        // Flat ends stop where a bar's would
        for (x in listOf(98f, 262f)) assertTrue(erased.isHit(Point(x, 100f), 0f), "at $x")
        for (x in listOf(102f, 180f, 258f)) assertFalse(erased.isHit(Point(x, 100f), 0f), "at $x")
    }

    @Test
    fun anEraseReachesEveryStyleBelowItAndBreaksNoRun() {
        val blur = RedactionStyle.Blur(0.5f)
        val solid = RedactionStyle.Solid()
        val first = StrokePath(listOf(Point(50f, 100f), Point(350f, 100f)), 20f, EndCaps.Round, blur)
        val far = first.copy(points = listOf(Point(50f, 250f), Point(60f, 250f)))
        val top = first.copy(style = solid)
        val shape = LayerShape.Stroke(listOf(first, across, far, top, across))
        val runs = shape.styleRuns()
        assertEquals(
            listOf(blur to LayerShape.Stroke(listOf(first, across, far, across)), solid to LayerShape.Stroke(listOf(top, across))),
            runs,
        )
        assertEquals(listOf(blur, solid), shape.styles)
        assertEquals(LayerShape.Stroke(listOf(first, far, top)), shape.withoutErases())
    }

    @Test
    fun aStrokeLayerStartsWithAStroke() {
        assertFailsWith<IllegalArgumentException> { LayerShape.Stroke(listOf(across) + line.paths) }
        assertEquals(20f, line.copy(paths = line.paths + across).widest)
    }
}
