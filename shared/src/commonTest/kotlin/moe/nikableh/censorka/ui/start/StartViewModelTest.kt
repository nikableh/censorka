package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Event
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.crash.CrashReport
import moe.nikableh.censorka.data.crash.FakeCrashReportRepository
import moe.nikableh.censorka.data.crash.FakeProcessExits
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.image.FakePhotoCaptures
import moe.nikableh.censorka.data.image.FakePhotoDecoder
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.id.CountingIds
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StartViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.startViewModel(
        drafts: FakeDraftRepository,
        decoder: FakePhotoDecoder = FakePhotoDecoder(),
        crashReports: FakeCrashReportRepository = FakeCrashReportRepository(),
        cache: FakeExportCache = FakeExportCache(),
        exits: FakeProcessExits = FakeProcessExits(),
        importer: FakeSourceImporter = FakeSourceImporter(),
        autosaver: Autosaver = Autosaver(drafts, backgroundScope),
        savedState: SavedStateHandle = SavedStateHandle(),
        captures: FakePhotoCaptures = FakePhotoCaptures(importer),
    ): StartViewModel =
        StartViewModel(
            savedState,
            drafts,
            ImageOpener(importer, decoder, drafts, autosaver, CountingIds()),
            autosaver,
            crashReports,
            cache,
            captures,
            exits,
        )

    private fun oneStroke(): History {
        val start = History.start(Document(ImageSize(10, 10)))
        val (document, layer) =
            start.document.addLayer(
                LayerShape.Stroke.single(listOf(Point(1f, 1f), Point(5f, 1f)), 2f, EndCaps.Round).withStyle(RedactionStyle.Solid()),
            )
        return start.record(HistoryLabel.AddStroke(layer.ref), document)
    }

    private suspend fun oneDraft() =
        FakeDraftRepository().also { it.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true)) }

    private val oneStrokeCard = DraftCard.Restore(1, DraftPreview(oneStroke().document, DraftFiles("/drafts/draft")))

    @Test
    fun aNativeCrashOrHangOfTheLastProcessShowsTheCrashCardOnce() =
        runTest(dispatcher) {
            val reports = FakeCrashReportRepository()
            val exits = FakeProcessExits("Native crash")
            val viewModel = startViewModel(FakeDraftRepository(), crashReports = reports, exits = exits)
            val collector = backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.crashCard)
            assertEquals(CrashReport("Native crash"), reports.report.value)

            collector.cancel()
            advanceTimeBy(10_000)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(1, exits.reads, "A second subscription reads the exit records again")
        }

    @Test
    fun withNoUnseenExitTheHandlerReportStays() =
        runTest(dispatcher) {
            val reports = FakeCrashReportRepository(CrashReport("java.lang.IllegalStateException"))
            val viewModel = startViewModel(FakeDraftRepository(), crashReports = reports, exits = FakeProcessExits(null))
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(CrashReport("java.lang.IllegalStateException"), reports.report.value)
            assertTrue(viewModel.uiState.value.crashCard)
        }

    @Test
    fun choosingAnImageOpensTheEditorOnceTheDraftIsSaved() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(Availability.Available, viewModel.uiState.value.openImage)
            assertEquals(
                0,
                drafts
                    .load()!!
                    .history.document.layers.size,
            )

            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.openEditor)
        }

    @Test
    fun anOpenedImageShowsNoCardUntilStartIsShownAgain() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val viewModel = startViewModel(drafts)
            val cards = mutableListOf<DraftCard?>()
            backgroundScope.launch { viewModel.uiState.collect { cards += it.draftCard } }
            viewModel.onShown()

            viewModel.onImageChosen(FakeSourceImporter.URI)
            // A share arriving with the first frame shows Start while the image opens
            viewModel.onShown()
            advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.openEditor)
            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertTrue(cards.all { it == null }, "No card while the editor opens over Start: $cards")

            // Back, or a back gesture that starts to uncover Start
            viewModel.onShown()
            advanceUntilIdle()
            assertEquals(0, (viewModel.uiState.value.draftCard as DraftCard.Restore).layerCount)
        }

    @Test
    fun anImageThatFailsToOpenLeavesTheOldCard() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = false))
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onShown()

            viewModel.onImageChosen("content://images/gone")
            advanceUntilIdle()

            assertEquals(1, (viewModel.uiState.value.draftCard as DraftCard.Restore).layerCount)
        }

    @Test
    fun restoreKeepsTheCardItWasTappedOn() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true))
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onShown()

            viewModel.onRestoreClicked()
            advanceUntilIdle()
            viewModel.onEditorOpened()
            advanceUntilIdle()

            assertEquals(1, (viewModel.uiState.value.draftCard as DraftCard.Restore).layerCount)
        }

    @Test
    fun aShareWhileAnImageIsOpeningOpensAfterItWithNoSheetBetween() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val gate = CompletableDeferred<Unit>()
            drafts.gates += gate
            val importer = FakeSourceImporter().apply { images[SECOND_URI] = images.getValue(FakeSourceImporter.URI) }
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.openImage)
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.pasteImage)

            viewModel.onImageShared(SECOND_URI)
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.userMessage)
            assertEquals(null, viewModel.uiState.value.waitingImage)

            // The autosaver writes on the background scope, which advanceUntilIdle alone does not run
            viewModel.uiState.test {
                gate.complete(Unit)
                runCurrent()
                advanceUntilIdle()
                val states = cancelAndConsumeRemainingEvents().mapNotNull { (it as? Event.Item)?.value }
                assertTrue(states.all { it.waitingImage == null }, "The sheet showed between the two opens")
            }
            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(listOf(FakeSourceImporter.URI, SECOND_URI), importer.opened)
            assertEquals(null, viewModel.uiState.value.waitingImage)
        }

    @Test
    fun aDraftThatCannotBeReplacedSaysSo() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = false))
            drafts.failDeletes = true
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
            assertNull(viewModel.uiState.value.openEditor)
        }

    @Test
    fun anImageThatDoesNotDecodeSaysSoAndStays() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository(), FakePhotoDecoder(size = null))
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.openEditor)
            assertEquals(UserMessage(MessageKey.ImageNotSupported, kind = MessageKind.Sticky), state.userMessage)
        }

    @Test
    fun aChosenImageWaitsBesideADraftWithUnexportedChangesUntilReplaceIsPicked() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val kept = oneStroke()
            drafts.save(Draft(SourceInfo("image/png"), kept, hasUnexportedChanges = true))
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.openEditor)
            assertEquals(kept, drafts.load()?.history)

            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(
                emptyList(),
                drafts
                    .load()!!
                    .history.document.layers,
            )
        }

    @Test
    fun aShareWaitsBesideADraftWithUnexportedChangesUntilOpened() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val kept = oneStroke()
            drafts.save(Draft(SourceInfo("image/png"), kept, hasUnexportedChanges = true))
            val importer = FakeSourceImporter()
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertEquals(FakeSourceImporter.URI, viewModel.uiState.value.waitingImage)
            assertNull(viewModel.uiState.value.openEditor)
            assertTrue(importer.opened.isEmpty())
            assertEquals(kept, drafts.load()?.history)

            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(null, viewModel.uiState.value.waitingImage)
            assertEquals(
                0,
                drafts
                    .load()
                    ?.history
                    ?.document
                    ?.layers
                    ?.size,
            )
        }

    @Test
    fun aWaitingShareComesBackWithTheSavedStateAndDoesNotOpenOnItsOwn() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true))
            val savedState = SavedStateHandle()
            val first = startViewModel(drafts, savedState = savedState)
            backgroundScope.launch { first.uiState.collect {} }
            first.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()

            val importer = FakeSourceImporter()
            val restored = startViewModel(drafts, importer = importer, savedState = savedState)
            backgroundScope.launch { restored.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(FakeSourceImporter.URI, restored.uiState.value.waitingImage)
            assertNull(restored.uiState.value.openEditor)
            assertTrue(importer.opened.isEmpty())
        }

    @Test
    fun continuingTheDraftKeepsTheShareWaitingForTheReturn() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true))
            val importer = FakeSourceImporter()
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()
            viewModel.onRestoreClicked()
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(null, viewModel.uiState.value.waitingImage)

            viewModel.onEditorOpened()
            advanceUntilIdle()

            assertEquals(FakeSourceImporter.URI, viewModel.uiState.value.waitingImage)
            assertTrue(importer.opened.isEmpty())
        }

    @Test
    fun dismissingTheSheetDropsTheWaitingShareAndKeepsTheDraft() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val kept = oneStroke()
            drafts.save(Draft(SourceInfo("image/png"), kept, hasUnexportedChanges = true))
            val importer = FakeSourceImporter()
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()
            viewModel.onWaitingImageDismissed()
            advanceUntilIdle()

            assertEquals(null, viewModel.uiState.value.waitingImage)
            assertTrue(importer.opened.isEmpty())
            assertEquals(kept, drafts.load()?.history)
        }

    @Test
    fun aSecondShareTakesThePlaceOfTheWaitingOne() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true))
            val importer = FakeSourceImporter().apply { images[SECOND_URI] = images.getValue(FakeSourceImporter.URI) }
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            viewModel.onImageShared(SECOND_URI)
            advanceUntilIdle()
            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()

            assertEquals(listOf(SECOND_URI), importer.opened)
        }

    @Test
    fun aWaitingShareThatNoLongerReadsGoesAndKeepsTheDraft() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val kept = oneStroke()
            drafts.save(Draft(SourceInfo("image/png"), kept, hasUnexportedChanges = true))
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(SECOND_URI)
            advanceUntilIdle()
            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
            assertEquals(null, viewModel.uiState.value.waitingImage)
            assertEquals(kept, drafts.load()?.history)
        }

    @Test
    fun aDraftThatCannotBeDeletedKeepsTheShareWaiting() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true))
            drafts.failDeletes = true
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()
            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
            assertEquals(FakeSourceImporter.URI, viewModel.uiState.value.waitingImage)
            assertNull(viewModel.uiState.value.openEditor)
        }

    @Test
    fun aSecondShareBeforeTheFirstOpensTakesItsPlace() =
        runTest(dispatcher) {
            val importer = FakeSourceImporter().apply { images[SECOND_URI] = images.getValue(FakeSourceImporter.URI) }
            val viewModel = startViewModel(FakeDraftRepository(), importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(SECOND_URI)
            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(listOf(FakeSourceImporter.URI), importer.opened)
            assertEquals(null, viewModel.uiState.value.waitingImage)
        }

    @Test
    fun aShareOverAnImageLeftWithNoEditWaitsForStartToShowWithItsDraft() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val importer = FakeSourceImporter()
            importer.images["content://images/2"] = "other bytes".encodeUtf8()
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            viewModel.onEditorOpened()

            viewModel.onImageShared("content://images/2")
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.waitingImage, "The sheet showed without the draft it replaces")

            viewModel.onShown()
            advanceUntilIdle()
            assertEquals("content://images/2", viewModel.uiState.value.waitingImage)
            assertEquals(0, (viewModel.uiState.value.draftCard as DraftCard.Restore).layerCount)
            assertEquals(listOf(FakeSourceImporter.URI), importer.opened)
        }

    @Test
    fun aShareReplacesADraftWithNothingUnexported() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = false))
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(
                0,
                drafts
                    .load()
                    ?.history
                    ?.document
                    ?.layers
                    ?.size,
            )
        }

    @Test
    fun aShareWithNoDraftToRestoreOpens() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository().apply { damage() })
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
        }

    @Test
    fun theRestoreCardFollowsAnEditThatKeepsTheLayerCount() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke(), hasUnexportedChanges = true))
            val autosaver = Autosaver(drafts, backgroundScope)
            val viewModel = startViewModel(drafts, autosaver = autosaver)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            // Restore, hide the layer, then back
            val restored = autosaver.load(DRAFT_ID)!!.history
            val layer = restored.document.layers.single()
            val hidden = restored.record(HistoryLabel.Crop, restored.document.updateLayer(layer.id) { it.copy(hidden = true) })
            autosaver.update(DRAFT_ID) { it.copy(history = hidden) }
            autosaver.flush()
            advanceUntilIdle()

            assertEquals(
                DraftCard.Restore(layerCount = 1, preview = DraftPreview(hidden.document, drafts.files(DRAFT_ID))),
                viewModel.uiState.value.draftCard,
            )
        }

    @Test
    fun restoreOpensTheEditor() =
        runTest(dispatcher) {
            val viewModel = startViewModel(oneDraft())
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onRestoreClicked()
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.openEditor)
        }

    @Test
    fun pasteImageFollowsClipboard() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository())
            val noImage = Availability.Unavailable(UnavailableReason.ClipboardHasNoImage)

            viewModel.uiState.test {
                assertEquals(StartUiState(pasteImage = noImage), awaitItem())

                viewModel.onClipboardChanged(hasImage = true)
                assertEquals(StartUiState(pasteImage = Availability.Available), awaitItem())

                viewModel.onClipboardChanged(hasImage = false)
                assertEquals(StartUiState(pasteImage = noImage), awaitItem())
            }
        }

    @Test
    fun pasteSaysAnImageIsOpeningWhateverTheClipboardHolds() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.gates += CompletableDeferred()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.pasteImage)

            viewModel.onClipboardChanged(hasImage = true)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.pasteImage)
        }

    @Test
    fun restorableDraftShowsTheRestoreCardUntilDiscarded() =
        runTest(dispatcher) {
            val viewModel = startViewModel(oneDraft())

            viewModel.uiState.test {
                assertEquals(StartUiState(), awaitItem())
                assertEquals(oneStrokeCard, awaitItem().draftCard)

                viewModel.onDiscardDraftClicked()
                assertEquals(null, awaitItem().draftCard)
            }
        }

    @Test
    fun restoreCardCarriesTheSavedDocumentForItsThumbnail() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            viewModel.onEditorOpened()
            viewModel.onShown()
            advanceUntilIdle()

            val document = drafts.load()!!.history.document
            assertEquals(
                DraftCard.Restore(layerCount = 0, preview = DraftPreview(document, drafts.files(DraftId("id1")))),
                viewModel.uiState.value.draftCard,
            )
        }

    @Test
    fun pasteWithNoImageInTheClipboardSaysSo() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository())
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onClipboardImageMissing()
            advanceUntilIdle()

            assertEquals(UnavailableReason.ClipboardHasNoImage, viewModel.uiState.value.refused)
            assertNull(viewModel.uiState.value.userMessage)
            assertNull(viewModel.uiState.value.openEditor)

            viewModel.onRefusalShown()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.refused)
        }

    @Test
    fun damagedDraftShowsTheDamagedCardUntilDismissed() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository().apply { damage() })

            viewModel.uiState.test {
                assertEquals(StartUiState(), awaitItem())
                assertEquals(DraftCard.Damaged, awaitItem().draftCard)

                viewModel.onDismissDamagedDraftClicked()
                assertEquals(null, awaitItem().draftCard)
            }
        }

    @Test
    fun failedDiscardKeepsTheCardAndSaysSo() =
        runTest(dispatcher) {
            val drafts = oneDraft().apply { failDeletes = true }
            val viewModel = startViewModel(drafts)

            viewModel.uiState.test {
                assertEquals(StartUiState(), awaitItem())
                assertEquals(oneStrokeCard, awaitItem().draftCard)

                viewModel.onDiscardDraftClicked()
                val state = awaitItem()
                assertEquals(oneStrokeCard, state.draftCard)
                assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), state.userMessage)

                viewModel.onUserMessageShown()
                assertEquals(null, awaitItem().userMessage)
            }
        }

    @Test
    fun aCrashReportShowsBesideTheRestoreCardAndNotNowDeletesIt() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val reports = FakeCrashReportRepository(CrashReport("java.lang.IllegalStateException: boom"))
            val viewModel = startViewModel(drafts, crashReports = reports)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.crashCard)
            assertEquals(oneStrokeCard, viewModel.uiState.value.draftCard)

            viewModel.onCrashReportDismissed()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.crashCard)
            assertEquals(oneStrokeCard, viewModel.uiState.value.draftCard)
        }

    @Test
    fun shareReportHandsOverTheTextAndDeletesTheReportOnceAnAppIsPicked() =
        runTest(dispatcher) {
            val reports = FakeCrashReportRepository(CrashReport("trace"))
            val viewModel = startViewModel(FakeDraftRepository(), crashReports = reports)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onShareCrashReportClicked()
            advanceUntilIdle()
            assertEquals("trace", viewModel.uiState.value.shareCrashReport)

            viewModel.onCrashReportShareHandled()
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.shareCrashReport)
            assertTrue(viewModel.uiState.value.crashCard, "The share sheet may close with no app picked, so the report stays")

            viewModel.onCrashReportShareTargetChosen()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.crashCard)
        }

    @Test
    fun aReportThatCannotBeDeletedSaysSo() =
        runTest(dispatcher) {
            val reports = FakeCrashReportRepository(CrashReport("trace")).apply { failDismiss = true }
            val viewModel = startViewModel(FakeDraftRepository(), crashReports = reports)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onCrashReportDismissed()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.crashCard)
            assertEquals(UserMessage(MessageKey.CrashReportNotDeleted, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
        }

    @Test
    fun theExportCacheIsClearedOncePerProcess() =
        runTest(dispatcher) {
            val cache = FakeExportCache()
            val viewModel = startViewModel(FakeDraftRepository(), cache = cache)
            val first = backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            first.cancel()
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(1, cache.clears)
        }

    private companion object {
        const val SECOND_URI = "content://images/2"
    }
}
