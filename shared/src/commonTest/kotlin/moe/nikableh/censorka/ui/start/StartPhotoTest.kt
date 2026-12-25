package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.crash.FakeCrashReportRepository
import moe.nikableh.censorka.data.crash.FakeProcessExits
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DRAFT_ID
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.image.FakePhotoCaptures
import moe.nikableh.censorka.data.image.FakePhotoDecoder
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.history.History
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Take photo: the camera app and back, a process killed meanwhile, and the question before the only copy goes. */
@OptIn(ExperimentalCoroutinesApi::class)
class StartPhotoTest {
    private val dispatcher = StandardTestDispatcher()
    private val drafts = FakeDraftRepository()
    private val importer = FakeSourceImporter()
    private val captures = FakePhotoCaptures(importer)
    private val decoder = FakePhotoDecoder()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A second call with the same [savedState] is the app coming back after Android killed it. */
    private fun TestScope.start(savedState: SavedStateHandle = SavedStateHandle()): StartViewModel {
        val autosaver = Autosaver(drafts, backgroundScope)
        val viewModel =
            StartViewModel(
                savedState,
                drafts,
                ImageOpener(importer, decoder, drafts, autosaver),
                autosaver,
                FakeCrashReportRepository(),
                FakeExportCache(),
                captures,
                FakeProcessExits(),
                CountingIds(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.onShown()
        advanceUntilIdle()
        return viewModel
    }

    private val StartViewModel.state get() = uiState.value

    private suspend fun keepDraft(takenHere: Boolean) {
        val history = History.start(Document(ImageSize(10, 10)))
        drafts.save(Draft(SourceInfo("image/jpeg", takenHere), history, hasUnexportedChanges = true))
    }

    /** Take photo up to the camera app being open, and the URI it writes to. */
    private fun TestScope.openCamera(viewModel: StartViewModel): String {
        viewModel.onTakePhotoClicked()
        advanceUntilIdle()
        val uri = assertIs<StartRequest.TakePhoto>(viewModel.state.request).uri
        viewModel.onRequestHandled()
        advanceUntilIdle()
        return uri
    }

    /** Take photo up to being back from the camera app with a photo, and its URI. */
    private fun TestScope.takePhoto(viewModel: StartViewModel): String {
        val uri = openCamera(viewModel)
        captures.writeTo(uri)
        viewModel.onPhotoReturned(taken = true)
        advanceUntilIdle()
        return uri
    }

    /** A photo that came back while its import fails, as with full storage. */
    private fun TestScope.failedPhoto(viewModel: StartViewModel) {
        drafts.failSourceWrites = true
        takePhoto(viewModel)
        drafts.failSourceWrites = false
    }

    private val photoNotOpened = UserMessage(MessageKey.PhotoNotOpened, kind = MessageKind.Sticky, action = MessageAction.TryAgain)

    @Test
    fun theButtonShowsOnlyWithACameraAppAndWaitsForAnOpeningImage() =
        runTest(dispatcher) {
            val viewModel = start()
            assertNull(viewModel.state.takePhoto)

            viewModel.onCameraAppChanged(true)
            advanceUntilIdle()
            assertEquals(Availability.Available, viewModel.state.takePhoto)

            drafts.gates += CompletableDeferred()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.state.takePhoto)
        }

    @Test
    fun aTakenPhotoOpensMarkedAndItsFileGoes() =
        runTest(dispatcher) {
            val viewModel = start()
            takePhoto(viewModel)

            assertNotNull(viewModel.state.openEditor)
            assertTrue(drafts.load()!!.source.takenHere)
            assertTrue(captures.photos.isEmpty(), "The draft has its copy, so the camera's file goes")
        }

    @Test
    fun backingOutOfTheCameraKeepsTheDraftAndDeletesWhatItWrote() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()

            captures.writeTo(openCamera(viewModel))
            viewModel.onPhotoReturned(taken = false)
            advanceUntilIdle()

            assertNull(viewModel.state.openEditor)
            assertNull(viewModel.state.userMessage)
            assertIs<DraftRow.Restorable>(viewModel.state.drafts?.single())
            assertTrue(captures.photos.isEmpty())
        }

    @Test
    fun aPhotoComesBackToAProcessStartedAnew() =
        runTest(dispatcher) {
            val savedState = SavedStateHandle()
            // The camera app writes before the screen is back, so the cleanup of the new process sees the finished photo
            captures.writeTo(openCamera(start(savedState)))
            captures.write("left-by-a-crash.jpg")

            val restored = start(savedState)
            assertNull(restored.state.request, "The camera would open a second time")
            assertEquals(1, captures.photos.size, "Only the photo on its way back stays")

            restored.onPhotoReturned(taken = true)
            advanceUntilIdle()

            assertNotNull(restored.state.openEditor)
            assertTrue(drafts.load()!!.source.takenHere)
            assertTrue(captures.photos.isEmpty())
        }

    @Test
    fun aPhotoNoSavedStateKnowsIsDeleted() =
        runTest(dispatcher) {
            captures.write("left-by-a-crash.jpg")
            start()
            assertTrue(captures.photos.isEmpty())
        }

    @Test
    fun aPhotoThatDoesNotFitIsKeptAndOpensOnTryAgain() =
        runTest(dispatcher) {
            val viewModel = start()
            failedPhoto(viewModel)

            assertEquals(photoNotOpened, viewModel.state.userMessage)
            assertNull(viewModel.state.openEditor)
            assertEquals(1, captures.photos.size)

            viewModel.onUserMessageAction()
            advanceUntilIdle()

            assertNotNull(viewModel.state.openEditor)
            assertNull(viewModel.state.userMessage)
            assertTrue(captures.photos.isEmpty())
        }

