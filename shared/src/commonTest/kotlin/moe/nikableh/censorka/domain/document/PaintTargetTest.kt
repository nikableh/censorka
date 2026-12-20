package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.test.Test
import kotlin.test.assertEquals

class PaintTargetTest {
    private val path = listOf(Point(10f, 10f), Point(200f, 10f))
    private val style = RedactionStyle.Solid()
    private val opened = Document(ImageSize(400, 300)).addLayer(LayerShape.Stroke.single(path, 24f, EndCaps.Round).withStyle(style))
    private val document = opened.first
    private val stroke = opened.second.id
    private val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(50f, 50f), 10f, 10f))))

    @Test
    fun aStrokeLayerTakesTheStrokeWhateverStylesItsPathsHave() {
        val mixed = document.addPath(stroke, StrokePath(path, 12f, EndCaps.Flat, RedactionStyle.Blur(0.5f)))
        assertEquals(PaintTarget.Join(mixed.layer(stroke)!!), mixed.paintTarget(CurrentLayer.Existing(stroke)))
    }

    @Test
    fun anEmptyLayerStartsOneAboveItsPlace() {
        assertEquals(PaintTarget.Start(stroke), document.paintTarget(CurrentLayer.Pending(below = stroke)))
        assertEquals(PaintTarget.Start(null), document.paintTarget(CurrentLayer.Pending()))
    }

    @Test
    fun aRegionOrABarIsRefused() {
        val (withRegion, regionLayer) = document.addLayer(region)
        val (withBar, bar) = withRegion.addLayer(LayerShape.Stroke.single(path, 24f, EndCaps.Round, ruler = true))
        val refused = PaintTarget.Refused(UnavailableReason.LayerIsNotAStroke)
        assertEquals(refused, withBar.paintTarget(CurrentLayer.Existing(regionLayer.id)))
        assertEquals(refused, withBar.paintTarget(CurrentLayer.Existing(bar.id)))
    }

    @Test
    fun aHiddenOrLockedLayerIsRefusedWithItsReason() {
        val current = CurrentLayer.Existing(stroke)
        assertEquals(
            PaintTarget.Refused(UnavailableReason.LayerHidden),
            document.updateLayer(stroke) { it.copy(hidden = true) }.paintTarget(current),
        )
        assertEquals(
            PaintTarget.Refused(UnavailableReason.LayerLocked),
            document.updateLayer(stroke) { it.copy(locked = true) }.paintTarget(current),
        )
    }

    @Test
    fun aLayerTheDocumentLostIsAnEmptyLayerOnTop() {
        val gone = document.removeLayers(setOf(stroke))
        assertEquals(CurrentLayer.Pending(), gone.resolve(CurrentLayer.Existing(stroke)))
        assertEquals(CurrentLayer.Pending(), gone.resolve(CurrentLayer.Pending(below = stroke)))
        assertEquals(PaintTarget.Start(null), gone.paintTarget(CurrentLayer.Existing(stroke)))
        assertEquals(CurrentLayer.Existing(stroke), document.resolve(CurrentLayer.Existing(stroke)))
    }

    @Test
    fun newLayersGoAboveTheCurrentLayerOrWhereTheEmptyOneSits() {
        assertEquals(stroke, document.anchor(CurrentLayer.Existing(stroke)))
        assertEquals(stroke, document.anchor(CurrentLayer.Pending(below = stroke)))
        assertEquals(null, document.anchor(CurrentLayer.Pending()))
        assertEquals(null, document.removeLayers(setOf(stroke)).anchor(CurrentLayer.Existing(stroke)))
    }

    @Test
    fun addPathPutsThePathLastAndLeavesOtherLayers() {
        val (both, regionLayer) = document.addLayer(region.withStyle(style))
        val next = StrokePath(listOf(Point(10f, 50f), Point(200f, 50f)), 12f, EndCaps.Flat)
        val added = both.addPath(stroke, next).addPath(regionLayer.id, next)
        assertEquals(listOf(StrokePath(path, 24f, EndCaps.Round), next), (added.layer(stroke)!!.shape as LayerShape.Stroke).paths)
        assertEquals(regionLayer, added.layer(regionLayer.id))
    }
}
