package moe.nikableh.censorka.data.draft

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.data.format.PrimitiveDto
import moe.nikableh.censorka.data.format.ShapeDto
import moe.nikableh.censorka.data.format.StyleDto
import moe.nikableh.censorka.data.format.TextFontDto
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.addPath
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftCodecTest {
    // Written by the encoder, so a change that moves a byte of the format shows here
    private val encodedFixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-encoded.json".toPath()) { readUtf8() }

    @Test
    fun encodingTheFixtureDraftGivesTheFixtureBytes() {
        assertEquals(encodedFixture, DraftCodec.encode(DraftFixtures.draft))
    }

    @Test
    fun theEncodedFixtureReadsBack() {
        assertEquals(DraftFixtures.draft, DraftCodec.decode(encodedFixture))
    }

    @Test
    fun aReshapeStepReadsBack() {
        val triangle = listOf(Point(10f, 10f), Point(90f, 10f), Point(50f, 80f))
        val (drawn, layer) = Document(ImageSize(400, 300)).addLayer(polygonRegion(triangle, RedactionStyle.Blur(0.4f)))
        val reshaped = drawn.updateLayer(layer.id) { it.copy(shape = polygonRegion(triangle + Point(10f, 80f), RedactionStyle.Blur(0.4f))) }
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Polygon), drawn)
                .record(HistoryLabel.Reshape(layer.ref), reshaped)
        val draft = Draft(SourceInfo("image/png"), history)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun aChangeStyleStepReadsBack() {
        val triangle = listOf(Point(10f, 10f), Point(90f, 10f), Point(50f, 80f))
        val (drawn, layer) = Document(ImageSize(400, 300)).addLayer(polygonRegion(triangle, RedactionStyle.Blur(0.4f)))
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Polygon), drawn)
                .record(
                    HistoryLabel.ChangeStyle(layer.ref),
                    drawn.updateLayer(layer.id) { it.copy(shape = polygonRegion(triangle, RedactionStyle.SmartFill)) },
                )
        val draft = Draft(SourceInfo("image/png"), history)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun turnsReadBackWithTheirDegrees() {
        val line = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat)
        val (withLine, layer) = Document(ImageSize(400, 300)).addLayer(line)
        val turned =
            withLine.updateLayer(layer.id) {
                it.copy(
                    shape =
                        line.copy(
                            paths =
                                line.paths.map { path ->
                                    path.copy(stampDegrees = 30f)
                                },
                        ),
                )
            }
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddStroke(layer.ref), withLine)
                .record(HistoryLabel.Rotate(layer.ref, 30f), turned)
                .record(HistoryLabel.Transform(layer.ref, -30f), withLine)
        val draft = Draft(SourceInfo("image/png"), history)
        val text = DraftCodec.encode(draft)
        assertTrue(""""type":"rotate"""" in text)
        assertTrue(""""type":"transform"""" in text)
        assertEquals(draft, DraftCodec.decode(text))
    }

    @Test
    fun aMergeStepReadsBack() {
        val size = ImageSize(400, 300)
        val line = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat)
        val hole = RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(100f, 100f), 20f, 20f))
        val area = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(100f, 100f), 90f, 50f)), hole))
        val (withLine, lower) = Document(size).addLayer(line)
        val (withArea, upper) = withLine.addLayer(area)
        val (merged, layer) = assertNotNull(withArea.mergeDown(upper.id))
        val erased = merged.addPath(layer.id, StrokePath(listOf(Point(100f, 0f), Point(100f, 150f)), 9f, EndCaps.Round, style = null))
        val (withTop, top) = erased.addLayer(line)
        val (again, _) = assertNotNull(withTop.mergeDown(top.id))
        val history =
            History
                .start(withArea)
                .record(HistoryLabel.MergeDown(upper.ref, layer.ref), merged)
                .record(HistoryLabel.Erase(layer.ref), erased)
                .record(HistoryLabel.AddStroke(top.ref), withTop)
                .record(HistoryLabel.MergeDown(top.ref, lower.ref), again)
        val draft = Draft(SourceInfo("image/png"), history)
        val text = DraftCodec.encode(draft)
        assertEquals(draft, DraftCodec.decode(text))

        // Merge down makes no merged part of an area whose paths paint, and none within another
        val merges = """"merged":[{"shape":{"type":"stroke","paths":"""
        assertTrue(merges in text)
        assertNull(DraftCodec.decode(text.replace(""""merged":[]""", """"merged":[{"shape":{"type":"stroke","paths":[]}}]""")))
    }

    @Test
    fun cornersThatMakeNoPageAreDamaged() {
        val corners = "[[100.0,80.0],[1100.0,40.0],[1150.0,860.0],[60.0,800.0]]"
        assertTrue(corners in encodedFixture)
        val outside = "[[100.0,80.0],[1201.0,40.0],[1150.0,860.0],[60.0,800.0]]"
        val folded = "[[1100.0,40.0],[100.0,80.0],[1150.0,860.0],[60.0,800.0]]"
        val three = "[[100.0,80.0],[1100.0,40.0],[1150.0,860.0]]"
        for (bad in listOf(outside, folded, three)) assertNull(DraftCodec.decode(encodedFixture.replace(corners, bad)), bad)
    }

    @Test
    fun aTurnedStampReadsBack() {
        val text =
            encodedFixture.replaceFirst(
                """"caps":"flat","style":{"type":"blur","strength":0.5},"erases":false,"stampDegrees":0.0""",
                """"caps":"flat","style":{"type":"blur","strength":0.5},"erases":false,"stampDegrees":30.0""",
            )
        assertNotEquals(encodedFixture, text)
        val draft = assertNotNull(DraftCodec.decode(text))
        assertEquals(text, DraftCodec.encode(draft))
    }

    @Test
    fun aStretchThatNoLayerCanHaveIsDamaged() {
        val brush = """"stretch":{"times":1.5,"degrees":90.0}"""
        val text = """"stretch":1.25"""
        for ((old, new) in listOf(
            brush to """"stretch":{"times":0.5,"degrees":90.0}""",
            brush to """"stretch":{"times":1e99,"degrees":90.0}""",
            text to """"stretch":0.0""",
            text to """"stretch":1e99""",
        )) {
            assertTrue(old in encodedFixture, old)
            assertNull(DraftCodec.decode(encodedFixture.replace(old, new)), new)
        }
    }

    /** The file is frozen at each release, and a kind of step it leaves out would be free to break. */
    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun theEncodedFixtureHasEveryType() {
        val sealed =
            listOf(
                LabelDto.serializer(),
                ShapeDto.serializer(),
                PrimitiveDto.serializer(),
                StyleDto.serializer(),
                TextFontDto.serializer(),
            )
        for (type in sealed.flatMap { it.descriptor.getElementDescriptor(1).elementNames }) {
            assertTrue(""""type":"$type"""" in encodedFixture, type)
        }
    }

    @Test
    fun aVersionFromBeforeTheFirstReleaseIsDamaged() {
        val text =
            encodedFixture.replace(
                """"formatVersion":${DraftCodec.FORMAT_VERSION}""",
                """"formatVersion":${DraftCodec.OLDEST_VERSION - 1}""",
            )
        assertNotEquals(encodedFixture, text)
        assertNull(DraftCodec.decode(text))
    }

    @Test
    fun squaresAndCirclesReadBack() {
        val line = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat)
        val square = RegionPrimitive.Rectangle(Point(100f, 100f), 50f, 50f, 15f, square = true)
        val circle = RegionPrimitive.Ellipse(Point(200f, 100f), 40f, 40f, square = true)
        val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, square), RegionPart(CombineOp.Add, circle)))
        val (withLine, lineLayer) = Document(ImageSize(400, 300)).addLayer(line)
        val (document, regionLayer) = withLine.addLayer(region)
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddStroke(lineLayer.ref), withLine)
                .record(HistoryLabel.AddRegion(regionLayer.ref, SelectionShape.Rectangle, square = true), document)
        val draft = Draft(SourceInfo("image/png"), history)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun anImageThatCannotBeDrawnOrLeadsOutOfTheDraftIsDamaged() {
        val id = """"id":"${DraftFixtures.imageId.value}""""
        val size = """"size":{"width":640,"height":480}"""
        val frame = """"width":320.0,"height":240.0"""
        for ((old, new) in listOf(
            id to """"id":"../source"""",
            id to """"id":""""",
            size to """"size":{"width":0,"height":480}""",
            frame to """"width":0.0,"height":240.0""",
        )) {
            assertTrue(old in encodedFixture, old)
            assertNull(DraftCodec.decode(encodedFixture.replace(old, new)), new)
        }
    }

    @Test
    fun anExportQualityOutOfRangeIsClamped() {
        val text = encodedFixture.replace(""""quality":75""", """"quality":250""")
        assertNotEquals(encodedFixture, text)
        assertEquals(100, DraftCodec.decode(text)?.export?.quality)
    }

    @Test
    fun everyResizeReadsBackAndABadNumberIsClamped() {
        val resizes = listOf(null, Resize.Percent(50), Resize.Side(SizeSide.Width, 900), Resize.Side(SizeSide.Height, 900))
        for (resize in resizes) {
            val draft = DraftFixtures.draft.copy(export = ExportChoices(resize = resize))
            assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
        }
        val text =
            encodedFixture
                .replace(
                    """"width":640,"height":300""",
                    """"width":-5,"height":300""",
                ).replace(""""maxKilobytes":500""", """"maxKilobytes":0""")
        assertNotEquals(encodedFixture, text)
        assertEquals(Resize.Exact(ImageSize(1, 300)) to 1, DraftCodec.decode(text)?.export?.run { resize to maxKilobytes })
    }

    @Test
    fun aStrokeWithoutPointsIsRefused() {
        val stroke = LayerShape.Stroke.single(emptyList(), 8f, EndCaps.Round)
        val (document, _) = Document(ImageSize(400, 300)).addLayer(stroke)
        val draft = Draft(SourceInfo("image/png"), History.start(document))
        assertFailsWith<FormatException> { DraftCodec.encode(draft) }
        val text = encodedFixture.replaceFirst(""""2":{"points":[[300.0,700.0],[700.0,700.0]]""", """"2":{"points":[]""")
        assertNotEquals(encodedFixture, text)
        assertNull(DraftCodec.decode(text))
    }

    @Test
    fun aPathSeveralRevisionsShareIsWrittenOnce() {
        assertEquals(1, Regex(Regex.escape("[[100.0,800.0],[400.0,800.0]]")).findAll(encodedFixture).count())
    }

    @Test
    fun aStrokeWithoutPathsOrWithAMissingPathIsDamaged() {
        val none = encodedFixture.replaceFirst(""""paths":["4","5"]""", """"paths":[]""")
        val missing = encodedFixture.replaceFirst(""""paths":["4","5"]""", """"paths":["4","9"]""")
        assertNotEquals(encodedFixture, none)
        assertNotEquals(encodedFixture, missing)
        assertNull(DraftCodec.decode(none))
        assertNull(DraftCodec.decode(missing))
    }

    @Test
    fun aPathThatNeitherHasAStyleNorErasesIsDamaged() {
        val erase = """"style":null,"erases":true"""
        assertEquals(1, encodedFixture.split(erase).size - 1)
        assertNull(DraftCodec.decode(encodedFixture.replace(erase, """"style":null,"erases":false""")))
        assertNull(DraftCodec.decode(encodedFixture.replace(erase, """"style":{"type":"smartFill"},"erases":true""")))
        // A layer that starts with an erase would show nothing there
        assertNull(DraftCodec.decode(encodedFixture.replace(""""paths":["4","5","6"]""", """"paths":["6","4","5"]""")))
    }
}
