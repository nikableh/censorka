package moe.nikableh.censorka.ui.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.export.FakeExportFlattener
import moe.nikableh.censorka.data.export.FakeExportMetadata
import moe.nikableh.censorka.data.export.FakeImageResizer
import moe.nikableh.censorka.data.export.FakePhotoEncoder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExportPreviewViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Preview(
        val viewModel: ExportPreviewViewModel,
        val autosaver: Autosaver,
        val flattener: FakeExportFlattener,
        val encoder: FakePhotoEncoder,
        val cache: FakeExportCache,
        val metadata: FakeExportMetadata,
        /** Export collecting the state, which keeps the encodes running. */
        var export: Job,
    ) {
        val state get() = viewModel.uiState.value
    }

    private suspend fun TestScope.preview(sourceMimeType: String = "image/jpeg"): Preview {
        var history = History.start(Document(ImageSize(400, 300)))
        val shape = LayerShape.Stroke.single(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Round)
        val (document, layer) = history.document.addLayer(shape)
        history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        val drafts = FakeDraftRepository().also { it.save(Draft(SourceInfo(sourceMimeType), history)) }
        val autosaver = Autosaver(drafts, backgroundScope).also { it.load(DRAFT_ID) }
        val flattener = FakeExportFlattener()
        val encoder = FakePhotoEncoder()
        val cache = FakeExportCache()
        val metadata = FakeExportMetadata()
        val viewModel =
            ExportPreviewViewModel(
                DRAFT_ID,
                drafts,
                autosaver,
                FakeSettingsRepository(),
                ExportEncoding(flattener, FakeImageResizer(), encoder, cache, metadata),
                cache,
                backgroundScope,
            )
        val export = backgroundScope.launch { viewModel.uiState.collect {} }
        return Preview(viewModel, autosaver, flattener, encoder, cache, metadata, export)
    }

    @Test
    fun bothSidesEncodeWhileExportShowsBeforeThePreviewOpens() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val preview = preview()
            preview.encoder.gates += gate
            runCurrent()
            assertEquals(1, preview.flattener.flattened.size, "The first encode does not wait")
            assertEquals(ExportPreviewUiState(), preview.state, "Closed while Result encodes")

            gate.complete(Unit)
            advanceUntilIdle()
            val (result, original) = preview.encoder.calls
            assertEquals(ExportFormat.Jpeg to 90, result.format to result.quality, "The format and quality Save copy uses")
            assertEquals(1, result.document.layers.size)
            assertEquals(ExportFormat.Jpeg to 100, original.format to original.quality, "A PNG of a photo takes seconds")
            assertTrue(original.document.layers.isEmpty())
            assertFalse(preview.state.open)
            assertEquals(PreviewImage.Ready(result.outputPath, 400, 300, FakeExportCache.LENGTH), preview.state.result)
            assertEquals(PreviewImage.Ready(original.outputPath, 400, 300, FakeExportCache.LENGTH), preview.state.original)
        }

    @Test
    fun keepingMetadataEncodesResultAgainAndNeverOriginal() =
        runTest(dispatcher) {
            val preview = preview()
            advanceUntilIdle()
            assertTrue(preview.metadata.written.isEmpty())

            preview.autosaver.update(DRAFT_ID) { it.copy(export = it.export.copy(keepMetadata = true)) }
            advanceUntilIdle()
            val result = assertIs<PreviewImage.Ready>(preview.state.result)
            assertEquals(listOf(result.path), preview.metadata.written)
        }

    @Test
    fun aResizeChangesResultAlone() =
        runTest(dispatcher) {
            val preview = preview()
            advanceUntilIdle()
            preview.autosaver.update(DRAFT_ID) { it.copy(export = it.export.copy(resize = Resize.Percent(50))) }
            advanceUntilIdle()
            assertEquals(
                ImageSize(200, 150),
                preview.encoder.calls
                    .drop(2)
                    .single()
                    .size,
            )
            assertEquals(200 to 150, assertIs<PreviewImage.Ready>(preview.state.result).run { width to height })
            assertEquals(400 to 300, assertIs<PreviewImage.Ready>(preview.state.original).run { width to height })
        }

    @Test
    fun theOriginalOfAPngStaysLossless() =
        runTest(dispatcher) {
            val preview = preview("image/png")
            advanceUntilIdle()
            assertEquals(
                ExportFormat.Png,
                preview.encoder.calls
                    .last()
                    .format,
            )
        }

    @Test
    fun openingShowsTheFilesThatAreThereAndClosingKeepsThem() =
        runTest(dispatcher) {
            val preview = preview()
            advanceUntilIdle()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertTrue(preview.state.open)
            assertIs<PreviewImage.Ready>(preview.state.result)

            preview.viewModel.onClose()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertEquals(2, preview.encoder.calls.size)
            assertEquals(2, preview.cache.files.size)
        }

    @Test
    fun aQualityDragEncodesResultOnceItSettles() =
        runTest(dispatcher) {
            val preview = preview()
            advanceUntilIdle()
            val old = assertIs<PreviewImage.Ready>(preview.state.result).path

            listOf(80, 70, 60, 40).forEach { quality ->
                preview.autosaver.update(DRAFT_ID) { it.copy(export = it.export.copy(format = ExportFormat.Webp, quality = quality)) }
                advanceTimeBy(ExportPreviewViewModel.SETTLE_MILLIS / 2)
            }
            assertEquals(PreviewImage.Encoding, preview.state.result, "The old file never shows for the new choice")
            assertTrue(old !in preview.cache.files, "The file for the old format is deleted")
            advanceUntilIdle()

            val again =
                preview.encoder.calls
                    .drop(2)
                    .single()
            assertEquals(ExportFormat.Webp to 40, again.format to again.quality, "Original does not depend on the format")
            assertEquals(again.outputPath, assertIs<PreviewImage.Ready>(preview.state.result).path)
        }

    @Test
    fun aFailedResultSaysWhyAndOpeningTriesAgain() =
        runTest(dispatcher) {
            val preview = preview()
            preview.flattener.failures += ExportFailure.NotEnoughMemory
            advanceUntilIdle()
            assertEquals(PreviewImage.Failed(ExportFailure.NotEnoughMemory), preview.state.result)
            assertIs<PreviewImage.Ready>(preview.state.original)

            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertIs<PreviewImage.Ready>(preview.state.result, "Opening again tries again")
            val (original, result) = preview.encoder.calls
            assertTrue(original.document.layers.isEmpty())
            assertEquals(1, result.document.layers.size, "Only Result encodes again")
        }

    @Test
    fun leavingExportStopsTheEncodeAndLeavesNoFile() =
        runTest(dispatcher) {
            val preview = preview()
            preview.encoder.gates += CompletableDeferred()
            advanceUntilIdle()
            assertEquals(1, preview.cache.files.size)

            preview.export.cancel()
            advanceTimeBy(STOP_TIMEOUT_MILLIS)
            advanceUntilIdle()
            assertTrue(preview.cache.files.isEmpty())
            assertTrue(
                preview.flattener.flattened
                    .first()
                    .closed,
                "The flattened pixels are freed",
            )

            preview.export = backgroundScope.launch { preview.viewModel.uiState.collect {} }
            advanceTimeBy(ExportPreviewViewModel.SETTLE_MILLIS + 1)
            advanceUntilIdle()
            assertIs<PreviewImage.Ready>(preview.state.result)
        }

    private companion object {
        /** Past `WhileSubscribed`'s 5 s, after which the state stops collecting the draft. */
        const val STOP_TIMEOUT_MILLIS = 5_001L
    }
}
