package moe.nikableh.censorka.data.draft

import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.history.History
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

    @Test
    fun encodingTheFixtureDraftGivesTheSameBytesAsBefore() {
        assertEquals(encodedV6Fixture, DraftCodec.encode(DraftFixtures.v3))
    }

    @Test
    fun theEncodedFixtureReadsBack() {
        assertEquals(DraftFixtures.v3, DraftCodec.decode(encodedV6Fixture))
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
