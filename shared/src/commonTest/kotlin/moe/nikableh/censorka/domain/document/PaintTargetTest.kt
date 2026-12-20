package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PaintTargetTest {
    private val path = listOf(Point(10f, 10f), Point(200f, 10f))
    private val style = RedactionStyle.Solid()
    private val opened = Document(ImageSize(400, 300)).addLayer(LayerShape.Stroke.single(path, 24f, EndCaps.Round).withStyle(style))
    private val document = opened.first
    private val open = opened.second.id

    private fun Document.target(
        style: RedactionStyle = this@PaintTargetTest.style,
        ruler: Boolean = false,
        layer: LayerId? = open,
    ) = paintTarget(layer, style, ruler)

    @Test
    fun theOpenStrokeTakesTheNextStroke() {
        assertEquals(PaintTarget.Join(document.layers.single()), document.target())
    }

    @Test
    fun nothingOpenStartsTheNextNumber() {
        assertEquals(PaintTarget.Start(2), document.target(layer = null))
    }

    @Test
    fun aStyleChangeStartsANewLayer() {
        assertIs<PaintTarget.Start>(document.target(style = RedactionStyle.Blur(0.5f)))
    }

    @Test
    fun theRulerAlwaysStartsItsOwnLayer() {
        assertIs<PaintTarget.Start>(document.target(ruler = true))
    }

    @Test
    fun aHiddenLockedOrDeletedLayerTakesNoStroke() {
        assertIs<PaintTarget.Start>(document.updateLayer(open) { it.copy(hidden = true) }.target())
        assertIs<PaintTarget.Start>(document.updateLayer(open) { it.copy(locked = true) }.target())
        assertIs<PaintTarget.Start>(document.removeLayers(setOf(open)).target())
    }

    @Test
    fun layersAboveTheOpenLayerLeaveItOpen() {
        val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(50f, 50f), 10f, 10f))))
        val covered = document.addLayer(region.withStyle(style)).first
        assertEquals(PaintTarget.Join(covered.layer(open)!!), covered.target())
    }

    @Test
    fun aBarIsNeverJoined() {
        val (withBar, bar) =
            Document(
                ImageSize(400, 300),
            ).addLayer(LayerShape.Stroke.single(path, 24f, EndCaps.Round, ruler = true).withStyle(style))
        assertIs<PaintTarget.Start>(withBar.target(layer = bar.id))
    }

    @Test
    fun addPathPutsThePathLastAndLeavesOtherLayers() {
        val (both, region) =
            document.addLayer(
                LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(0f, 0f), 5f, 5f)))).withStyle(style),
            )
        val next = StrokePath(listOf(Point(10f, 50f), Point(200f, 50f)), 12f, EndCaps.Flat)
        val added = both.addPath(open, next).addPath(region.id, next)
        assertEquals(listOf(StrokePath(path, 24f, EndCaps.Round), next), (added.layer(open)!!.shape as LayerShape.Stroke).paths)
        assertEquals(region, added.layer(region.id))
    }
}
