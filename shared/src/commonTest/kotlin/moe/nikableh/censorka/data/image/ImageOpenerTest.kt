package moe.nikableh.censorka.data.image

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.DraftFixtures
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.id.CountingIds
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageOpenerTest {
    private class Setup(
        val opener: ImageOpener,
        val drafts: FakeDraftRepository,
        val decoder: FakePhotoDecoder,
        val importer: FakeSourceImporter,
    )

    private fun TestScope.setup(
        drafts: FakeDraftRepository = FakeDraftRepository(),
        autosaver: Autosaver = Autosaver(drafts, backgroundScope),
    ): Setup {
        val decoder = FakePhotoDecoder()
        val importer = FakeSourceImporter()
        val opener = ImageOpener(importer, decoder, drafts, autosaver, CountingIds())
        return Setup(opener, drafts, decoder, importer)
    }

    @Test
    fun aNewImageDoesNotInheritTheLastImagesFailedAutosave() =
        runTest {
            val drafts = FakeDraftRepository()
            val autosaver = Autosaver(drafts, backgroundScope)
            drafts.results += false
            autosaver.submit(DRAFT_ID, DraftFixtures.draft)
            autosaver.flush()
            assertTrue(autosaver.lastWriteFailed.value)

            assertEquals(OpenResult.Opened(DraftId("id1")), setup(drafts, autosaver).opener.open(FakeSourceImporter.URI))
            assertFalse(autosaver.lastWriteFailed.value)
        }

    @Test
    fun openingWritesTheCopyAndAFreshDraft() =
        runTest {
            val setup = setup()

            assertEquals(OpenResult.Opened(DraftId("id1")), setup.opener.open(FakeSourceImporter.URI))

            val draft = setup.drafts.load()!!
            assertEquals(History.start(Document(ImageSize(1080, 1440))), draft.history)
            assertEquals("image/png", draft.source.mimeType)
            assertFalse(draft.source.takenHere)
            assertTrue(draft.hasUnexportedChanges, "Back keeps an image that was never exported, even with no edit")
            assertEquals(mapOf(DraftId("id1") to "image bytes".encodeUtf8()), setup.drafts.sources)
            assertEquals(listOf("/drafts/id1/source"), setup.decoder.read)
        }

    @Test
    fun aPhotoTakenHereIsMarkedInTheDraft() =
        runTest {
            val setup = setup()

            setup.opener.open(FakeSourceImporter.URI, takenHere = true)

            assertTrue(
                setup.drafts
                    .load()!!
                    .source.takenHere,
            )
        }

    @Test
    fun openingReplacesTheDraftThatWasThere() =
        runTest {
            val drafts = FakeDraftRepository()
            drafts.save(DraftFixtures.draft)
            val setup = setup(drafts)

            setup.opener.open(FakeSourceImporter.URI)

            assertEquals(
                0,
                drafts
                    .load()!!
                    .history.document.layers.size,
            )
        }

    @Test
    fun anUnreadableUriFailsAndKeepsTheDraftThatWasThere() =
        runTest {
            val drafts = FakeDraftRepository()
            drafts.save(DraftFixtures.draft)
            val setup = setup(drafts)

            assertEquals(OpenResult.Failed(OpenFailure.NotReadable), setup.opener.open("content://elsewhere/2"))
            assertEquals(DraftFixtures.draft, drafts.load())
        }

    @Test
    fun aDraftThatCannotBeDeletedSaysSoAndClosesTheStream() =
        runTest {
            val drafts = FakeDraftRepository()
            drafts.save(DraftFixtures.draft)
            drafts.failDeletes = true
            val setup = setup(drafts)

            assertEquals(OpenResult.Failed(OpenFailure.DraftNotDeleted), setup.opener.open(FakeSourceImporter.URI))
            assertEquals(DraftFixtures.draft, drafts.load())
            assertTrue(drafts.sources.isEmpty())
            assertEquals(listOf(FakeSourceImporter.URI), setup.importer.closed)
        }

    @Test
    fun aFailedCopyFailsAndLeavesNoDraft() =
        runTest {
            val setup = setup(FakeDraftRepository().apply { failSourceWrites = true })

            assertEquals(OpenResult.Failed(OpenFailure.NotReadable), setup.opener.open(FakeSourceImporter.URI))
            assertTrue(setup.drafts.sources.isEmpty())
        }

    @Test
    fun aCopyThatDoesNotDecodeIsDeleted() =
        runTest {
            val setup = setup()
            setup.decoder.size = null

            assertEquals(OpenResult.Failed(OpenFailure.NotAnImage), setup.opener.open(FakeSourceImporter.URI))
            assertTrue(setup.drafts.sources.isEmpty())
            assertNull(setup.drafts.load())
        }

    @Test
    fun aFailedDraftSaveFailsAndDeletesTheCopy() =
        runTest {
            val setup = setup(FakeDraftRepository().apply { results += false })

            assertEquals(OpenResult.Failed(OpenFailure.NotReadable), setup.opener.open(FakeSourceImporter.URI))
            assertTrue(setup.drafts.sources.isEmpty())
        }
}
