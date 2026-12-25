package moe.nikableh.censorka.data.image

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.geometry.ImageSize
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageAdderTest {
    private val importer = FakeSourceImporter()
    private val decoder = FakePhotoDecoder(ImageSize(640, 480))
    private val drafts = FakeDraftRepository()
    private val adder = fakeImageAdder(drafts, importer, decoder)

    @Test
    fun theDraftGetsItsOwnCopyOfEachImage() =
        runTest {
            assertEquals(AddResult.Added(ImageId("image-1"), ImageSize(640, 480)), adder.add(DRAFT_ID, FakeSourceImporter.URI))
            assertEquals(AddResult.Added(ImageId("image-2"), ImageSize(640, 480)), adder.add(DRAFT_ID, FakeSourceImporter.URI))
            val bytes = "image bytes".encodeUtf8()
            assertEquals(mapOf(ImageId("image-1") to bytes, ImageId("image-2") to bytes), drafts.images)
            assertEquals(listOf("/drafts/draft/images/image-1", "/drafts/draft/images/image-2"), decoder.read)
            assertEquals(importer.opened, importer.closed)
        }

    @Test
    fun anImageThatDoesNotReadLeavesNoCopy() =
        runTest {
            assertEquals(AddResult.Failed(OpenFailure.NotReadable), adder.add(DRAFT_ID, "content://gone"))
            drafts.failImageWrites = true
            assertEquals(AddResult.Failed(OpenFailure.NotReadable), adder.add(DRAFT_ID, FakeSourceImporter.URI))
            drafts.failImageWrites = false
            decoder.size = null
            assertEquals(AddResult.Failed(OpenFailure.NotAnImage), adder.add(DRAFT_ID, FakeSourceImporter.URI))
            assertEquals(emptyMap(), drafts.images)
        }

    @Test
    fun leavingTheEditorMeanwhileLeavesNoCopy() =
        runTest {
            decoder.gate = CompletableDeferred()
            val adding = launch { adder.add(DRAFT_ID, FakeSourceImporter.URI) }
            testScheduler.runCurrent()
            assertEquals(1, drafts.images.size)
            adding.cancel()
            adding.join()
            assertEquals(emptyMap(), drafts.images)
        }

    @Test
    fun aDroppedImageLosesItsCopy() =
        runTest {
            adder.drop(DRAFT_ID, adder.add(DRAFT_ID, FakeSourceImporter.URI) as AddResult.Added)
            assertEquals(emptyMap(), drafts.images)
        }
}
