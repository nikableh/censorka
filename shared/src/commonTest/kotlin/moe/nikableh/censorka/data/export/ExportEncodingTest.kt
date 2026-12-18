package moe.nikableh.censorka.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class ExportEncodingTest {
    @Test
    fun aSecondEncodeWaitsUntilTheFirstHasFreedItsPixels() =
        runTest {
            val flattener = FakeExportFlattener()
            val encoder = FakePhotoEncoder()
            val encoding = ExportEncoding(FakeDraftRepository(), flattener, encoder, FakeExportCache())
            val gate = CompletableDeferred<Unit>()
            encoder.gates += gate
            val document = Document(ImageSize(40, 30))

            val save = async { encoding.encode(document, ExportFormat.Jpeg, 90, "image.jpg") }
            val preview = async { encoding.encode(document, ExportFormat.Png, 90, "original.png") }
            advanceUntilIdle()
            assertEquals(1, flattener.flattened.size, "Two images at full size at once could run out of memory")

            gate.complete(Unit)
            assertEquals(Encoded.File("/cache/exports/1/image.jpg", 40, 30), save.await())
            assertIs<Encoded.File>(preview.await())
            assertEquals(listOf(true, true), flattener.flattened.map { it.closed })
        }
}
