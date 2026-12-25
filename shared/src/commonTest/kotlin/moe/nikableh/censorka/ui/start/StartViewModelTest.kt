package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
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
            ImageOpener(importer, decoder, drafts, autosaver),
            autosaver,
            crashReports,
            cache,
            captures,
            exits,
            CountingIds(),
        )

    private fun oneStroke(): History {
        val start = History.start(Document(ImageSize(10, 10)))
        val (document, layer) =
            start.document.addLayer(
                LayerShape.Stroke.single(listOf(Point(1f, 1f), Point(5f, 1f)), 2f, EndCaps.Round).withStyle(RedactionStyle.Solid()),
            )
        return start.record(HistoryLabel.AddStroke(layer.ref), document)
    }

    private suspend fun oneDraft() = FakeDraftRepository().also { it.save(Draft(SourceInfo("image/png"), oneStroke())) }

    private val oneStrokeRow =
        DraftRow.Restorable(DRAFT_ID, savedAt = 1, layerCount = 1, DraftPreview(oneStroke().document, DraftFiles("/drafts/draft")))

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
    fun anOpenedImageShowsNoRowUntilStartIsShownAgain() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val viewModel = startViewModel(drafts)
            val rows = mutableListOf<List<DraftRow>?>()
            backgroundScope.launch { viewModel.uiState.collect { rows += it.drafts } }
            viewModel.onShown()

            viewModel.onImageChosen(FakeSourceImporter.URI)
            // A share arriving with the first frame shows Start while the image opens
            viewModel.onShown()
            advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.openEditor)
            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertTrue(rows.all { it.isNullOrEmpty() }, "No row while the editor opens over Start: $rows")

            // Back, or a back gesture that starts to uncover Start
            viewModel.onShown()
            advanceUntilIdle()
            val row =
                viewModel.uiState.value.drafts
                    ?.single() as DraftRow.Restorable
            assertEquals(0, row.layerCount)
            assertEquals(DraftPreview(drafts.load()!!.history.document, drafts.files(row.id)), row.preview)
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
    fun aRowFollowsAnEditThatKeepsTheLayerCount() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            drafts.save(Draft(SourceInfo("image/png"), oneStroke()))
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

            val row =
                viewModel.uiState.value.drafts
                    ?.single() as DraftRow.Restorable
            assertEquals(DraftPreview(hidden.document, drafts.files(DRAFT_ID)), row.preview)
        }

    @Test
    fun pasteImageFollowsClipboard() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository())
            val noImage = Availability.Unavailable(UnavailableReason.ClipboardHasNoImage)

            viewModel.uiState.test {
                assertEquals(noImage, awaitItem().pasteImage)
                assertEquals(StartUiState(pasteImage = noImage, drafts = emptyList()), awaitItem())

                viewModel.onClipboardChanged(hasImage = true)
                assertEquals(Availability.Available, awaitItem().pasteImage)

                viewModel.onClipboardChanged(hasImage = false)
                assertEquals(noImage, awaitItem().pasteImage)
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
    fun aCrashReportShowsBesideTheDraftsAndNotNowDeletesIt() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val reports = FakeCrashReportRepository(CrashReport("java.lang.IllegalStateException: boom"))
            val viewModel = startViewModel(drafts, crashReports = reports)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.crashCard)
            assertEquals(listOf<DraftRow>(oneStrokeRow), viewModel.uiState.value.drafts)

            viewModel.onCrashReportDismissed()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.crashCard)
            assertEquals(listOf<DraftRow>(oneStrokeRow), viewModel.uiState.value.drafts)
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
    fun theFilesShareAndCopyHandedOutGoWhenTheNextImageOpens() =
        runTest(dispatcher) {
            val cache = FakeExportCache()
            val viewModel = startViewModel(oneDraft(), cache = cache)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            val copied = assertNotNull(cache.newFile("image-7f3a.jpg"))

            // Start is shown again after Home or back, and the copy still has to paste
            viewModel.onShown()
            advanceUntilIdle()
            assertTrue(copied in cache.files)

            viewModel.onDraftClicked(DRAFT_ID)
            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertTrue(cache.files.isEmpty())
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

    @Test
    fun everyDraftIsListedWithTheLastWrittenFirst() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            drafts.damage(DraftId("bad"))
            drafts.save(DraftId("photo"), Draft(SourceInfo("image/png", takenHere = true), oneStroke()))
            val viewModel = startViewModel(drafts)

            viewModel.uiState.test {
                assertNull(awaitItem().drafts, "Not read yet is not the same as none")
                val rows = awaitItem().drafts!!
                assertEquals(listOf("photo", "bad", "draft"), rows.map { it.id.value })
                assertTrue((rows[0] as DraftRow.Restorable).takenHere)
                assertEquals(DraftRow.Damaged(DraftId("bad")), rows[1])
                assertEquals(oneStrokeRow, rows[2])
            }
        }

    @Test
    fun aNewImageLeavesTheOtherDraftsAndAsksNothing() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            drafts.damage(DraftId("bad"))
            val viewModel = startViewModel(drafts)
            val rows = mutableListOf<List<DraftRow>?>()
            backgroundScope.launch { viewModel.uiState.collect { rows += it.drafts } }
            viewModel.onShown()
            advanceUntilIdle()
            rows.clear()

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            val opened = assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(oneStroke(), drafts.load(DRAFT_ID)?.history)
            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertTrue(rows.all { it?.size == 2 }, "The new row flashed while the editor opened: $rows")

            viewModel.onShown()
            advanceUntilIdle()
            assertEquals(
                listOf(opened, DraftId("bad"), DRAFT_ID),
                viewModel.uiState.value.drafts
                    ?.map { it.id },
            )
        }

    @Test
    fun anImageThatFailsToOpenLeavesTheDrafts() =
        runTest(dispatcher) {
            val viewModel = startViewModel(oneDraft())
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onShown()

            viewModel.onImageChosen("content://images/gone")
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
            assertEquals(listOf<DraftRow>(oneStrokeRow), viewModel.uiState.value.drafts)
        }

    @Test
    fun aTapOpensThatDraftAndItsRowStays() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            drafts.save(DraftId("newer"), Draft(SourceInfo("image/png"), oneStroke()))
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onDraftClicked(DRAFT_ID)
            advanceUntilIdle()
            assertEquals(DRAFT_ID, viewModel.uiState.value.openEditor)
            assertEquals(
                2,
                viewModel.uiState.value.drafts
                    ?.size,
            )
        }

    @Test
    fun aShareWhileAnImageIsOpeningOpensAfterItAndTheFirstIsNotKept() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val gate = CompletableDeferred<Unit>()
            drafts.gates += gate
            val importer = FakeSourceImporter().apply { images[SECOND_URI] = images.getValue(FakeSourceImporter.URI) }
            val viewModel = startViewModel(drafts, importer = importer)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.openImage)
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.pasteImage)

            viewModel.onImageChosen(SECOND_URI)
            // The autosaver writes on the background scope, which advanceUntilIdle alone does not run
            gate.complete(Unit)
            runCurrent()
            advanceUntilIdle()

            val opened = assertNotNull(viewModel.uiState.value.openEditor)
            assertEquals(listOf(FakeSourceImporter.URI, SECOND_URI), importer.opened)
            assertEquals(listOf(opened, DRAFT_ID), drafts.listed.map { it.id })
        }

    @Test
    fun aShareBeforeTheEditorShowsTheFirstImageTakesItsPlace() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            val first = viewModel.uiState.value.openEditor

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            val second = assertNotNull(viewModel.uiState.value.openEditor)
            assertNotEquals(first, second)
            assertEquals(listOf(second), drafts.listed.map { it.id })
        }

    @Test
    fun anImagePassedOverNoLongerOpensTheEditor() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository())
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            val first = assertNotNull(viewModel.uiState.value.openEditor)
            assertTrue(viewModel.stillOpens(first))

            // The screen still holds the state from before the share
            viewModel.onImageChosen(FakeSourceImporter.URI)
            assertFalse(viewModel.stillOpens(first))
            advanceUntilIdle()
            assertTrue(viewModel.stillOpens(assertNotNull(viewModel.uiState.value.openEditor)))
        }

    @Test
    fun closingTheAppWhileAnImageOpensLeavesNoCopy() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val decoder = FakePhotoDecoder().apply { gate = CompletableDeferred() }
            val viewModel = startViewModel(drafts, decoder = decoder)
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(1, drafts.sources.size)

            viewModel.viewModelScope.cancel()
            decoder.gate?.complete(Unit)
            runCurrent()
            advanceUntilIdle()

            assertTrue(drafts.sources.isEmpty())
            assertTrue(drafts.listed.isEmpty())
        }

    @Test
    fun anImageTheEditorNeverTookIsNotKeptAndOneItTookIs() =
        runTest(dispatcher) {
            for (taken in listOf(false, true)) {
                val drafts = FakeDraftRepository()
                val viewModel = startViewModel(drafts)
                backgroundScope.launch { viewModel.uiState.collect {} }
                viewModel.onImageChosen(FakeSourceImporter.URI)
                advanceUntilIdle()
                if (taken) viewModel.onEditorOpened()
                advanceUntilIdle()

                viewModel.viewModelScope.cancel()
                advanceUntilIdle()

                assertEquals(if (taken) 1 else 0, drafts.listed.size)
            }
        }

    @Test
    fun whileAnImageOpensNoDraftOpensOrGoes() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            drafts.gates += CompletableDeferred()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            viewModel.onDraftClicked(DRAFT_ID)
            viewModel.onDeleteDraftClicked(DRAFT_ID)
            viewModel.onDraftSwiped(DRAFT_ID)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.userMessage)
            assertNull(viewModel.uiState.value.openEditor)
            assertNull(viewModel.uiState.value.deleteAsked)
        }

    @Test
    fun everyBinAsksAndDeletesOnlyItsOwnDraft() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val bad = DraftId("bad")
            drafts.damage(bad)
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            for ((id, subject) in listOf(DRAFT_ID to DeleteSubject.Draft, bad to DeleteSubject.DamagedDraft)) {
                val before = viewModel.uiState.value.drafts!!
                viewModel.onDeleteDraftClicked(id)
                advanceUntilIdle()
                assertEquals(subject, viewModel.uiState.value.deleteAsked)
                viewModel.onDeleteDismissed()
                advanceUntilIdle()
                assertNull(viewModel.uiState.value.deleteAsked)
                assertEquals(before, viewModel.uiState.value.drafts, "Keep draft changes nothing")

                viewModel.onDeleteDraftClicked(id)
                advanceUntilIdle()
                viewModel.onDeleteConfirmed()
                advanceUntilIdle()
                assertEquals(before.filter { it.id != id }, viewModel.uiState.value.drafts)
            }
        }

    @Test
    fun aDraftThatReadsAgainIsNotAskedAboutAsDamaged() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val readable = drafts.listed.single()
            drafts.damage(DRAFT_ID)
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            assertEquals(listOf<DraftRow>(DraftRow.Damaged(DRAFT_ID)), viewModel.uiState.value.drafts)

            drafts.readsAgainAs = readable
            viewModel.onDeleteDraftClicked(DRAFT_ID)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.deleteAsked)
            assertEquals(listOf<DraftRow>(oneStrokeRow), viewModel.uiState.value.drafts)
        }

    @Test
    fun aFailedDeleteKeepsTheRowAndSaysSo() =
        runTest(dispatcher) {
            val drafts = oneDraft().apply { failDeletes = true }
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onDeleteDraftClicked(DRAFT_ID)
            advanceUntilIdle()
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertEquals(listOf<DraftRow>(oneStrokeRow), viewModel.uiState.value.drafts)
            assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)

            viewModel.onUserMessageShown()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.userMessage)
        }

    private fun swipedMessage(count: Int) = UserMessage(MessageKey.DraftsDeleted, listOf("$count"), action = MessageAction.Undo)

    @Test
    fun aSwipedDraftHidesAtOnceAndGoesWithItsMessage() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onDraftSwiped(DRAFT_ID)
            advanceUntilIdle()
            assertEquals(emptyList(), viewModel.uiState.value.drafts)
            assertEquals(swipedMessage(1), viewModel.uiState.value.userMessage)
            assertNull(viewModel.uiState.value.deleteAsked)
            assertEquals(listOf(DRAFT_ID), drafts.listed.map { it.id }, "A kill now would bring it back")

            viewModel.onUserMessageShown()
            advanceUntilIdle()
            assertEquals(emptyList(), drafts.listed)
            assertEquals(emptyList(), viewModel.uiState.value.drafts)
            assertNull(viewModel.uiState.value.userMessage)
        }

    @Test
    fun undoBringsEverySwipedDraftBack() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val bad = DraftId("bad")
            drafts.damage(bad)
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            val before = viewModel.uiState.value.drafts

            viewModel.onDraftSwiped(DRAFT_ID)
            advanceUntilIdle()
            viewModel.onDraftSwiped(bad)
            advanceUntilIdle()
            assertEquals(swipedMessage(2), viewModel.uiState.value.userMessage)

            viewModel.onUserMessageAction()
            advanceUntilIdle()
            assertEquals(before, viewModel.uiState.value.drafts)
            assertNull(viewModel.uiState.value.userMessage)

            viewModel.onHidden()
            advanceUntilIdle()
            assertEquals(before, viewModel.uiState.value.drafts, "Leaving after Undo deletes nothing")
        }

    @Test
    fun leavingTheScreenDeletesSwipedDraftsEvenAsTheAppCloses() =
        runTest(dispatcher) {
            val drafts = oneDraft()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onDraftSwiped(DRAFT_ID)
            viewModel.onHidden()
            runCurrent()
            viewModel.viewModelScope.cancel()
            advanceUntilIdle()
            assertEquals(emptyList(), drafts.listed)
        }

    @Test
    fun aSwipedDraftThatCannotBeDeletedComesBackAndSaysSo() =
        runTest(dispatcher) {
            val drafts = oneDraft().apply { failDeletes = true }
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.onDraftSwiped(DRAFT_ID)
            advanceUntilIdle()
            viewModel.onUserMessageShown()
            advanceUntilIdle()
            assertEquals(listOf<DraftRow>(oneStrokeRow), viewModel.uiState.value.drafts)
            assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
        }

    private companion object {
        const val SECOND_URI = "content://images/2"
    }
}
