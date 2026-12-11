package moe.nikableh.censorka.data.draft

import moe.nikableh.censorka.data.format.FormatException
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.TipShape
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

    @Test
    fun encodingTheFixtureDraftGivesTheSameBytesAsBefore() {
        assertEquals(encodedV2Fixture, DraftCodec.encode(DraftFixtures.v2))
    }

    @Test
    fun theEncodedFixtureReadsBack() {
        assertEquals(DraftFixtures.v2, DraftCodec.decode(encodedV2Fixture))
    }

    @Test
    fun aVersion1DraftReadsWithTheTemplateOfferOpen() {
        assertEquals(DraftFixtures.v1, DraftCodec.decode(encodedFixture))
    }

    @Test
    fun aStrokeWithoutPointsIsRefused() {
        val stroke = LayerShape.Stroke(emptyList(), 8f, TipShape.Round, EndCaps.Round)
        val (document, _) = Document(ImageSize(400, 300)).addLayer(stroke, RedactionStyle.Solid())
        val draft = Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = true)
        assertFailsWith<FormatException> { DraftCodec.encode(draft) }
        val text = encodedFixture.replaceFirst(""""points":[[300.0,700.0],[700.0,700.0]]""", """"points":[]""")
        assertNotEquals(encodedFixture, text)
        assertNull(DraftCodec.decode(text))
    }
}
