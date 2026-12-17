package moe.nikableh.censorka.data.template

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.template.TemplateLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TemplatesFormatTest {
    private val minimal = """{"formatVersion":1,"templates":[]}"""

    private fun oneLayer(
        shape: String,
        style: String = """{"type":"smartFill"}""",
    ) = """
        {"formatVersion":1,"templates":[{"id":"a","name":"A","imageSize":{"width":10,"height":20},
        "layers":[{"shape":$shape,"style":$style}]}]}
        """.trimIndent()

    private val rectangle =
        """{"type":"region","parts":[{"op":"add","primitive":{"type":"rectangle","center":[0.5,0.5],"width":0.1,"height":0.1}}]}"""

    @Test
    fun readsTheVersion1FixtureWithoutItsTips() {
        assertEquals(TemplatesFixture.templates, TemplatesFormat.decode(TemplatesFixture.v1Text()))
    }

    @Test
    fun readsTheVersion2Fixture() {
        assertEquals(TemplatesFixture.templates, TemplatesFormat.decode(TemplatesFixture.v2Text()))
    }

    @Test
    fun writesWhatItReads() {
        val text = TemplatesFormat.encode(TemplatesFixture.templates)
        assertTrue(""""formatVersion": 3""" in text, text)
        assertEquals(TemplatesFixture.templates, TemplatesFormat.decode(text))
    }

    @Test
    fun rulerStrokesSquaresAndCirclesReadBack() {
        val template = TemplatesFixture.templates.first()
        val bar = LayerShape.Stroke(listOf(Point(0.1f, 0.5f), Point(0.9f, 0.5f)), 0.03f, EndCaps.Flat, ruler = true)
        val square = RegionPrimitive.Rectangle(Point(0.5f, 0.25f), 0.25f, 0.125f, 30f, square = true)
        val circle = RegionPrimitive.Ellipse(Point(0.5f, 0.5f), 0.125f, 0.0625f, square = true)
        val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, square), RegionPart(CombineOp.Subtract, circle)))
        val flagged =
            listOf(
                template.copy(
                    layers = listOf(TemplateLayer(bar, RedactionStyle.SmartFill), TemplateLayer(region, RedactionStyle.SmartFill)),
                ),
            )
        assertEquals(flagged, TemplatesFormat.decode(TemplatesFormat.encode(flagged)))
    }

    @Test
    fun aLayerPastTheImageEdgeIsKept() {
        // A layer dragged partly off the image gives relative coordinates outside 0 to 1
        val text = oneLayer(rectangle.replace("[0.5,0.5]", "[-0.1,1.2]"))
        val decoded = assertNotNull(TemplatesFormat.decode(text))
        assertEquals(decoded, TemplatesFormat.decode(TemplatesFormat.encode(decoded)))
    }

    @Test
    fun readsAnEmptyList() {
        assertEquals(emptyList(), TemplatesFormat.decode(minimal))
    }

    @Test
    fun unknownKeysAreIgnored() {
        val text = oneLayer(rectangle).replace(""""id":"a"""", """"id":"a","colourTag":"red"""")
        assertEquals(1, TemplatesFormat.decode(text)?.size)
    }

    @Test
    fun aNewerFormatVersionCannotBeRead() {
        assertNull(TemplatesFormat.decode("""{"formatVersion":4,"templates":[]}"""))
        assertNull(TemplatesFormat.decode("""{"formatVersion":4,"somethingElse":true}"""))
    }

    @Test
    fun aMissingOrZeroFormatVersionCannotBeRead() {
        assertNull(TemplatesFormat.decode("""{"templates":[]}"""))
        assertNull(TemplatesFormat.decode("""{"formatVersion":0,"templates":[]}"""))
    }

    @Test
    fun brokenJsonCannotBeRead() {
        assertNull(TemplatesFormat.decode("""{"formatVersion":1,"templates":["""))
        assertNull(TemplatesFormat.decode("not json"))
        assertNull(TemplatesFormat.decode(""))
    }

    @Test
    fun anUnknownTypeCannotBeRead() {
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.replace("rectangle", "star"))))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle, style = """{"type":"emoji"}""")))
    }

    @Test
    fun anUnknownEnumValueCannotBeRead() {
        fun stroke(caps: String) = """{"type":"stroke","points":[[0.1,0.1]],"width":0.1,"caps":"$caps"}"""
        assertEquals(1, TemplatesFormat.decode(oneLayer(stroke("flat")))?.size)
        assertNull(TemplatesFormat.decode(oneLayer(stroke("arrow"))))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.replace(""""add"""", """"intersect""""))))
    }

    @Test
    fun aNullForARequiredValueCannotBeRead() {
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.replace(""""width":0.1""", """"width":null"""))))
    }

    @Test
    fun nonFiniteNumbersCannotBeRead() {
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.replace(""""width":0.1""", """"width":1e39"""))))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.replace(""""width":0.1""", """"width":NaN"""))))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.edit("[0.5,0.5]", """["Infinity",0.5]"""))))
    }

    @Test
    fun outOfRangeValuesCannotBeRead() {
        assertNull(TemplatesFormat.decode(oneLayer(rectangle, style = """{"type":"blur","strength":1.5}""")))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle, style = """{"type":"pixelate","strength":-0.1}""")))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle).edit(""""width":10""", """"width":0""")))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.replace(""""add"""", """"subtract""""))))
        assertNull(TemplatesFormat.decode(oneLayer("""{"type":"region","parts":[]}""")))
        assertNull(TemplatesFormat.decode(oneLayer("""{"type":"stroke","points":[],"width":0.1,"caps":"flat"}""")))
    }

    @Test
    fun aColourIsAHashAndSixHexDigitsInEitherCase() {
        fun solid(color: String) = TemplatesFormat.decode(oneLayer(rectangle, style = """{"type":"solid","color":"$color"}"""))
        assertEquals(
            RedactionStyle.Solid(0xFF0000),
            solid("#FF0000")
                ?.single()
                ?.layers
                ?.single()
                ?.style,
        )
        assertEquals(
            RedactionStyle.Solid(0x3366CC),
            solid("#3366cc")
                ?.single()
                ?.layers
                ?.single()
                ?.style,
        )
        assertNull(solid("#1000000"))
        assertNull(solid("FF0000"))
        assertNull(solid("#FF000"))
        assertNull(solid("#GG0000"))
        assertNull(solid(""))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle, style = """{"type":"solid","color":16711680}""")))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle, style = """{"type":"solid","rgb":16711680}""")))
    }

    @Test
    fun aColourIsWrittenAsUppercaseHex() {
        val template = TemplatesFixture.templates.first()
        val text =
            TemplatesFormat.encode(
                listOf(template.copy(layers = listOf(TemplateLayer(template.layers.first().shape, RedactionStyle.Solid(0x3366CC))))),
            )
        assertTrue(""""color": "#3366CC"""" in text, text)
    }

    @Test
    fun aPointIsTwoNumbers() {
        assertEquals(1, TemplatesFormat.decode(oneLayer(rectangle))?.size)
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.edit("[0.5,0.5]", "[0.5,0.5,0.5]"))))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.edit("[0.5,0.5]", "[0.5]"))))
        assertNull(TemplatesFormat.decode(oneLayer(rectangle.edit("[0.5,0.5]", """{"x":0.5,"y":0.5}"""))))
    }

    @Test
    fun theImageSizeIsOneObject() {
        val text = TemplatesFormat.encode(TemplatesFixture.templates)
        assertTrue(""""imageSize": {""" in text, text)
        assertNull(
            TemplatesFormat.decode(
                oneLayer(rectangle).edit(""""imageSize":{"width":10,"height":20}""", """"imageWidth":10,"imageHeight":20"""),
            ),
        )
    }

    private fun String.edit(
        old: String,
        new: String,
    ): String {
        assertTrue(old in this, "No $old in $this")
        return replace(old, new)
    }

    @Test
    fun nonFiniteNumbersAreRefusedOnWrite() {
        val template = TemplatesFixture.templates.first()
        val bad =
            template.copy(
                layers =
                    template.layers +
                        TemplateLayer(
                            LayerShape.Region(
                                listOf(
                                    RegionPart(CombineOp.Add, RegionPrimitive.Polygon(listOf(Point(Float.NaN, 0f)))),
                                ),
                            ),
                            RedactionStyle.SmartFill,
                        ),
            )
        assertFailsWith<IllegalArgumentException> { TemplatesFormat.encode(listOf(bad)) }
        val stroke = LayerShape.Stroke(listOf(Point.Zero), Float.POSITIVE_INFINITY, EndCaps.Round)
        val infiniteWidth = template.copy(layers = listOf(TemplateLayer(stroke, RedactionStyle.SmartFill)))
        assertFailsWith<IllegalArgumentException> { TemplatesFormat.encode(listOf(infiniteWidth)) }
    }
}
