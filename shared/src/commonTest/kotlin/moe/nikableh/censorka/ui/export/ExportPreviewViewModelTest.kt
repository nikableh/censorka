package moe.nikableh.censorka.ui.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.export.FakeExportFlattener
import moe.nikableh.censorka.data.export.FakePhotoEncoder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    ) {
        fun open(): ExportPreviewUiState.Open = assertIs<ExportPreviewUiState.Open>(viewModel.uiState.value)
    }

    private suspend fun TestScope.preview(): Preview {
        var history = History.start(Document(ImageSize(400, 300)))
        val shape = LayerShape.Stroke(listOf(Point(10f, 20f), Point(200f, 20f)), 12f, EndCaps.Round)
        val (document, layer) = history.document.addLayer(shape, RedactionStyle.Solid())
        history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        val drafts = FakeDraftRepository().also { it.save(Draft(SourceInfo("image/jpeg"), history, hasUnexportedChanges = true)) }
        val autosaver = Autosaver(drafts, backgroundScope).also { it.load() }
        val flattener = FakeExportFlattener()
        val encoder = FakePhotoEncoder()
        val cache = FakeExportCache()
        val viewModel =
            ExportPreviewViewModel(
                autosaver,
                FakeSettingsRepository(),
                ExportEncoding(drafts, flattener, encoder, cache),
                cache,
                backgroundScope,
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Preview(viewModel, autosaver, flattener, encoder, cache)
    }

    @Test
    fun resultIsTheFileSaveCopyWritesAndOriginalHasNoLayers() =
        runTest(dispatcher) {
            val preview = preview()
            assertEquals(ExportPreviewUiState.Closed, preview.viewModel.uiState.value)
            val gate = CompletableDeferred<Unit>()
            preview.encoder.gates += gate

            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertEquals(ExportPreviewUiState.Open(PreviewSide.Result, PreviewImage.Encoding, PreviewImage.Encoding), preview.open())

            gate.complete(Unit)
            advanceUntilIdle()
            val (result, original) = preview.encoder.calls
            assertEquals(ExportFormat.Jpeg to 90, result.format to result.quality, "The format and quality Save copy uses")
            assertEquals(1, result.document.layers.size)
            assertEquals(ExportFormat.Png, original.format, "Lossless, so only the redactions and the loss differ")
            assertTrue(original.document.layers.isEmpty())
            assertEquals(PreviewImage.Ready(result.outputPath, 400, 300), preview.open().result)
            assertEquals(PreviewImage.Ready(original.outputPath, 400, 300), preview.open().original)
        }

    @Test
    fun aTappedSideStaysAndEveryOpeningStartsOnResult() =
        runTest(dispatcher) {
            val preview = preview()
            preview.viewModel.onOpen()
            preview.viewModel.onSideSelected(PreviewSide.Original)
            advanceUntilIdle()
            assertEquals(PreviewSide.Original, preview.open().side)

            preview.viewModel.onClose()
            preview.viewModel.onSideSelected(PreviewSide.Original)
            advanceUntilIdle()
            assertEquals(ExportPreviewUiState.Closed, preview.viewModel.uiState.value)

            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertEquals(PreviewSide.Result, preview.open().side)
        }

    @Test
    fun reopeningWithTheSameChoicesKeepsTheFiles() =
        runTest(dispatcher) {
            val preview = preview()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            preview.viewModel.onClose()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertEquals(2, preview.encoder.calls.size)
            assertIs<PreviewImage.Ready>(preview.open().result)
        }

    @Test
    fun aFormatChangedSinceEncodesResultAgain() =
        runTest(dispatcher) {
            val preview = preview()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            val old = assertIs<PreviewImage.Ready>(preview.open().result).path
            preview.viewModel.onClose()

            preview.autosaver.update { it.copy(export = it.export.copy(format = ExportFormat.Webp, quality = 40)) }
            preview.viewModel.onOpen()
            advanceUntilIdle()

            val again =
                preview.encoder.calls
                    .drop(2)
                    .single()
            assertEquals(ExportFormat.Webp to 40, again.format to again.quality, "Original does not depend on the format")
            assertEquals(again.outputPath, assertIs<PreviewImage.Ready>(preview.open().result).path)
            assertTrue(old !in preview.cache.files, "The file for the old format is deleted")
        }

    @Test
    fun aFailedResultSaysWhyAndOriginalStillOpens() =
        runTest(dispatcher) {
            val preview = preview()
            preview.flattener.failures += ExportFailure.NotEnoughMemory
            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertEquals(PreviewImage.Failed(ExportFailure.NotEnoughMemory), preview.open().result)
            assertIs<PreviewImage.Ready>(preview.open().original)

            preview.viewModel.onClose()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertIs<PreviewImage.Ready>(preview.open().result, "Opening again tries again")
        }

    @Test
    fun closingStopsTheEncodeAndLeavesNoFile() =
        runTest(dispatcher) {
            val preview = preview()
            preview.encoder.gates += CompletableDeferred()
            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertEquals(1, preview.cache.files.size)

            preview.viewModel.onClose()
            advanceUntilIdle()
            assertTrue(preview.cache.files.isEmpty())
            assertTrue(
                preview.flattener.flattened
                    .single()
                    .closed,
                "The flattened pixels are freed",
            )

            preview.viewModel.onOpen()
            advanceUntilIdle()
            assertIs<PreviewImage.Ready>(preview.open().result)
        }
}