    @Test
    fun aPhotoThatDidNotOpenIsStillOfferedAfterAKill() =
        runTest(dispatcher) {
            val savedState = SavedStateHandle()
            failedPhoto(start(savedState))

            val restored = start(savedState)

            assertEquals(photoNotOpened, restored.state.userMessage)
            assertEquals(1, captures.photos.size)
        }

    @Test
    fun dismissingTheMessageAsksBeforeThePhotoGoes() =
        runTest(dispatcher) {
            val viewModel = start()
            failedPhoto(viewModel)

            viewModel.onUserMessageShown()
            advanceUntilIdle()
            assertEquals(DeleteSubject.Photo, viewModel.state.deleteAsked)
            assertNull(viewModel.state.userMessage)

            viewModel.onDeleteDismissed()
            advanceUntilIdle()
            assertEquals(photoNotOpened, viewModel.state.userMessage, "Keep photo brings Try again back")

            viewModel.onUserMessageShown()
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertNull(viewModel.state.userMessage)
            assertTrue(captures.photos.isEmpty())
        }

    @Test
    fun aCameraThatWroteNothingSaysSoAndKeepsTheDraft() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()

            openCamera(viewModel)
            viewModel.onPhotoReturned(taken = true)
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky), viewModel.state.userMessage)
            assertIs<DraftRow.Restorable>(viewModel.state.drafts?.single())
        }

    @Test
    fun aCameraThatDoesNotOpenSaysWhy() =
        runTest(dispatcher) {
            val viewModel = start()

            openCamera(viewModel)
            viewModel.onCameraMissing()
            advanceUntilIdle()
            assertEquals(UnavailableReason.CameraNotOpened, viewModel.state.refused)
            viewModel.onRefusalShown()

            captures.failNewPhotos = true
            viewModel.onTakePhotoClicked()
            advanceUntilIdle()
            assertEquals(UnavailableReason.CameraNotOpened, viewModel.state.refused)
            assertNull(viewModel.state.request)
        }

    @Test
    fun noWayInAsksOrTakesAPhotoAway() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()
            viewModel.onClipboardChanged(hasImage = true)

            val ways =
                listOf(
                    viewModel::onOpenImageClicked to StartRequest.PickImage,
                    viewModel::onPasteImageClicked to StartRequest.PasteImage,
                    viewModel::onTakePhotoClicked to StartRequest.TakePhoto(captures.uriOf("photo-1.jpg")),
                )
            ways.forEach { (click, request) ->
                click()
                advanceUntilIdle()
                assertNull(viewModel.state.deleteAsked)
                assertEquals(request, viewModel.state.request)
                viewModel.onRequestHandled()
                advanceUntilIdle()
            }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertNotNull(viewModel.state.openEditor)
            assertTrue(drafts.load(DRAFT_ID)!!.source.takenHere)
        }

    @Test
    fun theBinAsksBeforeItDeletesAPhotoTakenHere() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()
            assertTrue(assertIs<DraftRow.Restorable>(viewModel.state.drafts?.single()).takenHere)

            viewModel.onDeleteDraftClicked(DRAFT_ID)
            advanceUntilIdle()
            assertEquals(DeleteSubject.Photo, viewModel.state.deleteAsked)
            assertNotNull(drafts.load(DRAFT_ID))

            viewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertEquals(emptyList(), viewModel.state.drafts)
            assertNull(drafts.load(DRAFT_ID))
        }

    @Test
    fun anotherPhotoOrImageLeavesOneThatDidNotOpen() =
        runTest(dispatcher) {
            val viewModel = start()
            failedPhoto(viewModel)
            failedPhoto(viewModel)
            assertEquals(2, captures.photos.size)

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertNotNull(viewModel.state.openEditor)
            viewModel.onEditorOpened()
            viewModel.onShown()
            advanceUntilIdle()
            assertEquals(photoNotOpened, viewModel.state.userMessage)

            // One at a time, each with its own answer
            viewModel.onUserMessageAction()
            advanceUntilIdle()
            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertEquals(1, captures.photos.size)
            assertEquals(photoNotOpened, viewModel.state.userMessage)

            viewModel.onUserMessageShown()
            advanceUntilIdle()
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()
            assertTrue(captures.photos.isEmpty())
            assertNull(viewModel.state.userMessage)
        }

    @Test
    fun aShareThatComesWhileAPhotoOpensFollowsItAndThePhotoStays() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val viewModel = start()
            captures.writeTo(openCamera(viewModel))
            drafts.gates += gate
            viewModel.onPhotoReturned(taken = true)
            advanceUntilIdle()

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            gate.complete(Unit)
            runCurrent()
            advanceUntilIdle()

            val shared = assertNotNull(viewModel.state.openEditor)
            assertFalse(drafts.load(shared)!!.source.takenHere)
            assertEquals(emptyList(), viewModel.state.drafts, "The photo's row flashed before the editor")
            viewModel.onEditorOpened()
            viewModel.onShown()
            advanceUntilIdle()
            assertEquals(listOf(false, true), viewModel.state.drafts?.map { (it as DraftRow.Restorable).takenHere })
        }

    @Test
    fun aPhotoWhoseOpeningTheAppClosedOnIsStillKept() =
        runTest(dispatcher) {
            decoder.gate = CompletableDeferred()
            val viewModel = start()
            takePhoto(viewModel)

            viewModel.viewModelScope.cancel()
            decoder.gate?.complete(Unit)
            runCurrent()
            advanceUntilIdle()

            assertTrue(assertIs<StoredDraft.Restorable>(drafts.listed.single()).takenHere)
        }
}
