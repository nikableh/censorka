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
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftCodec
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.export.FakeExportFlattener
import moe.nikableh.censorka.data.export.FakePhotoEncoder
import moe.nikableh.censorka.data.export.FakePhotoSaver
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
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

    private fun history(
        hidden: Int = 0,
        inReview: Int = 0,
    ): History {
        var history = History.start(Document(ImageSize(400, 300)))
        repeat(3) { i ->
            val shape = LayerShape.Stroke(listOf(Point(10f, 20f + i * 40), Point(200f, 20f + i * 40)), 12f, EndCaps.Round)
            val (document, layer) = history.document.addLayer(shape, RedactionStyle.Solid())
            history = history.record(HistoryLabel.AddStroke(layer.ref), document)
        }
        val layers = history.document.layers
        var document = history.document
        layers.take(hidden).forEach { layer -> document = document.updateLayer(layer.id) { it.copy(hidden = true) } }
        layers.takeLast(inReview).forEach { layer -> document = document.updateLayer(layer.id) { it.copy(inReview = true) } }
        return if (document == history.document) history else history.record(HistoryLabel.Crop, document)
    }

    private class Export(
        val viewModel: ExportViewModel,
        val drafts: FakeDraftRepository,
        val autosaver: Autosaver,
        val flattener: FakeExportFlattener,
        val encoder: FakePhotoEncoder,
        val saver: FakePhotoSaver,
        val cache: FakeExportCache,
    ) {
        fun ready(): ExportUiState.Ready = assertIs<ExportUiState.Ready>(viewModel.uiState.value)
    }

    private suspend fun TestScope.export(
        source: SourceInfo = jpeg,
        settings: Settings = Settings(),
        settingsStore: FakeSettingsRepository = FakeSettingsRepository(settings),
        draft: Draft = Draft(source, history(), hasUnexportedChanges = true),
        given: FakeDraftRepository? = null,
        saver: FakePhotoSaver = FakePhotoSaver(),
        appScope: CoroutineScope = backgroundScope,
    ): Export {
        val drafts = given ?: FakeDraftRepository().also { it.save(draft) }
        drafts.saved.clear()
        val autosaver = Autosaver(drafts, backgroundScope)
        val flattener = FakeExportFlattener()
        val encoder = FakePhotoEncoder()
        val cache = FakeExportCache()
        val viewModel =
            ExportViewModel(
                drafts,
                autosaver,
                settingsStore,
                ExportEncoding(drafts, flattener, encoder, cache),
                saver,
                cache,
                appScope,
            ) { "c0ffee00-7f3a" }
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Export(viewModel, drafts, autosaver, flattener, encoder, saver, cache)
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
            assertFalse(export.drafts.load()!!.hasUnexportedChanges)
            assertNotNull(export.drafts.load(), "The draft stays, so editing can go on")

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
    fun alwaysRemovedStartsOpenOnlyTheFirstTimeAndToggles() =
        runTest(dispatcher) {
            val store = FakeSettingsRepository()
            val first = export(settingsStore = store)
            assertTrue(first.ready().alwaysRemovedOpen, "Open the first time Export opens")
            assertTrue(store.state.value.alwaysRemovedSeen)
            first.viewModel.onAlwaysRemovedToggled()
            advanceUntilIdle()
            assertFalse(first.ready().alwaysRemovedOpen)

            val later = export(settingsStore = store)
            assertFalse(later.ready().alwaysRemovedOpen, "Folded once seen")
            later.viewModel.onAlwaysRemovedToggled()
            advanceUntilIdle()
            assertTrue(later.ready().alwaysRemovedOpen, "The user can open it any time")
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
            assertTrue(export.drafts.load()!!.hasUnexportedChanges, "A choice is not an edit and not an export")

            // As after a process kill: the draft is read back from its file by a new screen
            val restored = FakeDraftRepository().also { it.save(DraftCodec.decode(DraftCodec.encode(export.drafts.load()!!))!!) }
            val again = export(given = restored)
            assertEquals(ExportFormat.Webp, again.ready().format)
            assertEquals(70, again.ready().quality)
        }

    @Test
    fun aFailedWriteStaysUntilDismissedKeepsTheDraftAndCanBeRetried() =
        runTest(dispatcher) {
            val export = export()
            export.saver.results += SaveResult.Failed(ExportFailure.StorageFull)
            saveAndSettle(export)

            val failure = UserMessage(MessageKey.SaveFailed, kind = MessageKind.Sticky, reason = ExportFailure.StorageFull)
            assertEquals(failure, export.ready().userMessage)
            assertTrue(export.drafts.load()!!.hasUnexportedChanges, "The draft is kept until a save succeeds")
            assertTrue(export.cache.files.isEmpty())
            assertEquals(Availability.Available, export.ready().save, "Save copy can be tried again")

            saveAndSettle(export)
            assertEquals(MessageKey.SavedTo, export.ready().userMessage?.key)
            assertFalse(export.drafts.load()!!.hasUnexportedChanges)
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
            assertTrue(export.drafts.load()!!.hasUnexportedChanges)
        }

    @Test
    fun anEditDuringASaveKeepsTheChangesUnexported() =
        runTest(dispatcher) {
            val export = export()
            val gate = CompletableDeferred<Unit>()
            export.encoder.gates += gate
            export.viewModel.onSaveClicked()
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ExportRunning), export.ready().save)

            // The editor undid a step while the file was encoding
            export.autosaver.update { it.copy(history = it.history.undo()) }
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(MessageKey.SavedTo, export.ready().userMessage?.key)
            assertTrue(export.drafts.load()!!.hasUnexportedChanges)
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
    fun warningsCountHiddenAndReviewLayersAndAskTheEditor() =
        runTest(dispatcher) {
            val export = export(draft = Draft(jpeg, history(hidden = 1, inReview = 2), hasUnexportedChanges = true))
            assertEquals(1, export.ready().hiddenLayerCount)
            assertEquals(2, export.ready().reviewLayerCount)

            export.viewModel.onShowHiddenLayersClicked()
            advanceUntilIdle()
            assertEquals(EditorRequest.ShowHiddenLayers, export.ready().editorRequest)
            export.viewModel.onEditorRequestHandled()
            export.viewModel.onReviewTemplateLayersClicked()
            advanceUntilIdle()
            assertEquals(EditorRequest.ReviewTemplateLayers, export.ready().editorRequest)

            saveAndSettle(export)
            assertEquals(MessageKey.SavedTo, export.ready().userMessage?.key, "The warnings never block a save")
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
            assertTrue(handOff.path in export.cache.files, "The file stays until the image closes")
            assertTrue(export.saver.requests.isEmpty())
            assertEquals(Availability.Unavailable(UnavailableReason.ExportRunning), export.ready().copy)

            export.viewModel.onHandOffResult(HandOffResult.ChooserOpened)
            advanceUntilIdle()
            assertNull(export.ready().handOff)
            assertEquals(Availability.Available, export.ready().share, "An open share sheet blocks nothing")
            assertTrue(export.drafts.load()!!.hasUnexportedChanges, "The share sheet may still close with no app picked")
            export.viewModel.onShareTargetChosen()
            advanceUntilIdle()
            assertFalse(export.drafts.load()!!.hasUnexportedChanges)

            export.autosaver.update { it.copy(hasUnexportedChanges = true) }
            export.viewModel.onShareTargetChosen()
            advanceUntilIdle()
            assertTrue(export.drafts.load()!!.hasUnexportedChanges, "A second callback for one share changes nothing")

            export.viewModel.onCopyClicked()
            advanceUntilIdle()
            assertEquals(HandOffKind.Copy, export.ready().handOff?.kind)
            export.viewModel.onHandOffResult(HandOffResult.Failed)
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.CopyFailed, kind = MessageKind.Sticky), export.ready().userMessage)
            assertTrue(export.drafts.load()!!.hasUnexportedChanges)

            export.viewModel.onCopyClicked()
            advanceUntilIdle()
            export.viewModel.onHandOffResult(HandOffResult.Delivered)
            advanceUntilIdle()
            assertFalse(export.drafts.load()!!.hasUnexportedChanges, "A copy is on the clipboard once handed over")
        }

    @Test
    fun aShareSheetClosedWithNoAppPickedKeepsTheChangesUnexported() =
        runTest(dispatcher) {
            val export = export()
            export.viewModel.onShareClicked()
            advanceUntilIdle()
            export.viewModel.onHandOffResult(HandOffResult.ChooserOpened)
            advanceUntilIdle()
            assertTrue(export.drafts.load()!!.hasUnexportedChanges)
            assertTrue(
                export.autosaver.draft.value!!
                    .hasUnexportedChanges,
                "Closing the image still asks first",
            )
        }

    @Test
    fun aDraftThatIsGoneFailsTheScreen() =
        runTest(dispatcher) {
            val export = export(given = FakeDraftRepository())
            assertEquals(ExportUiState.Failed(ExportLoadFailure.DraftNotFound), export.viewModel.uiState.value)
        }
}
