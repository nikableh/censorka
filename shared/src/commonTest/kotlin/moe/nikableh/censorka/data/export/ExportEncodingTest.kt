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
            val encoding = ExportEncoding(flattener, FakeImageResizer(), encoder, FakeExportCache(), FakeExportMetadata())
            val gate = CompletableDeferred<Unit>()
            encoder.gates += gate
            val document = Document(ImageSize(40, 30))

            val save = async { encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg") }
            val preview = async { encoding.encode(files, document, EncodeOptions(ExportFormat.Png, 90), "original.png") }
            advanceUntilIdle()
            assertEquals(1, flattener.flattened.size, "Two images at full size at once could run out of memory")

            gate.complete(Unit)
            assertEquals(Encoded.File("/cache/exports/1/image.jpg", 40, 30, FakeExportCache.LENGTH), save.await())
            assertIs<Encoded.File>(preview.await())
            assertEquals(listOf(true, true), flattener.flattened.map { it.closed })
        }

    @Test
    fun theFileThePreviewMadeIsCopiedWithoutWaitingForAnotherEncode() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoder = FakePhotoEncoder()
            val cache = FakeExportCache()
            val encoding = ExportEncoding(flattener, FakeImageResizer(), encoder, cache, FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            val preview = assertIs<Encoded.File>(encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "preview.jpg"))
            encoder.gates += CompletableDeferred()
            val original = async { encoding.encode(files, document, EncodeOptions(ExportFormat.Png, 100), "original.png") }
            advanceUntilIdle()

            val save = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            assertEquals(Encoded.File("/cache/exports/3/image.jpg", 40, 30, FakeExportCache.LENGTH), save)
            assertEquals(2, flattener.flattened.size, "No flatten for the copy")
            assertTrue(preview.path in cache.files, "The preview keeps its own file")
            original.cancel()
        }

    @Test
    fun aFileDeletedSinceIsEncodedAgain() =
        runTest {
            val flattener = FakeExportFlattener()
            val cache = FakeExportCache()
            val encoding = ExportEncoding(flattener, FakeImageResizer(), FakePhotoEncoder(), cache, FakeExportMetadata())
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
            val encoding = ExportEncoding(flattener, FakeImageResizer(), FakePhotoEncoder(), FakeExportCache(), FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            encoding.encode(DraftFiles("/drafts/other"), document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            assertEquals(2, flattener.flattened.size, "Unedited images of one size have equal documents")
        }

    @Test
    fun aFileWithMetadataNeverStandsInForOneWithout() =
        runTest {
            val metadata = FakeExportMetadata()
            val encoding = ExportEncoding(FakeExportFlattener(), FakeImageResizer(), FakePhotoEncoder(), FakeExportCache(), metadata)
            val document = Document(ImageSize(40, 30))
            val kept = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90, keepMetadata = true), "preview.jpg")
            val plain = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90), "image.jpg")
            assertEquals(listOf(assertIs<Encoded.File>(kept).path), metadata.written)
            assertEquals("/cache/exports/2/image.jpg", assertIs<Encoded.File>(plain).path, "Encoded again, not copied")
        }

    @Test
    fun onlyAJpegKeepsHdr() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoding = ExportEncoding(flattener, FakeImageResizer(), FakePhotoEncoder(), FakeExportCache(), FakeExportMetadata())
            for (format in ExportFormat.entries) encoding.encode(files, Document(ImageSize(40, 30)), EncodeOptions(format), "image")
            assertEquals(ExportFormat.entries.map { it == ExportFormat.Jpeg }, flattener.flattened.map { it.keepHdr })
        }

    @Test
    fun metadataThatCannotBeKeptFailsTheExportAndLeavesNoFile() =
        runTest {
            val metadata = FakeExportMetadata(source = null)
            val cache = FakeExportCache()
            val encoding = ExportEncoding(FakeExportFlattener(), FakeImageResizer(), FakePhotoEncoder(), cache, metadata)
            val document = Document(ImageSize(40, 30))

            suspend fun encode() = encoding.encode(files, document, EncodeOptions(ExportFormat.Jpeg, 90, keepMetadata = true), "image.jpg")
            assertEquals(Encoded.Failed(ExportFailure.SourceUnreadable), encode())
            metadata.source = PhotoMetadata()
            metadata.failWrites = true
            assertEquals(Encoded.Failed(ExportFailure.WriteFailed), encode())
            assertTrue(cache.files.isEmpty())
        }

    @Test
    fun aResizedFileNeverStandsInForOneOfAnotherSize() =
        runTest {
            val resizer = FakeImageResizer()
            val encoder = FakePhotoEncoder()
            val encoding = ExportEncoding(FakeExportFlattener(), resizer, encoder, FakeExportCache(), FakeExportMetadata())
            val document = Document(ImageSize(40, 30))
            val half = EncodeOptions(ExportFormat.Jpeg, size = ImageSize(20, 15))
            assertEquals(
                20 to 15,
                encoding.encode(files, document, half, "image.jpg").let {
                    assertIs<Encoded.File>(it).run {
                        width to
                            height
                    }
                },
            )
            encoding.encode(files, document, half.copy(size = null), "image.jpg")
            encoding.encode(files, document, half, "image.jpg")
            assertEquals(listOf(ImageSize(20, 15), ImageSize(40, 30)), encoder.calls.map { it.size }, "The third is a copy of the first")
            assertTrue(resizer.resized.single().closed)
        }

    @Test
    fun aResizeThatFailsLeavesNoFileAndFreesTheImage() =
        runTest {
            val flattener = FakeExportFlattener()
            val resizer = FakeImageResizer().also { it.failures += ExportFailure.NotEnoughMemory }
            val cache = FakeExportCache()
            val encoding = ExportEncoding(flattener, resizer, FakePhotoEncoder(), cache, FakeExportMetadata())
            val large = EncodeOptions(ExportFormat.Jpeg, size = ImageSize(80, 60))
            assertEquals(
                Encoded.Failed(ExportFailure.NotEnoughMemory),
                encoding.encode(files, Document(ImageSize(40, 30)), large, "image.jpg"),
            )
            assertTrue(cache.files.isEmpty())
            assertTrue(flattener.flattened.single().closed)
        }

    @Test
    fun aFileOverTheLimitIsMadeAgainFromOneFlattenedImage() =
        runTest {
            val flattener = FakeExportFlattener()
            val resizer = FakeImageResizer()
            val cache = FakeExportCache()
            val encoder = FakePhotoEncoder(cache) { it.width * it.height / 4L }
            val encoding = ExportEncoding(flattener, resizer, encoder, cache, FakeExportMetadata())
            val options = EncodeOptions(ExportFormat.Jpeg, size = ImageSize(2000, 1500), maxBytes = 100_000)
            val file = assertIs<Encoded.File>(encoding.encode(files, Document(ImageSize(4000, 3000)), options, "image.jpg"))
            assertTrue(file.bytes in 88_000..100_000, "${file.bytes}")
            assertEquals(cache.size(file.path), file.bytes, "The file is the one described")
            assertEquals(4f / 3f, file.width.toFloat() / file.height, 0.01f)
            assertEquals(ImageSize(2000, 1500), encoder.calls.first().size, "Never larger than asked for")
            assertEquals(1, flattener.flattened.size)
            assertTrue(resizer.resized.all { it.closed })
        }

    /** Kept metadata counts, since the limit is on the file that leaves. */
    @Test
    fun theLimitCountsTheMetadata() =
        runTest {
            val cache = FakeExportCache()
            val metadata = FakeExportMetadata(cache = cache, length = 60_000)
            val encoder = FakePhotoEncoder(cache) { it.width * it.height / 4L }
            val encoding = ExportEncoding(FakeExportFlattener(), FakeImageResizer(), encoder, cache, metadata)
            val document = Document(ImageSize(4000, 3000))
            val options = EncodeOptions(ExportFormat.Jpeg, keepMetadata = true, maxBytes = 100_000)
            assertTrue(assertIs<Encoded.File>(encoding.encode(files, document, options, "image.jpg")).bytes in 80_000..100_000)
            assertEquals(
                Encoded.Failed(ExportFailure.OverFileLimit),
                encoding.encode(files, document, options.copy(maxBytes = 50_000), "image.jpg"),
                "Not even one pixel fits beside it",
            )
            assertEquals(1, cache.files.size)
        }
}
