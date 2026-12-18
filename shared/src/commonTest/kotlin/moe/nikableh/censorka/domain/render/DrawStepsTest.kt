package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.rectangle
import kotlin.test.Test
import kotlin.test.assertEquals

/** Grouping on an image wider than the grid, where one grid cell is 4 image pixels. */
class DrawStepsTest {
    private val size = ImageSize(2048, 256)

    @Test
    fun layersThatMeetGroupAndLayersCellsApartDoNot() {
        val steps =
            steps(
                box(100f, 300f) to RedactionStyle.Blur(),
                box(300f, 500f) to RedactionStyle.Blur(),
                box(540f, 700f) to RedactionStyle.Blur(),
                box(900f, 1100f) to RedactionStyle.Pixelate(),
                box(1101f, 1300f) to RedactionStyle.Pixelate(),
            )

        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4)), steps)
    }

    @Test
    fun aSolidOverTheLowerLayerKeepsTheBlursApart() {
        val steps =
            steps(
                box(100f, 300f) to RedactionStyle.Blur(),
                box(150f, 250f) to RedactionStyle.Solid(0),
                box(300f, 500f) to RedactionStyle.Blur(),
            )

        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), steps)
    }

    @Test
    fun aGroupDrawsAtItsTopMembersPlace() {
        val steps =
            steps(
                box(100f, 300f) to RedactionStyle.Blur(),
                box(1000f, 1100f) to RedactionStyle.Solid(0),
                box(300f, 500f) to RedactionStyle.Blur(),
            )

        assertEquals(listOf(listOf(1), listOf(0, 2)), steps)
    }

    @Test
    fun theNextCallRasterizesOnlyTheLayerThatChanged() {
        var made = 0
        val fake = FakeMaskRasterizer()
        val steps = DrawSteps { shape, scale, width, height -> fake.rasterize(shape, scale, width, height).also { made++ } }
        val layers =
            listOf(
                box(100f, 300f) to RedactionStyle.Blur(),
                box(300f, 500f) to RedactionStyle.Blur(),
                box(500f, 700f) to RedactionStyle.Blur(),
            )
        var document = layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape, style).first }
        steps.of(document.layers, size)
        val first = made

        steps.of(document.layers, size)
        assertEquals(first, made)
        document = document.updateLayer(document.layers.last().id) { it.copy(shape = box(500f, 710f)) }
        steps.of(document.layers, size)
        assertEquals(first + 1, made)
    }

    private fun box(
        left: Float,
        right: Float,
    ) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(left, 64f, right, 192f))))

    /** The steps as indexes of the layers given. */
    private fun steps(vararg layers: Pair<LayerShape, RedactionStyle>): List<List<Int>> {
        val document = layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape, style).first }
        val index = document.layers.withIndex().associate { (i, layer) -> layer.id to i }
        return DrawSteps(FakeMaskRasterizer()).of(document.layers, size).map { step -> step.map { index.getValue(it.id) } }
    }
}
