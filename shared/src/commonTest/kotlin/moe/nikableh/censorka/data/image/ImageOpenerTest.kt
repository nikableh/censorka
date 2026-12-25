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
        val opener = ImageOpener(importer, decoder, drafts, autosaver)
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

            assertNull(setup(drafts, autosaver).opener.open(NEW, FakeSourceImporter.URI))
            assertFalse(autosaver.lastWriteFailed.value)
        }

    @Test
    fun openingWritesTheCopyAndAFreshDraft() =
        runTest {
            val setup = setup()

            assertNull(setup.opener.open(NEW, FakeSourceImporter.URI))

            val draft = setup.drafts.load()!!
            assertEquals(History.start(Document(ImageSize(1080, 1440))), draft.history)
            assertEquals("image/png", draft.source.mimeType)
            assertFalse(draft.source.takenHere)
            assertTrue(draft.hasUnexportedChanges)
            assertEquals(mapOf(NEW to "image bytes".encodeUtf8()), setup.drafts.sources)
            assertEquals(listOf("/drafts/new/source"), setup.decoder.read)
        }

    @Test
    fun aPhotoTakenHereIsMarkedInTheDraft() =
        runTest {
            val setup = setup()

            setup.opener.open(NEW, FakeSourceImporter.URI, takenHere = true)

            assertTrue(
                setup.drafts
                    .load()!!
                    .source.takenHere,
            )
        }

    @Test
    fun aFailedCopyFailsAndLeavesNoDraft() =
        runTest {
            val setup = setup(FakeDraftRepository().apply { failSourceWrites = true })

            assertEquals(OpenFailure.NotReadable, setup.opener.open(NEW, FakeSourceImporter.URI))
            assertTrue(setup.drafts.sources.isEmpty())
        }

    @Test
    fun aCopyThatDoesNotDecodeIsDeleted() =
        runTest {
            val setup = setup()
            setup.decoder.size = null

            assertEquals(OpenFailure.NotAnImage, setup.opener.open(NEW, FakeSourceImporter.URI))
            assertTrue(setup.drafts.sources.isEmpty())
            assertNull(setup.drafts.load())
        }

    @Test
    fun aFailedDraftSaveFailsAndDeletesTheCopy() =
        runTest {
            val setup = setup(FakeDraftRepository().apply { results += false })

            assertEquals(OpenFailure.NotReadable, setup.opener.open(NEW, FakeSourceImporter.URI))
            assertTrue(setup.drafts.sources.isEmpty())
        }

    @Test
    fun theOtherDraftsStayWhetherTheImageOpensOrNot() =
        runTest {
            val drafts = FakeDraftRepository()
            drafts.save(DraftFixtures.draft)
            val setup = setup(drafts)

            assertNull(setup.opener.open(NEW, FakeSourceImporter.URI))
            assertEquals(setOf(DRAFT_ID, NEW), drafts.listed.map { it.id }.toSet())

            assertEquals(OpenFailure.NotReadable, setup.opener.open(DraftId("gone"), "content://elsewhere/2"))
            setup.decoder.size = null
            assertEquals(OpenFailure.NotAnImage, setup.opener.open(DraftId("text"), FakeSourceImporter.URI))
            assertEquals(setOf(DRAFT_ID, NEW), drafts.listed.map { it.id }.toSet())
            assertEquals(DraftFixtures.draft, drafts.load(DRAFT_ID))
        }

    private companion object {
        val NEW = DraftId("new")
    }
}
