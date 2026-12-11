package moe.nikableh.censorka.domain.template

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

class TemplateFunctionsTest {
    private val size = ImageSize(1000, 500)

    private val stroke =
        LayerShape.Stroke(listOf(Point(100f, 50f), Point(900f, 450f)), width = 25f, tip = TipShape.Square, caps = EndCaps.Flat)
    private val region =
        LayerShape.Region(
            listOf(
                RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(500f, 250f), 400f, 100f, 30f)),
                RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(500f, 250f), 100f, 50f, -10f)),
                RegionPart(CombineOp.Add, RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(250f, 0f), Point(0f, 125f)))),
                RegionPart(CombineOp.Subtract, RegionPrimitive.Polygon(listOf(Point(10f, 10f), Point(20f, 10f), Point(10f, 20f)))),
            ),
        )

    private fun document(): Document {
        var document = Document(size)
        document = document.addLayer(stroke, RedactionStyle.Blur(0.5f)).first
        document = document.addLayer(region, RedactionStyle.Solid(0x00FF00)).first
        document = document.addLayer(stroke, RedactionStyle.Pixelate(0.75f)).first
        document = document.addLayer(region, RedactionStyle.SmartFill).first
        return document
    }

    private fun created(result: TemplateFromDocument): Template = assertIs<TemplateFromDocument.Created>(result).template

    private fun applied(result: TemplateApplied): TemplateApplied.Applied = assertIs<TemplateApplied.Applied>(result)

    @Test
    fun keepsVisibleLayersInOrderWithRelativeGeometry() {
        val source =
            document()
                .updateLayer(LayerId(2)) { it.copy(name = "Account number", locked = true, previewOpacity = 0.5f) }
                .updateLayer(LayerId(3)) { it.copy(hidden = true) }
        val template = created(source.toTemplate("Statement", "t1"))
        assertEquals("t1", template.id)
        assertEquals("Statement", template.name)
        assertEquals(size, template.imageSize)
        assertEquals(
            listOf(RedactionStyle.Blur(0.5f), RedactionStyle.Solid(0x00FF00), RedactionStyle.SmartFill),
            template.layers.map { it.style },
        )
        assertEquals(
            LayerShape.Stroke(listOf(Point(0.1f, 0.1f), Point(0.9f, 0.9f)), width = 0.05f, tip = TipShape.Square, caps = EndCaps.Flat),
            template.layers[0].shape,
        )
        assertEquals(
            LayerShape.Region(
                listOf(
                    RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(0.5f, 0.5f), 0.4f, 0.2f, 30f)),
                    RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(0.5f, 0.5f), 0.1f, 0.1f, -10f)),
                    RegionPart(CombineOp.Add, RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(0.25f, 0f), Point(0f, 0.25f)))),
                    RegionPart(
                        CombineOp.Subtract,
                        RegionPrimitive.Polygon(listOf(Point(0.01f, 0.02f), Point(0.02f, 0.02f), Point(0.01f, 0.04f))),
                    ),
                ),
            ),
            template.layers[1].shape,
        )
    }

    @Test
    fun trimsTheName() {
        assertEquals("Receipts", created(document().toTemplate("  Receipts\t", "t")).name)
    }

    @Test
    fun aBlankNameIsRefused() {
        for (name in listOf("", "   ", "\n\t ")) {
            assertEquals(
                TemplateFromDocument.Unavailable(UnavailableReason.TemplateNameEmpty),
                document().toTemplate(name, "t"),
            )
        }
    }

    @Test
    fun aDocumentWithNoVisibleLayerIsRefused() {
        assertEquals(
            TemplateFromDocument.Unavailable(UnavailableReason.TemplateHasNoLayers),
            Document(size).toTemplate("Empty", "t"),
        )
        val allHidden = document().layers.fold(document()) { doc, layer -> doc.updateLayer(layer.id) { it.copy(hidden = true) } }
        assertEquals(
            TemplateFromDocument.Unavailable(UnavailableReason.TemplateHasNoLayers),
            allHidden.toTemplate("Hidden", "t"),
        )
    }

    @Test
    fun appliesOnlyAtTheSamePixelSize() {
        val template = created(document().toTemplate("T", "t"))
        assertEquals(Availability.Available, template.availabilityFor(ImageSize(1000, 500)))
        for (other in listOf(ImageSize(500, 1000), ImageSize(1000, 501), ImageSize(2000, 1000))) {
            assertEquals(Availability.Unavailable(UnavailableReason.TemplateSizeMismatch), template.availabilityFor(other))
        }
    }

    @Test
    fun applyingToAnotherSizeIsRefusedWithTheReason() {
        val template = created(document().toTemplate("T", "t"))
        assertEquals(
            TemplateApplied.Unavailable(UnavailableReason.TemplateSizeMismatch),
            template.applyTo(Document(ImageSize(2000, 1000))),
        )
    }

    @Test
    fun applyAddsEveryLayerOnTopForReviewWithNewIdsAndNumbers() {
        val template = created(document().toTemplate("T", "t"))
        val target =
            Document(size)
                .addLayer(stroke, RedactionStyle.Solid())
                .first
                .addLayer(region, RedactionStyle.Solid())
                .first
        val result = applied(template.applyTo(target))
        val document = result.document
        assertEquals(target.layers, document.layers.take(2))
        assertEquals(result.layers, document.layers.drop(2))
        assertEquals(listOf(3L, 4L, 5L, 6L), result.layers.map { it.id.value })
        assertEquals(listOf(2, 2, 3, 3), result.layers.map { it.number })
        assertTrue(result.layers.all { it.inReview && it.name == null && !it.hidden && !it.locked && it.previewOpacity == 1f })
        assertEquals(7L, document.nextLayerId)
        assertEquals(4, document.nextStrokeNumber)
        assertEquals(4, document.nextRegionNumber)
        assertEquals(result.layers, document.layersInReview)
    }

    @Test
    fun oneRecordedApplyIsOneUndoStep() {
        val template = created(document().toTemplate("Statement", "t"))
        val opened = Document(size).addLayer(stroke, RedactionStyle.Solid()).first
        val result = applied(template.applyTo(opened))
        val history =
            History.start(opened).record(HistoryLabel.ApplyTemplate(template.name, result.layers.size), result.document)
        assertEquals(2, history.steps.size)
        assertEquals(4, result.document.layers.size - opened.layers.size)
        val undone = history.undo()
        assertEquals(opened, undone.document)
        assertEquals(Availability.Unavailable(UnavailableReason.NothingToUndo), undone.undo)
        assertEquals(result.document, undone.redo().document)
    }

    @Test
    fun roundTripKeepsShapesAndStyles() {
        val source = document()
        val template = created(source.toTemplate("T", "t"))
        val result = applied(template.applyTo(Document(size)))
        assertEquals(source.layers.map { it.style }, result.layers.map { it.style })
        source.layers.zip(result.layers).forEach { (expected, actual) -> assertShapeNear(expected.shape, actual.shape) }
    }

    @Test
    fun roundTripKeepsRandomShapesAtRandomSizes() {
        val random = Random(20261211)
        repeat(200) {
            val imageSize = ImageSize(random.nextInt(1, 8000), random.nextInt(1, 8000))

            fun point() = Point(random.nextFloat() * imageSize.width, random.nextFloat() * imageSize.height)

            fun length() = random.nextFloat() * imageSize.width
            val shape =
                if (random.nextBoolean()) {
                    LayerShape.Stroke(List(random.nextInt(1, 20)) { point() }, length(), TipShape.Round, EndCaps.Round)
                } else {
                    LayerShape.Region(
                        listOf(
                            RegionPart(CombineOp.Add, RegionPrimitive.Ellipse(point(), length(), length(), random.nextFloat() * 360f)),
                            RegionPart(CombineOp.Subtract, RegionPrimitive.Lasso(List(random.nextInt(3, 20)) { point() })),
                        ),
                    )
                }
            val source = Document(imageSize).addLayer(shape, RedactionStyle.Pixelate(random.nextFloat())).first
            val template = created(source.toTemplate("T", "t"))
            val result = applied(template.applyTo(Document(imageSize)))
            assertEquals(source.layers.single().style, result.layers.single().style)
            assertShapeNear(shape, result.layers.single().shape)
        }
    }

    @Test
    fun pickerSortsFittingTemplatesFirstKeepingSavedOrder() {
        fun t(
            id: String,
            width: Int,
            height: Int,
        ) = Template(id, id, ImageSize(width, height), emptyList())
        val saved = listOf(t("1", 800, 600), t("2", 1000, 500), t("3", 500, 1000), t("4", 1000, 500), t("5", 800, 600))
        assertEquals(listOf("2", "4", "1", "3", "5"), saved.sortedForPicker(size).map { it.id })
        assertEquals(listOf("1", "5", "2", "3", "4"), saved.sortedForPicker(ImageSize(800, 600)).map { it.id })
        assertEquals(saved, saved.sortedForPicker(ImageSize(1, 1)))
        assertEquals(emptyList(), emptyList<Template>().sortedForPicker(size))
    }

    private fun assertShapeNear(
        expected: LayerShape,
        actual: LayerShape,
    ) {
        when (expected) {
            is LayerShape.Stroke -> {
                val stroke = assertIs<LayerShape.Stroke>(actual)
                assertEquals(expected.tip, stroke.tip)
                assertEquals(expected.caps, stroke.caps)
                assertNear(expected.width, stroke.width)
                assertPointsNear(expected.points, stroke.points)
            }

            is LayerShape.Region -> {
                val region = assertIs<LayerShape.Region>(actual)
                assertEquals(expected.parts.size, region.parts.size)
                expected.parts.zip(region.parts).forEach { (e, a) ->
                    assertEquals(e.op, a.op)
                    assertPrimitiveNear(e.primitive, a.primitive)
                }
            }
        }
    }

    private fun assertPrimitiveNear(
        expected: RegionPrimitive,
        actual: RegionPrimitive,
    ) {
        when (expected) {
            is RegionPrimitive.Rectangle -> {
                val a = assertIs<RegionPrimitive.Rectangle>(actual)
                assertPointsNear(listOf(expected.center), listOf(a.center))
                assertNear(expected.width, a.width)
                assertNear(expected.height, a.height)
                assertEquals(expected.rotationDegrees, a.rotationDegrees)
            }

            is RegionPrimitive.Ellipse -> {
                val a = assertIs<RegionPrimitive.Ellipse>(actual)
                assertPointsNear(listOf(expected.center), listOf(a.center))
                assertNear(expected.width, a.width)
                assertNear(expected.height, a.height)
                assertEquals(expected.rotationDegrees, a.rotationDegrees)
            }

            is RegionPrimitive.Lasso -> {
                assertPointsNear(expected.points, assertIs<RegionPrimitive.Lasso>(actual).points)
            }

            is RegionPrimitive.Polygon -> {
                assertPointsNear(expected.points, assertIs<RegionPrimitive.Polygon>(actual).points)
            }
        }
    }

    private fun assertPointsNear(
        expected: List<Point>,
        actual: List<Point>,
    ) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) ->
            assertNear(e.x, a.x)
            assertNear(e.y, a.y)
        }
    }

    private fun assertNear(
        expected: Float,
        actual: Float,
    ) {
        // A thousandth of a pixel, far below anything a render can show
        if (abs(expected - actual) > maxOf(1e-3f, abs(expected) * 1e-6f)) fail("Expected $expected but was $actual")
    }
}
