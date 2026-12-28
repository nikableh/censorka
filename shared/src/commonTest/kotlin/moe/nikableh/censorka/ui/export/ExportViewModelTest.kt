package moe.nikableh.censorka.ui.export

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.DraftCodec
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.export.FakeExportFlattener
import moe.nikableh.censorka.data.export.FakeExportMetadata
import moe.nikableh.censorka.data.export.FakeImageResizer
import moe.nikableh.censorka.data.export.FakePhotoEncoder
import moe.nikableh.censorka.data.export.FakePhotoSaver
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.domain.metadata.MetadataText
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val jpeg = SourceInfo("image/jpeg")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun history(hidden: Int = 0): History {
        var history = History.start(Document(ImageSize(400, 300)))
        repeat(3) { i ->
            val shape = LayerShape.Stroke.single(listOf(Point(10f, 20f + i * 40), Point(200f, 20f + i * 40)), 12f, EndCaps.Round)
            val (document, layer) = history.document.addLayer(shape)
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        val layers = history.document.layers
        var document = history.document
        layers.take(hidden).forEach { layer -> document = document.updateLayer(layer.id) { it.copy(hidden = true) } }
        return if (document == history.document) history else history.record(HistoryLabel.Crop, document)
    }

    private fun untouched() = Draft(jpeg, History.start(Document(ImageSize(400, 300))))

    private class Export(
        val viewModel: ExportViewModel,
        val drafts: FakeDraftRepository,
        val autosaver: Autosaver,
        val flattener: FakeExportFlattener,
        val encoder: FakePhotoEncoder,
        val saver: FakePhotoSaver,
        val cache: FakeExportCache,
        val metadata: FakeExportMetadata,
    ) {
        fun ready(): ExportUiState.Ready = assertIs<ExportUiState.Ready>(viewModel.uiState.value)
    }

    private suspend fun TestScope.export(
        source: SourceInfo = jpeg,
        settings: Settings = Settings(),
        draft: Draft = Draft(source, history()),
        given: FakeDraftRepository? = null,
        saver: FakePhotoSaver = FakePhotoSaver(),
        appScope: CoroutineScope = backgroundScope,
        metadata: FakeExportMetadata = FakeExportMetadata(),
    ): Export {
        val drafts = given ?: FakeDraftRepository().also { it.save(draft) }
        drafts.saved.clear()
        val autosaver = Autosaver(drafts, backgroundScope)
        val flattener = FakeExportFlattener()
        val encoder = FakePhotoEncoder()
        val cache = FakeExportCache()
        val viewModel =
            ExportViewModel(
                DRAFT_ID,
                drafts,
                autosaver,
                FakeSettingsRepository(settings),
                ExportEncoding(flattener, FakeImageResizer(), encoder, cache, metadata),
                metadata,
                saver,
                cache,
                appScope,
            ) { "c0ffee00-7f3a" }
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Export(viewModel, drafts, autosaver, flattener, encoder, saver, cache, metadata)
    }

    private suspend fun TestScope.saveAndSettle(export: Export) {
        export.viewModel.onSaveClicked()
        advanceUntilIdle()
    }

    @Test
    fun saveCopyWritesToTheAlbumWithANeutralNameAndOpen() =
        runTest(dispatcher) {
            val export = export()
            val ready = export.ready()
            assertEquals("image-7f3a.jpg", ready.fileName)
            assertEquals(ExportFormat.Jpeg, ready.format)
            assertEquals(90, ready.quality)

            saveAndSettle(export)

            val request = export.saver.requests.single()
            assertEquals("image-7f3a.jpg", request.displayName)
            assertEquals(
                ExportFormat.Jpeg to 90,
                export.encoder.calls
                    .single()
                    .let { it.format to it.quality },
            )
            assertEquals(
                UserMessage(MessageKey.SavedTo, listOf("Pictures/Censorka"), MessageKind.Transient, MessageAction.Open),
                export.ready().userMessage,
            )
            assertTrue(
                export.flattener.flattened
                    .single()
                    .closed,
                "The flattened pixels are freed after encoding",
            )
            assertTrue(export.cache.files.isEmpty(), "The temp file goes once it is saved")
            assertTrue(export.drafts.saved.isEmpty(), "An export changes nothing in the draft")

            export.viewModel.onUserMessageActionClicked()
            advanceUntilIdle()
            assertEquals("content://media/album/image-7f3a.jpg", export.ready().openSaved)
            assertNull(export.ready().userMessage)
            export.viewModel.onOpenSavedHandled(opened = true)
            advanceUntilIdle()
            assertNull(export.ready().openSaved)
            assertNull(export.ready().userMessage)

            export.viewModel.onOpenSavedHandled(opened = false)
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.NothingToOpen), export.ready().userMessage, "No viewer is said, not swallowed")
        }

    @Test
    fun everyExportCarriesMetadataOnlyWhileTheSwitchIsOn() =
        runTest(dispatcher) {
            val photo = PhotoMetadata(texts = listOf(MetadataText("Author", "Someone")))
            val export = export(metadata = FakeExportMetadata(photo))
            assertFalse(export.ready().keepMetadata, "Off for a new image")
            assertEquals(Availability.Available, export.ready().metadataSwitch)
            assertEquals(MetadataSummary(setOf(MetadataKind.Author), losingFormats = setOf(ExportFormat.Webp)), export.ready().metadata)
            saveAndSettle(export)
            assertTrue(export.metadata.written.isEmpty())

            export.viewModel.onKeepMetadataChanged(true)
            advanceUntilIdle()
            assertTrue(export.ready().keepMetadata)
            saveAndSettle(export)
            for (handOff in listOf(export.viewModel::onShareClicked, export.viewModel::onCopyClicked)) {
                handOff()
                advanceUntilIdle()
                assertEquals(assertNotNull(export.ready().handOff).path.substringAfterLast('/'), "image-7f3a.jpg")
                export.viewModel.onHandOffResult(taken = true)
                advanceUntilIdle()
            }
            val withMetadata = export.metadata.written.size
            assertTrue(withMetadata > 0)

            export.viewModel.onKeepMetadataChanged(false)
            advanceUntilIdle()
            val encodes = export.encoder.calls.size
            saveAndSettle(export)
            assertEquals(encodes + 1, export.encoder.calls.size, "Not a copy of the shared file")
            assertEquals(withMetadata, export.metadata.written.size)
        }

    @Test
    fun aPhotoWithoutMetadataRefusesTheSwitchAndSaysWhy() =
        runTest(dispatcher) {
            val export = export()
            assertEquals(Availability.Unavailable(UnavailableReason.NoMetadata), export.ready().metadataSwitch)
            export.viewModel.onKeepMetadataChanged(true)
            advanceUntilIdle()
            assertFalse(export.ready().keepMetadata)
            assertTrue(export.drafts.saved.isEmpty())
        }

    @Test
    fun metadataRemovedStartsFoldedAndToggles() =
        runTest(dispatcher) {
            val export = export()
            assertFalse(export.ready().metadataRemovedOpen, "Folded on the first visit too")
            export.viewModel.onMetadataRemovedToggled()
            advanceUntilIdle()
            assertTrue(export.ready().metadataRemovedOpen)
            export.viewModel.onMetadataRemovedToggled()
            advanceUntilIdle()
            assertFalse(export.ready().metadataRemovedOpen)
        }

    @Test
    fun aResizeIsKeptWithTheImageAndUsedByEveryExport() =
        runTest(dispatcher) {
            val export = export()
            assertEquals(ImageSize(400, 300) to ImageSize(400, 300), export.ready().run { imageSize to size })
            export.viewModel.onResizeClicked()
            export.viewModel.onResizePercentTyped("50")
            advanceUntilIdle()
            assertEquals("200", assertNotNull(export.ready().resizeDialog).sides.width)
            assertEquals(ImageSize(400, 300), export.ready().size, "Nothing changes before Set")
            export.viewModel.onFileLimitChanged(true)
            export.viewModel.onFileLimitTyped("80")
            export.viewModel.onResizeConfirmed()
            advanceUntilIdle()
            assertNull(export.ready().resizeDialog)
            assertEquals(ImageSize(200, 150) to 80, export.ready().run { size to maxKilobytes })
            assertEquals(
                Resize.Percent(50),
                export.drafts.saved
                    .last()
                    .export.resize,
            )

            saveAndSettle(export)
            export.viewModel.onShareClicked()
            advanceUntilIdle()
            assertTrue(export.encoder.calls.all { it.size == ImageSize(200, 150) })

            export.viewModel.onResizeClicked()
            export.viewModel.onOriginalSizeClicked()
            export.viewModel.onResizeDismissed()
            advanceUntilIdle()
            assertEquals(ImageSize(200, 150), export.ready().size, "Cancel leaves it")
            export.viewModel.onResizeClicked()
            export.viewModel.onOriginalSizeClicked()
            export.viewModel.onResizeConfirmed()
            advanceUntilIdle()
            assertEquals(ImageSize(400, 300) to null, export.ready().run { size to maxKilobytes })
        }

    @Test
    fun aResizeFollowsALaterCrop() =
        runTest(dispatcher) {
            val history = history()
            val cropped = history.document.copy(transform = ImageTransform(crop = Rect(0f, 0f, 200f, 100f)))
            val draft = Draft(jpeg, history.record(HistoryLabel.Crop, cropped), ExportChoices(resize = Resize.Side(SizeSide.Width, 300)))
            val export = export(draft = draft)
            assertEquals(ImageSize(200, 100) to ImageSize(300, 150), export.ready().run { imageSize to size })
            saveAndSettle(export)
            assertEquals(
                ImageSize(300, 150),
                export.encoder.calls
                    .single()
                    .size,
            )
        }

    @Test
    fun aRefusedSizeIsNotSet() =
        runTest(dispatcher) {
            val export = export()
            export.viewModel.onResizeClicked()
            export.viewModel.onResizeSideTyped(SizeSide.Width, "1601")
            export.viewModel.onResizeConfirmed()
            advanceUntilIdle()
            assertNotNull(export.ready().resizeDialog)
            assertTrue(export.drafts.saved.isEmpty())
        }

    @Test
    fun aHeicOriginalSavesAsJpeg() =
        runTest(dispatcher) {
            val export = export(source = SourceInfo("image/heic"))
            assertEquals(ExportFormat.Jpeg, export.ready().format, "Same as original turns HEIC into JPEG")
            assertEquals("image-7f3a.jpg", export.ready().fileName)
        }

    @Test
    fun choicesForThisImageSurviveADraftRoundTrip() =
        runTest(dispatcher) {
            val export = export()
            export.viewModel.onFormatSelected(ExportFormat.Webp)
            export.viewModel.onQualityChanged(70)
            advanceUntilIdle()

            // As after a process kill: the draft is read back from its file by a new screen
            val restored = FakeDraftRepository().also { it.save(DraftCodec.decode(DraftCodec.encode(export.drafts.load()!!))!!) }
            val again = export(given = restored)
            assertEquals(ExportFormat.Webp, again.ready().format)
            assertEquals(70, again.ready().quality)
        }

    @Test
    fun aFailedWriteStaysUntilDismissedAndCanBeRetried() =
        runTest(dispatcher) {
            val export = export()
            export.saver.results += SaveResult.Failed(ExportFailure.StorageFull)
            saveAndSettle(export)

            val failure = UserMessage(MessageKey.SaveFailed, kind = MessageKind.Sticky, reason = ExportFailure.StorageFull)
            assertEquals(failure, export.ready().userMessage)
            assertTrue(export.cache.files.isEmpty())
            assertEquals(Availability.Available, export.ready().save, "Save copy can be tried again")

            saveAndSettle(export)
            assertEquals(MessageKey.SavedTo, export.ready().userMessage?.key)
        }

    @Test
    fun aDraftThatWasExportedStaysWhenItsImageIsLeft() =
        runTest(dispatcher) {
            val export = export()
            saveAndSettle(export)
            export.viewModel.onCopyClicked()
            advanceUntilIdle()
            export.viewModel.onHandOffResult(taken = true)
            advanceUntilIdle()

            assertTrue(export.autosaver.leave(DRAFT_ID))
            assertNotNull(export.drafts.load(), "Only the start screen deletes a draft that has an edit")
        }

    @Test
    fun homeLeavesAnImageWithAnEditAndKeepsItsDraft() =
        runTest(dispatcher) {
            val export = export()
            export.viewModel.onHomeClicked()
            advanceUntilIdle()
            assertTrue(export.ready().goHome)
            assertNotNull(export.drafts.load(), "Only the start screen deletes a draft that has an edit")

            export.viewModel.onHomeHandled()
            advanceUntilIdle()
            assertEquals(false, export.ready().goHome)
        }

    @Test
    fun homeDeletesAnImageWithNoEditAndStillShowsExport() =
        runTest(dispatcher) {
            val export = export(draft = untouched())
            export.viewModel.onHomeClicked()
            advanceUntilIdle()
            assertNull(export.drafts.load())
            assertTrue(export.ready().goHome, "Export is drawn until the app has left it, not as a draft that is missing")
        }

    @Test
    fun homeThatCannotDeleteStaysAndSaysSo() =
        runTest(dispatcher) {
            val export = export(draft = untouched())
            export.drafts.failDeletes = true
            export.viewModel.onHomeClicked()
            advanceUntilIdle()
            assertEquals(false, export.ready().goHome)
            assertEquals(MessageKey.DraftNotDeleted, export.ready().userMessage?.key)

            export.drafts.failDeletes = false
            export.viewModel.onHomeClicked()
            advanceUntilIdle()
            assertTrue(export.ready().goHome)
        }

    @Test
    fun renderAndEncodeFailuresSayWhy() =
        runTest(dispatcher) {
            val export = export()
            export.flattener.failures += ExportFailure.NotEnoughMemory
            saveAndSettle(export)
            assertEquals(ExportFailure.NotEnoughMemory, export.ready().userMessage?.reason)
            assertTrue(export.saver.requests.isEmpty())

            export.encoder.failures += ExportFailure.StorageFull
            saveAndSettle(export)
            assertEquals(ExportFailure.StorageFull, export.ready().userMessage?.reason)
            assertTrue(export.cache.files.isEmpty())
            assertTrue(export.flattener.flattened.all { it.closed })
        }

    @Test
    fun aCancelledSaveShowsNothingAndLeavesTheDraftAlone() =
        runTest(dispatcher) {
            val appJob = Job(backgroundScope.coroutineContext[Job])
            val export = export(appScope = CoroutineScope(backgroundScope.coroutineContext + appJob))
            export.flattener.throws += CancellationException("Cancelled")
            export.viewModel.onSaveClicked()
            val save = appJob.children.single()
            advanceUntilIdle()

            assertTrue(save.isCancelled, "The cancellation reaches the app scope instead of being swallowed")

            assertNull(export.ready().userMessage)
            assertNull(export.ready().working)
            assertTrue(export.saver.requests.isEmpty())
            assertTrue(export.drafts.saved.isEmpty())
        }

    @Test
    fun aRunningSaveRefusesTheOtherExportsAndHome() =
        runTest(dispatcher) {
            val export = export()
            val gate = CompletableDeferred<Unit>()
            export.encoder.gates += gate
            export.viewModel.onSaveClicked()
            advanceUntilIdle()
            val running = Availability.Unavailable(UnavailableReason.ExportRunning)
            assertEquals(
                listOf<Availability>(running, running, running, running),
                export.ready().let { listOf(it.save, it.share, it.copy, it.home) },
            )
            export.viewModel.onHomeClicked()
            advanceUntilIdle()
            assertEquals(false, export.ready().goHome)

            gate.complete(Unit)
            // Nothing in the foreground waits on the gate, so advanceUntilIdle alone would stop at once
            runCurrent()
            advanceUntilIdle()
            assertEquals(MessageKey.SavedTo, export.ready().userMessage?.key)
            assertEquals(Availability.Available, export.ready().save)
            assertEquals(Availability.Available, export.ready().home, "Home leaves once the result is on screen")
        }

    @Test
    fun formatsFollowSettingsAndTheSourceAndPngHidesQuality() =
        runTest(dispatcher) {
            assertEquals(ExportFormat.Png, export(source = jpeg.copy(mimeType = "image/png")).ready().format)
            assertEquals(ExportFormat.Webp, export(settings = Settings(defaultFormat = DefaultFormat.Webp)).ready().format)

            val export = export()
            export.viewModel.onFormatSelected(ExportFormat.Png)
            advanceUntilIdle()
            assertEquals("image-7f3a.png", export.ready().fileName)
            assertNull(export.ready().quality)

            export.viewModel.onFormatSelected(ExportFormat.Webp)
            export.viewModel.onQualityChanged(150)
            advanceUntilIdle()
            assertEquals(100, export.ready().quality)
            saveAndSettle(export)
            assertEquals(
                ExportFormat.Webp to 100,
                export.encoder.calls
                    .single()
                    .let { it.format to it.quality },
            )
            assertEquals(
                ExportFormat.Webp,
                export.drafts
                    .load()!!
                    .export.format,
            )
        }

    @Test
    fun theHiddenWarningCountsHiddenLayersAndAsksTheEditor() =
        runTest(dispatcher) {
            val export = export(draft = Draft(jpeg, history(hidden = 1)))
            assertEquals(1, export.ready().hiddenLayerCount)

            export.viewModel.onShowHiddenLayersClicked()
            advanceUntilIdle()
            assertEquals(EditorRequest.ShowHiddenLayers, export.ready().editorRequest)
            export.viewModel.onEditorRequestHandled()

            saveAndSettle(export)
            assertEquals(MessageKey.SavedTo, export.ready().userMessage?.key, "The warning never blocks a save")
        }

    @Test
    fun shareAndCopyHandOffAFileAndNeverGoThroughTheSaver() =
        runTest(dispatcher) {
            val export = export()
            export.viewModel.onShareClicked()
            advanceUntilIdle()

            val handOff = assertNotNull(export.ready().handOff)
            assertEquals(HandOffKind.Share, handOff.kind)
            assertEquals("image/jpeg", handOff.mimeType)
            assertEquals("image-7f3a.jpg", handOff.path.substringAfterLast('/'), "Never the source's own name")
            assertTrue(handOff.path in export.cache.files, "The file stays until the next image opens")
            assertTrue(export.saver.requests.isEmpty())
            assertEquals(Availability.Unavailable(UnavailableReason.ExportRunning), export.ready().copy)

            export.viewModel.onHandOffResult(taken = true)
            advanceUntilIdle()
            assertNull(export.ready().handOff)
            assertEquals(Availability.Available, export.ready().share, "An open share sheet blocks nothing")
            assertNull(export.ready().userMessage)

            export.viewModel.onCopyClicked()
            advanceUntilIdle()
            assertEquals(HandOffKind.Copy, export.ready().handOff?.kind)
            export.viewModel.onHandOffResult(taken = false)
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.CopyFailed, kind = MessageKind.Sticky), export.ready().userMessage)
            assertEquals(Availability.Available, export.ready().copy, "Copy can be tried again")
        }

    @Test
    fun aDraftThatIsGoneFailsTheScreen() =
        runTest(dispatcher) {
            val export = export(given = FakeDraftRepository())
            assertEquals(ExportUiState.Failed(ExportLoadFailure.DraftNotFound), export.viewModel.uiState.value)
        }
}
