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
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class DraftCodecTest {
    // Written by the encoder before shapes and styles moved to the shared format, so that move cannot change a byte.
    private val encodedFixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v1-encoded.json".toPath()) { readUtf8() }

    // Version 2 adds templateOfferClosed and changes nothing else, so it is the version 1 bytes plus that key
    private val encodedV2Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v2-encoded.json".toPath()) { readUtf8() }

    // Version 3 adds the export choices and the showHiddenLayers label
    private val encodedV3Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v3-encoded.json".toPath()) { readUtf8() }

    // Version 4 adds the source's volume
    private val encodedV4Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v4-encoded.json".toPath()) { readUtf8() }

    // Version 5 drops the tip of each stroke
    private val encodedV5Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v5-encoded.json".toPath()) { readUtf8() }

    // Version 6 drops the save target and the original's name, URI, folder and volume
    private val encodedV6Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v6-encoded.json".toPath()) { readUtf8() }

    // Version 7 adds whether the ruler drew a stroke and whether a rectangle or ellipse is square
    private val encodedV7Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v7-encoded.json".toPath()) { readUtf8() }

    // Version 9 dropped the live selection version 8 kept in each step and its labels, and version 10 adds the reshape
    // label, so it is the version 7 bytes
    private val encodedV10Fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/draft-v10-encoded.json".toPath()) { readUtf8() }

    @Test
    fun encodingTheFixtureDraftGivesTheSameBytesAsBefore() {
        assertEquals(encodedV10Fixture, DraftCodec.encode(DraftFixtures.v3))
    }

    @Test
    fun theEncodedFixtureReadsBack() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV10Fixture))
    }

    @Test
    fun aReshapeStepReadsBack() {
        val triangle = listOf(Point(10f, 10f), Point(90f, 10f), Point(50f, 80f))
        val polygon = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Polygon(triangle))))
        val (drawn, layer) = Document(ImageSize(400, 300)).addLayer(polygon, RedactionStyle.Solid())
        val square = triangle + Point(10f, 80f)
        val reshaped =
            drawn.updateLayer(layer.id) {
                it.copy(shape = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Polygon(square)))))
            }
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddRegion(layer.ref, SelectionShape.Polygon), drawn)
                .record(HistoryLabel.Reshape(layer.ref), reshaped)
        val draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun aVersion7DraftReads() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV7Fixture))
    }

    @Test
    fun aLiveSelectionStepOfVersion8IsDamaged() {
        val version8 = encodedV7Fixture.replace(""""formatVersion":7""", """"formatVersion":8""")
        val text = version8.replace(""""label":{"type":"crop"}""", """"label":{"type":"deselect"}""")
        assertNotEquals(version8, text)
        assertNull(DraftCodec.decode(text))
    }

    @Test
    fun aVersion6DraftReadsWithNoRulerStrokesOrSquares() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV6Fixture))
    }

    @Test
    fun rulerStrokesSquaresAndCirclesReadBack() {
        val bar = LayerShape.Stroke(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Flat, ruler = true)
        val square = RegionPrimitive.Rectangle(Point(100f, 100f), 50f, 50f, 15f, square = true)
        val circle = RegionPrimitive.Ellipse(Point(200f, 100f), 40f, 40f, square = true)
        val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, square), RegionPart(CombineOp.Add, circle)))
        val (withBar, barLayer) = Document(ImageSize(400, 300)).addLayer(bar, RedactionStyle.Solid())
        val (document, regionLayer) = withBar.addLayer(region, RedactionStyle.Solid())
        val history =
            History
                .start(Document(ImageSize(400, 300)))
                .record(HistoryLabel.AddStroke(barLayer.ref), withBar)
                .record(HistoryLabel.AddRegion(regionLayer.ref, SelectionShape.Rectangle, square = true), document)
        val draft = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun aVersion5DraftReadsWithoutItsSaveTargetAndTheOriginalsPlace() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV5Fixture))
    }

    @Test
    fun aVersion4DraftReadsWithoutItsTips() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV4Fixture))
    }

    @Test
    fun aVersion3DraftReads() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV3Fixture))
    }

    @Test
    fun aVersion2DraftReadsWithExportChoicesFollowingSettings() {
        assertEquals(DraftFixtures.v2, DraftCodec.decode(encodedV2Fixture))
    }

    @Test
    fun anExportQualityOutOfRangeIsClamped() {
        val text = encodedV4Fixture.replace(""""quality":75""", """"quality":250""")
        assertNotEquals(encodedV4Fixture, text)
        assertEquals(100, DraftCodec.decode(text)?.export?.quality)
    }

    @Test
    fun aVersion1DraftReadsWithTheTemplateOfferOpen() {
        assertEquals(DraftFixtures.v1, DraftCodec.decode(encodedFixture))
    }

    @Test
    fun aStrokeWithoutPointsIsRefused() {
        val stroke = LayerShape.Stroke(emptyList(), 8f, EndCaps.Round)
        val (document, _) = Document(ImageSize(400, 300)).addLayer(stroke, RedactionStyle.Solid())
        val draft = Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = true)
        assertFailsWith<FormatException> { DraftCodec.encode(draft) }
        val text = encodedFixture.replaceFirst(""""points":[[300.0,700.0],[700.0,700.0]]""", """"points":[]""")
        assertNotEquals(encodedFixture, text)
        assertNull(DraftCodec.decode(text))
    }
}
