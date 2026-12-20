package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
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
    fun aBlurStrokeOfTwoWidthsBlursEachWidthAtItsOwnStrength() {
        val thin = StrokePath(listOf(Point(100f, 50f), Point(300f, 50f)), 8f, EndCaps.Round, RedactionStyle.Blur(0.5f))
        val wide = StrokePath(listOf(Point(1000f, 150f), Point(1300f, 150f)), 80f, EndCaps.Round, RedactionStyle.Blur(0.5f))
        val layer = Document(size).addLayer(LayerShape.Stroke(listOf(thin, wide))).second

        val steps = DrawSteps(FakeMaskRasterizer()).of(listOf(layer), size)

        assertEquals(listOf(listOf(thin), listOf(wide)), steps.map { step -> step.flatMap { (it.shape as LayerShape.Stroke).paths } })
        val sigmas = steps.map { RedactionStrength.blurSigma(it.single().shape, 0.5f) }
        assertEquals(RedactionStrength.blurSigma(LayerShape.Stroke(listOf(wide)), 0.5f) / 10f, sigmas[0], 0.001f)
    }

    @Test
    fun aSolidStrokeOfTwoWidthsStaysOneStep() {
        val thin = StrokePath(listOf(Point(100f, 50f), Point(300f, 50f)), 8f, EndCaps.Round)
        val wide = StrokePath(listOf(Point(1000f, 150f), Point(1300f, 150f)), 80f, EndCaps.Round)
        val layer = Document(size).addLayer(LayerShape.Stroke(listOf(thin, wide)).withStyle(RedactionStyle.Solid(0))).second

        assertEquals(
            listOf(listOf(layer.shape)),
            DrawSteps(FakeMaskRasterizer()).of(listOf(layer), size).map { step -> step.map { it.shape } },
        )
    }

    @Test
    fun strokesOfMixedStylesDrawInTheOrderTheyWereDrawn() {
        val first = StrokePath(listOf(Point(100f, 50f), Point(300f, 50f)), 20f, EndCaps.Round, RedactionStyle.Solid(0))
        val blur = StrokePath(listOf(Point(100f, 60f), Point(300f, 60f)), 20f, EndCaps.Round, RedactionStyle.Blur())
        val last = StrokePath(listOf(Point(100f, 70f), Point(300f, 70f)), 20f, EndCaps.Round, RedactionStyle.Solid(0))
        val layer = Document(size).addLayer(LayerShape.Stroke(listOf(first, blur, last))).second

        val steps = DrawSteps(FakeMaskRasterizer()).of(listOf(layer), size)

        assertEquals(
            listOf(listOf(first), listOf(blur), listOf(last)),
            steps.map { step ->
                step.flatMap {
                    (it.shape as LayerShape.Stroke).paths
                }
            },
        )
        assertEquals(listOf(first.style, blur.style, last.style), steps.map { it.single().style })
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
        var document = layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape.withStyle(style)).first }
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
        val document = layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape.withStyle(style)).first }
        val index = document.layers.withIndex().associate { (i, layer) -> layer.id to i }
        return DrawSteps(FakeMaskRasterizer()).of(document.layers, size).map { step -> step.map { index.getValue(it.layer) } }
    }
}
