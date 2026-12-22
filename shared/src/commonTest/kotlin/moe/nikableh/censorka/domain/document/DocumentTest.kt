package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DocumentTest {
    private val stroke = LayerShape.Stroke.single(listOf(Point(0f, 0f), Point(10f, 10f)), 8f, EndCaps.Round)
    private val bar = LayerShape.Stroke.single(listOf(Point(0f, 0f), Point(10f, 10f)), 8f, EndCaps.Flat, ruler = true)
    private val region =
        LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(5f, 5f), 4f, 4f))))
    private val solid = RedactionStyle.Solid()
    private val empty = Document(ImageSize(100, 80))

    private fun Document.add(shape: LayerShape): Document = addLayer(shape).first

    private fun Document.ids(): List<LayerId> = layers.map { it.id }

    @Test
    fun addLayerPutsTheLayerOnTop() {
        val document = empty.add(stroke).add(region)
        assertEquals(listOf(LayerKind.Stroke, LayerKind.Region), document.layers.map { it.kind })
    }

    @Test
    fun addLayerReturnsTheLayerItAdded() {
        val (document, layer) = empty.addLayer(stroke.withStyle(solid))
        assertEquals(layer, document.layers.single())
        assertEquals(layer, document.layer(layer.id))
    }

    @Test
    fun strokesBarsAndRegionsAreNumberedSeparately() {
        val document =
            empty
                .add(stroke)
                .add(bar)
                .add(region)
                .add(stroke)
                .add(bar)
                .add(region)
        assertEquals(
            listOf(
                LayerKind.Stroke to 1,
                LayerKind.Bar to 1,
                LayerKind.Region to 1,
                LayerKind.Stroke to 2,
                LayerKind.Bar to 2,
                LayerKind.Region to 2,
            ),
            document.layers.map { it.kind to it.number },
        )
    }

    @Test
    fun deletingStroke2LeavesStroke3() {
        val three = empty.add(stroke).add(stroke).add(stroke)
        val stroke2 = three.layers[1].id
        val document = three.removeLayers(setOf(stroke2))
        assertEquals(listOf(1, 3), document.layers.map { it.number })
    }

    @Test
    fun aNumberIsNotReusedAfterTheLayerHoldingItIsDeleted() {
        val two = empty.add(stroke).add(stroke)
        val document = two.removeLayers(setOf(two.layers[1].id)).add(stroke)
        assertEquals(listOf(1, 3), document.layers.map { it.number })
    }

    @Test
    fun undoOfAnAddPutsTheCountersBack() {
        val opened = empty.add(stroke)
        val (added, layer) = opened.addLayer(stroke.withStyle(solid))
        val history = History.start(opened).record(HistoryLabel.AddStroke(layer.ref), added).undo()
        assertEquals(opened, history.document)
        assertEquals(
            2,
            history.document
                .addLayer(stroke.withStyle(solid))
                .second.number,
        )
    }

    @Test
    fun idsAreUniqueAcrossAddsDeletesAndDuplicates() {
        var document = empty.add(stroke).add(region)
        document = document.removeLayers(setOf(document.layers[0].id))
        document = document.duplicate(document.layers[0].id)!!.first
        document = document.add(stroke)
        val allIds = document.ids()
        assertEquals(allIds.toSet().size, allIds.size)
        assertFalse(LayerId(1) in allIds)
    }

    @Test
    fun duplicateInsertsTheCopyJustAboveTheSource() {
        val document = empty.add(stroke).add(region).add(stroke)
        val source = document.layers[1]
        val (duplicated, copy) = document.duplicate(source.id)!!
        assertEquals(listOf(document.layers[0].id, source.id, copy.id, document.layers[2].id), duplicated.ids())
    }

    @Test
    fun duplicateTakesANewIdAndTheNextNumberOfItsKind() {
        val document = empty.add(region).add(bar).add(region)
        val (_, copy) = document.duplicate(document.layers[0].id)!!
        assertEquals(LayerId(4), copy.id)
        assertEquals(LayerRef(LayerKind.Region, 3, null), copy.ref)
        val (copied, bar2) = document.duplicate(document.layers[1].id)!!
        assertEquals(LayerRef(LayerKind.Bar, 2, null), bar2.ref)
        assertEquals(3, copied.nextBarNumber)
    }

    @Test
    fun duplicateKeepsShapeAndStyleButClearsTheName() {
        val blur = RedactionStyle.Blur(0.5f)
        val added = empty.addLayer(stroke.withStyle(blur)).first
        val source = added.layers.single().id
        val named = added.updateLayer(source) { it.copy(name = "Face", hidden = true) }
        val (_, copy) = named.duplicate(source)!!
        assertEquals(stroke.withStyle(blur), copy.shape)
        assertTrue(copy.hidden)
        assertNull(copy.name)
    }

    @Test
    fun duplicateOfAMissingLayerReturnsNull() {
        assertNull(empty.add(stroke).duplicate(LayerId(99)))
    }

    @Test
    fun moveLayerPutsTheLayerAtTheIndex() {
        val document = empty.add(stroke).add(stroke).add(stroke)
        val (a, b, c) = document.ids()
        assertEquals(listOf(b, a, c), document.moveLayer(a, 1).ids())
    }

    @Test
    fun moveLayerClampsAnIndexAboveTheTop() {
        val document = empty.add(stroke).add(stroke).add(stroke)
        val (a, b, c) = document.ids()
        assertEquals(listOf(b, c, a), document.moveLayer(a, 10).ids())
    }

    @Test
    fun moveLayerClampsANegativeIndex() {
        val document = empty.add(stroke).add(stroke).add(stroke)
        val (a, b, c) = document.ids()
        assertEquals(listOf(c, a, b), document.moveLayer(c, -3).ids())
    }

    @Test
    fun moveLayerOfAMissingLayerChangesNothing() {
        val document = empty.add(stroke).add(stroke)
        assertSame(document, document.moveLayer(LayerId(99), 0))
    }

    @Test
    fun removeLayersRemovesTheGivenLayersAndKeepsTheOrderOfTheRest() {
        val document =
            empty
                .add(stroke)
                .add(region)
                .add(stroke)
                .add(region)
        val (a, b, c, d) = document.ids()
        assertEquals(listOf(a, d), document.removeLayers(setOf(b, c)).ids())
    }

    @Test
    fun removeLayersKeepsTheCounters() {
        val document = empty.add(stroke).add(region)
        val removed = document.removeLayers(document.ids().toSet())
        assertEquals(document.copy(layers = emptyList()), removed)
    }

    @Test
    fun removeLayersIgnoresMissingIds() {
        val document = empty.add(stroke)
        assertEquals(document, document.removeLayers(setOf(LayerId(99))))
    }

    @Test
    fun updateLayerChangesOnlyTheGivenLayer() {
        val document = empty.add(stroke).add(stroke)
        val (a, b) = document.ids()
        val updated = document.updateLayer(b) { it.copy(locked = true) }
        assertFalse(updated.layer(a)!!.locked)
        assertTrue(updated.layer(b)!!.locked)
    }

    @Test
    fun aShapeInOneStyleKeepsOnlyThatStylesPaths() {
        val blur = RedactionStyle.Blur(0.4f)
        val mixed = LayerShape.Stroke(stroke.paths + (stroke.withStyle(blur) as LayerShape.Stroke).paths + stroke.paths)
        assertEquals(LayerShape.Stroke(stroke.paths + stroke.paths), mixed.inStyle(solid))
        assertEquals(stroke.withStyle(blur), mixed.inStyle(blur))
        assertNull(stroke.inStyle(blur))
        assertSame(region, region.inStyle(region.style))
        assertNull(region.inStyle(blur))
    }
}
