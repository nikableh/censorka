package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.add
import moe.nikableh.censorka.domain.geometry.bar
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.eraser
import moe.nikableh.censorka.domain.geometry.grown
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.isLeftUnder
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.region
import moe.nikableh.censorka.domain.geometry.rotated
import moe.nikableh.censorka.domain.geometry.rotationPivot
import moe.nikableh.censorka.domain.geometry.scaled
import moe.nikableh.censorka.domain.geometry.shownOutline
import moe.nikableh.censorka.domain.geometry.showsOnImage
import moe.nikableh.censorka.domain.geometry.stroke
import moe.nikableh.censorka.domain.geometry.strokeBox
import moe.nikableh.censorka.domain.geometry.subtract
import moe.nikableh.censorka.domain.geometry.then
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.geometry.translationTo
import moe.nikableh.censorka.domain.geometry.warpTo
import moe.nikableh.censorka.domain.geometry.withCaps
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MergeDownTest {
    private val size = ImageSize(400, 300)
    private val line = stroke(Point(40f, 60f), Point(160f, 60f), width = 20f)
    private val flatBar = bar(Point(40f, 200f), Point(160f, 200f), width = 30f).withCaps(EndCaps.Flat)
    private val holed = region(add(rectangle(200f, 40f, 320f, 140f)), subtract(rectangle(240f, 70f, 280f, 110f)))
    private val turned = region(add(RegionPrimitive.Rectangle(Point(260f, 220f), 100f, 40f, rotationDegrees = 30f)))
    private val ellipse = region(add(RegionPrimitive.Ellipse(Point(100f, 130f), 90f, 50f, rotationDegrees = 20f)))
    private val erased = line.then(eraser(Point(100f, 40f), Point(100f, 80f), width = 16f))

    private val every = listOf(line, flatBar, holed, turned, ellipse, erased)

    /** Every shape merged one after another, bottom first, as Merge down would leave them. */
    private val all = every.reduce { lower, upper -> lower.mergedWith(upper) } as LayerShape.Stroke

    private fun document(vararg shapes: LayerShape): Document =
        shapes.fold(Document(size)) { document, shape -> document.addLayer(shape).first }

    private fun eachPoint(check: (Point) -> Unit) {
        for (y in 0..300 step 3) for (x in 0..400 step 3) check(Point(x + 0.3f, y + 0.6f))
    }

    @Test
    fun theLowerLayerKeepsItsPlaceIdNameAndNumber() {
        val document = document(line, erased, holed).updateLayer(LayerId(2)) { it.copy(name = "Plate", previewOpacity = 0.4f) }
        val (merged, layer) = assertNotNull(document.mergeDown(LayerId(3)))

        assertEquals(listOf(LayerId(1), LayerId(2)), merged.layers.map { it.id })
        assertEquals(LayerRef(LayerKind.Stroke, 2, "Plate"), layer.ref)
        assertEquals(1f, layer.previewOpacity)
        assertEquals(document.nextStrokeNumber, merged.nextStrokeNumber)
        assertNull(document.mergeDown(LayerId(1)))
    }

    @Test
    fun aBarBelowTurnsIntoAStrokeLayerWithANumberOfItsOwn() {
        val document = document(flatBar, line)
        val (merged, layer) = assertNotNull(document.mergeDown(LayerId(2)))

        assertEquals(LayerRef(LayerKind.Bar, 1, null), document.layers.first().ref)
        assertEquals(LayerRef(LayerKind.Stroke, 2, null), layer.ref)
        assertEquals(3, merged.nextStrokeNumber)
        assertEquals(document.nextBarNumber, merged.nextBarNumber)
    }

    @Test
    fun anAreaBelowTurnsIntoAStrokeLayerWithANumberOfItsOwn() {
        val document = document(holed, line)
        val (merged, layer) = assertNotNull(document.mergeDown(LayerId(2)))

        assertEquals(LayerRef(LayerKind.Stroke, 2, null), layer.ref)
        assertEquals(3, merged.nextStrokeNumber)
        assertEquals(PaintTarget.Join(layer), merged.paintTarget(CurrentLayer.Existing(layer.id)))
    }

    @Test
    fun itSaysWhyItCannotMerge() {
        fun reason(
            current: CurrentLayer,
            change: (Document) -> Document = { it },
        ) = change(document(line, holed)).mergeRefusal(current)

        val top = CurrentLayer.Existing(LayerId(2))

        fun changed(
            id: Long,
            change: (Layer) -> Layer,
        ) = reason(top) { it.updateLayer(LayerId(id), change) }
        assertNull(reason(top))
        assertEquals(UnavailableReason.NoLayerBelow, reason(CurrentLayer.Existing(LayerId(1))))
        assertEquals(UnavailableReason.LayerStillEmpty, reason(CurrentLayer.Pending(LayerId(1))))
        assertEquals(UnavailableReason.LayerStillEmpty, Document(size).mergeRefusal(CurrentLayer.Pending()))
        assertEquals(UnavailableReason.LayerLocked, changed(2) { it.copy(locked = true) })
        assertEquals(UnavailableReason.LayerHidden, changed(2) { it.copy(hidden = true) })
        assertEquals(UnavailableReason.LayerBelowLocked, changed(1) { it.copy(locked = true) })
        assertEquals(UnavailableReason.LayerBelowHidden, changed(1) { it.copy(hidden = true) })
    }

    @Test
    fun aMergedLayerCoversWhatItsPartsDidAndNothingElse() {
        eachPoint { point ->
            for (slop in listOf(0f, 6f)) {
                assertEquals(every.any { it.isHit(point, slop) }, all.isHit(point, slop), "$point within $slop")
            }
        }
        assertEquals(every.mapNotNull { it.bounds() }.reduce(Rect::union), all.bounds())
        assertTrue(all.showsOnImage(size, ImageTransform()))
        assertFalse(all.translated(Point(2000f, 0f)).showsOnImage(size, ImageTransform()))
        assertEquals(6, all.strokeCount)
        assertTrue(all.holdsArea)
        assertFalse(line.mergedWith(flatBar).holdsArea)
        assertEquals(30f, line.mergedWith(flatBar).widest)
    }

    @Test
    fun anEraseInTheUpperLayerUncoversNothingOfTheLowerOne() {
        val under = region(add(rectangle(60f, 30f, 140f, 90f)))
        val merged = under.mergedWith(erased)
        assertFalse(erased.isHit(Point(100f, 60f), 0f))
        assertTrue(merged.isHit(Point(100f, 60f), 0f))
        assertFalse(erased.mergedWith(turned).isHit(Point(100f, 60f), 0f))
    }

    @Test
    fun theEraserTakesPartsOffEveryMergedPartAndNotOffLaterStrokes() {
        val document = document(all)
        val current = CurrentLayer.Existing(LayerId(1))
        val across = eraser(Point(100f, 20f), Point(100f, 290f), width = 24f)
        val erasedDocument = assertNotNull(document.erase(across, current)).document
        val shape = erasedDocument.layers.single().shape as LayerShape.Stroke
        for (y in listOf(60f, 130f, 200f)) {
            assertFalse(shape.isHit(Point(100f, y), 0f), "at $y")
            assertTrue(shape.isHit(Point(120f, y), 0f), "beside $y")
        }
        // Erased already, or never painted, so there is nothing to erase
        assertNull(erasedDocument.erase(across, current))
        assertNull(document.erase(eraser(Point(380f, 20f)), current))

        val painted = shape.then(line.paths.single())
        assertTrue(painted.isHit(Point(100f, 60f), 0f))
        assertFalse(painted.isHit(Point(100f, 200f), 0f))
        // Merged again, each part takes its erase along
        val again = painted.mergedWith(turned)
        eachPoint { assertEquals(painted.isHit(it, 0f) || turned.isHit(it, 0f), again.isHit(it, 0f), "$it") }
    }

    @Test
    fun aHoleFromSubtractIsNothingToErase() {
        val merged = line.mergedWith(holed)
        assertFalse(merged.isLeftUnder(eraser(Point(260f, 90f), width = 20f), shownOutline(size, ImageTransform())))
        assertTrue(merged.isLeftUnder(eraser(Point(238f, 90f), width = 20f), shownOutline(size, ImageTransform())))
    }

    @Test
    fun theBoxShrinksToWhatIsLeft() {
        val flat = line.mergedWith(flatBar)
        assertEquals(Rect(30f, 50f, 170f, 215f), flat.strokeBox { it })
        val cut = flat.then(eraser(Point(20f, 60f), Point(180f, 60f), width = 40f))
        assertBox(Rect(40f, 185f, 160f, 215f), assertNotNull(cut.strokeBox { it }))
        val ovalCut = ellipse.mergedWith(turned).then(eraser(Point(260f, 140f), Point(260f, 300f), width = 200f))
        assertBox(assertNotNull(ellipse.mergedWith(ellipse).strokeBox { it }), assertNotNull(ovalCut.strokeBox { it }))
    }

    private fun assertBox(
        expected: Rect,
        actual: Rect,
    ) {
        val off =
            listOf(expected.left - actual.left, expected.top - actual.top, expected.right - actual.right, expected.bottom - actual.bottom)
        assertTrue(off.all { abs(it) < 2f }, "$actual is not $expected")
    }

    @Test
    fun movingTurningAndResizingTakeEveryPartAlong() {
        val shape = all.then(eraser(Point(100f, 20f), Point(100f, 290f), width = 24f))
        val delta = Point(12f, -7f)
        val moved = shape.translated(delta)
        assertEquals(delta, shape.translationTo(moved))
        val pivot = assertNotNull(shape.rotationPivot())
        val turn = shape.rotated(pivot, 90f)
        assertNull(shape.translationTo(turn))
        val anchor = Point(40f, 40f)
        val doubled = shape.scaled(anchor, 2f)
        assertNull(shape.translationTo(doubled))
        eachPoint { point ->
            val hit = shape.isHit(point, 0f)
            assertEquals(hit, moved.isHit(point + delta, 0f), "moved $point")
            val offset = point - pivot
            assertEquals(hit, turn.isHit(pivot + Point(-offset.y, offset.x), 0f), "turned $point")
            assertEquals(hit, doubled.isHit(anchor + (point - anchor) * 2f, 0f), "doubled $point")
        }
        val warped = shape.warpTo(doubled).map(Point(100f, 100f))
        assertEquals(160f, warped.x, 0.1f)
        assertEquals(160f, warped.y, 0.1f)
        // The thinnest thing in it, the 20 px stroke's 16 px erase, stops a shrink
        assertEquals(1f, erased.mergedWith(flatBar).scaled(anchor, 0.001f).let { (it.merged[0].shape as LayerShape.Stroke).paths[1].width })
    }

    @Test
    fun growingUncoversNothingAndShrinkingCoversNothing() {
        for (shape in listOf(all, all.then(eraser(Point(100f, 20f), Point(100f, 290f), width = 24f), line.paths.single()))) {
            for (amount in listOf(4f, -4f)) {
                val after = shape.grown(amount)
                assertTrue(after != shape)
                val (small, large) = if (amount > 0) shape to after else after to shape
                eachPoint { assertTrue(!small.isHit(it, 0f) || large.isHit(it, 0f), "$amount at $it") }
            }
        }
    }

    @Test
    fun aDuplicateIsTheSameShape() {
        val (document, copy) = assertNotNull(document(all).duplicate(LayerId(1)))
        assertEquals(all, copy.shape)
        assertEquals(LayerRef(LayerKind.Stroke, 2, null), document.layers.last().ref)
    }
}
