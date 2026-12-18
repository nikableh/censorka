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
class RedactionGroupsTest {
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

    private fun box(
        left: Float,
        right: Float,
    ) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(left, 64f, right, 192f))))

    /** The steps as indexes of the layers given. */
    private fun steps(vararg layers: Pair<LayerShape, RedactionStyle>): List<List<Int>> {
        val document = layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape, style).first }
        val index = document.layers.withIndex().associate { (i, layer) -> layer.id to i }
        return drawSteps(document.layers, size, FakeMaskRasterizer()).map { step -> step.map { index.getValue(it.id) } }
    }
}
