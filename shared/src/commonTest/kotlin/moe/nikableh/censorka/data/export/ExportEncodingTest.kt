package moe.nikableh.censorka.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.EncodeOptions
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExportEncodingTest {
    private val files = DraftFiles("/drafts/draft")

    @Test
    fun aSecondEncodeWaitsUntilTheFirstHasFreedItsPixels() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoder = FakePhotoEncoder()
            val encoding = ExportEncoding(flattener, encoder, FakeExportCache(), FakeExportMetadata())
            val gate = CompletableDeferred<Unit>()
            encoder.gates += gate
            val document = Document(ImageSize(40, 30))

            val save = async { encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg") }
            val preview = async { encoding.encode(files, document, EncodeOptions(ExportFormat.Png, 90), "original.png") }
            advanceUntilIdle()
            assertEquals(1, flattener.flattened.size, "Two images at full size at once could run out of memory")

            gate.complete(Unit)
            assertEquals(Encoded.File("/cache/exports/1/image.jpg", 40, 30), save.await())
            assertIs<Encoded.File>(preview.await())
            assertEquals(listOf(true, true), flattener.flattened.map { it.closed })
        }

    @Test
    fun theFileThePreviewMadeIsCopiedWithoutWaitingForAnotherEncode() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoder = FakePhotoEncoder()
            val cache = FakeExportCache()
            val encoding = ExportEncoding(flattener, encoder, cache, FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            val preview = assertIs<Encoded.File>(encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "preview.jpg"))
            encoder.gates += CompletableDeferred()
            val original = async { encoding.encode(files, document, EncodeOptions(ExportFormat.Png, 100), "original.png") }
            advanceUntilIdle()

            val save = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            assertEquals(Encoded.File("/cache/exports/3/image.jpg", 40, 30), save)
            assertEquals(2, flattener.flattened.size, "No flatten for the copy")
            assertTrue(preview.path in cache.files, "The preview keeps its own file")
            original.cancel()
        }

    @Test
    fun aFileDeletedSinceIsEncodedAgain() =
        runTest {
            val flattener = FakeExportFlattener()
            val cache = FakeExportCache()
            val encoding = ExportEncoding(flattener, FakePhotoEncoder(), cache, FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            val first = assertIs<Encoded.File>(encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "preview.jpg"))
            cache.delete(first.path)

            assertIs<Encoded.File>(encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg"))
            assertEquals(2, flattener.flattened.size)
            assertEquals(1, cache.files.size, "The failed copy leaves no file")
        }

    @Test
    fun twoDraftsWithEqualDocumentsNeverShareAFile() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoding = ExportEncoding(flattener, FakePhotoEncoder(), FakeExportCache(), FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            encoding.encode(DraftFiles("/drafts/other"), document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            assertEquals(2, flattener.flattened.size, "Unedited images of one size have equal documents")
        }

    @Test
    fun aFileWithMetadataNeverStandsInForOneWithout() =
        runTest {
            val metadata = FakeExportMetadata()
            val encoding = ExportEncoding(FakeExportFlattener(), FakePhotoEncoder(), FakeExportCache(), metadata)
            val document = Document(ImageSize(40, 30))
            val kept = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90, keepMetadata = true), "preview.jpg")
            val plain = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            assertEquals(listOf(assertIs<Encoded.File>(kept).path), metadata.written)
            assertEquals("/cache/exports/2/image.jpg", assertIs<Encoded.File>(plain).path, "Encoded again, not copied")
        }

    @Test
    fun aFileWithHdrNeverStandsInForOneWithout() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoding = ExportEncoding(flattener, FakePhotoEncoder(), FakeExportCache(), FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, keepHdr = true), "preview.jpg")
            encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg), "image.jpg")
            assertEquals(listOf(true, false), flattener.flattened.map { it.keepHdr })
        }

    @Test
    fun metadataThatCannotBeKeptFailsTheExportAndLeavesNoFile() =
        runTest {
            val metadata = FakeExportMetadata(source = null)
            val cache = FakeExportCache()
            val encoding = ExportEncoding(FakeExportFlattener(), FakePhotoEncoder(), cache, metadata)
            val document = Document(ImageSize(40, 30))

            suspend fun encode() = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90, keepMetadata = true), "image.jpg")
            assertEquals(Encoded.Failed(ExportFailure.SourceUnreadable), encode())
            metadata.source = PhotoMetadata()
            metadata.failWrites = true
            assertEquals(Encoded.Failed(ExportFailure.WriteFailed), encode())
            assertTrue(cache.files.isEmpty())
        }
}
