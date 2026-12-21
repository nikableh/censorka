package moe.nikableh.censorka.data.draft

import moe.nikableh.censorka.data.format.FormatException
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
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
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
        val draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun aRotateStepReadsBack() {
        val bar = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat, ruler = true)
        val (withBar, layer) = Document(ImageSize(400, 300)).addLayer(bar)
        val turned =
            withBar.updateLayer(layer.id) {
                it.copy(
                    shape =
                        bar.copy(
                            paths =
                                bar.paths.map { path ->
                                    path.copy(stampDegrees = 30f)
                                },
                        ),
                )
            }
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddStroke(layer.ref), withBar)
                .record(HistoryLabel.Rotate(layer.ref), turned)
        val draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)
        val text = DraftCodec.encode(draft)
        assertTrue(""""type":"rotate"""" in text)
        assertEquals(draft, DraftCodec.decode(text))
    }

    @Test
    fun aMergeStepReadsBack() {
        val size = ImageSize(400, 300)
        val bar = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat, ruler = true)
        val hole = RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(100f, 100f), 20f, 20f))
        val area = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(100f, 100f), 90f, 50f)), hole))
        val (withBar, lower) = Document(size).addLayer(bar)
        val (withArea, upper) = withBar.addLayer(area)
        val (merged, layer) = assertNotNull(withArea.mergeDown(upper.id))
        val erased = merged.addPath(layer.id, StrokePath(listOf(Point(100f, 0f), Point(100f, 150f)), 9f, EndCaps.Round, style = null))
        val (withTop, top) = erased.addLayer(bar)
        val (again, _) = assertNotNull(withTop.mergeDown(top.id))
        val history =
            History
                .start(withArea)
                .record(HistoryLabel.MergeDown(upper.ref, layer.ref), merged)
                .record(HistoryLabel.Erase(layer.ref), erased)
                .record(HistoryLabel.AddStroke(top.ref), withTop)
                .record(HistoryLabel.MergeDown(top.ref, lower.ref), again)
        val draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)
        val text = DraftCodec.encode(draft)
        assertEquals(draft, DraftCodec.decode(text))

        // Merge down makes no merged part of an area whose paths paint, and none within another
        val merges = """"merged":[{"shape":{"type":"stroke","paths":"""
        assertTrue(merges in text)
        assertNull(DraftCodec.decode(text.replace(""""merged":[]""", """"merged":[{"shape":{"type":"stroke","paths":[]}}]""")))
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
    fun anOlderVersionIsDamaged() {
        val text =
            encodedFixture.replace(
                """"formatVersion":${DraftCodec.FORMAT_VERSION}""",
                """"formatVersion":${DraftCodec.FORMAT_VERSION - 1}""",
            )
        assertNotEquals(encodedFixture, text)
        assertNull(DraftCodec.decode(text))
    }

    @Test
    fun rulerStrokesSquaresAndCirclesReadBack() {
        val bar = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat, ruler = true)
        val square = RegionPrimitive.Rectangle(Point(100f, 100f), 50f, 50f, 15f, square = true)
        val circle = RegionPrimitive.Ellipse(Point(200f, 100f), 40f, 40f, square = true)
        val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, square), RegionPart(CombineOp.Add, circle)))
        val (withBar, barLayer) = Document(ImageSize(400, 300)).addLayer(bar)
        val (document, regionLayer) = withBar.addLayer(region)
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddStroke(barLayer.ref), withBar)
                .record(HistoryLabel.AddRegion(regionLayer.ref, SelectionShape.Rectangle, square = true), document)
        val draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun anExportQualityOutOfRangeIsClamped() {
        val text = encodedFixture.replace(""""quality":75""", """"quality":250""")
        assertNotEquals(encodedFixture, text)
        assertEquals(100, DraftCodec.decode(text)?.export?.quality)
    }

    @Test
    fun aStrokeWithoutPointsIsRefused() {
        val stroke = LayerShape.Stroke.single(emptyList(), 8f, EndCaps.Round)
        val (document, _) = Document(ImageSize(400, 300)).addLayer(stroke)
        val draft = Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = true)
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

    @Test
    fun aBarOfTwoPathsIsDamaged() {
        val bar = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat, ruler = true)
        val (document, layer) = Document(ImageSize(400, 300)).addLayer(bar)
        val history = History.start(Document(ImageSize(400, 300))).record(HistoryLabel.AddStroke(layer.ref), document)
        val text = DraftCodec.encode(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true))
        val twoPaths = text.replaceFirst(""""paths":["1"]""", """"paths":["1","1"]""")
        assertNotEquals(text, twoPaths)
        assertNull(DraftCodec.decode(twoPaths))
    }
}
