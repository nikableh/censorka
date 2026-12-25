package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import moe.nikableh.censorka.data.draft.FakeDraftRepository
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
                ImageOpener(importer, FakePhotoDecoder(), drafts, autosaver, CountingIds()),
                autosaver,
                FakeCrashReportRepository(),
                FakeExportCache(),
                captures,
                FakeProcessExits(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.onShown()
        advanceUntilIdle()
        return viewModel
    }

    private val StartViewModel.state get() = uiState.value

    private suspend fun keepDraft(
        takenHere: Boolean,
        hasUnexportedChanges: Boolean = true,
    ) {
        val history = History.start(Document(ImageSize(10, 10)))
        drafts.save(Draft(SourceInfo("image/jpeg", takenHere), history, hasUnexportedChanges))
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
    fun aPhotoWaitsBesideADraftWithUnexportedChangesUntilReplaceIsPicked() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()
            val uri = takePhoto(viewModel)

            assertNull(viewModel.state.openEditor)
            assertFalse(drafts.load()!!.source.takenHere, "The draft stays until the user picks Replace")
            assertEquals(uri, viewModel.state.waitingImage)
            assertNull(viewModel.state.userMessage, "A photo that waits has not failed to open")

            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()

            assertNotNull(viewModel.state.openEditor)
            assertTrue(drafts.load()!!.source.takenHere)
            assertNull(viewModel.state.waitingImage)
            assertTrue(captures.photos.isEmpty())
        }

    @Test
    fun keepDraftOpensTheDraftAndKeepsThePhotoWaitingForTheReturn() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()
            val uri = takePhoto(viewModel)

            viewModel.onRestoreClicked()
            advanceUntilIdle()
            assertNotNull(viewModel.state.openEditor)
            assertFalse(drafts.load()!!.source.takenHere)

            viewModel.onEditorOpened()
            viewModel.onShown()
            advanceUntilIdle()
            assertEquals(uri, viewModel.state.waitingImage)
            assertEquals(1, captures.photos.size)
        }

    @Test
    fun dismissingTheSheetAsksBeforeTheWaitingPhotoGoes() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()
            val uri = takePhoto(viewModel)

            viewModel.onWaitingImageDismissed()
            advanceUntilIdle()
            assertTrue(viewModel.state.deletePhotoAsked)
            assertNull(viewModel.state.waitingImage)

            viewModel.onDeletePhotoDismissed()
            advanceUntilIdle()
            assertEquals(uri, viewModel.state.waitingImage, "Keep photo brings the sheet back")

            viewModel.onWaitingImageDismissed()
            viewModel.onDeletePhotoConfirmed()
            advanceUntilIdle()
            assertNull(viewModel.state.waitingImage)
            assertNull(viewModel.state.userMessage)
            assertTrue(captures.photos.isEmpty())
            assertIs<DraftCard.Restore>(viewModel.state.draftCard)
        }

    @Test
    fun aWaitingPhotoComesBackAfterAKill() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val savedState = SavedStateHandle()
            val uri = takePhoto(start(savedState))

            val restored = start(savedState)

            assertEquals(uri, restored.state.waitingImage)
            assertNull(restored.state.userMessage)
            assertNull(restored.state.openEditor)
            assertEquals(1, captures.photos.size)
        }

    @Test
    fun aPhotoReplacesADraftWithNothingUnexported() =
        runTest(dispatcher) {
            keepDraft(takenHere = false, hasUnexportedChanges = false)
            val viewModel = start()
            takePhoto(viewModel)

            assertNotNull(viewModel.state.openEditor)
            assertTrue(drafts.load()!!.source.takenHere)
        }

    @Test
    fun aReplacedPhotoThatDoesNotOpenOffersTryAgain() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()
            takePhoto(viewModel)

            drafts.failSourceWrites = true
            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()

            assertEquals(photoNotOpened, viewModel.state.userMessage)
            assertNull(viewModel.state.waitingImage)
            assertEquals(1, captures.photos.size)
        }

    @Test
    fun aShareWaitsBehindAWaitingPhoto() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()
            val uri = takePhoto(viewModel)

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(uri, viewModel.state.waitingImage)

            viewModel.onWaitingImageOpenClicked()
            advanceUntilIdle()
            assertTrue(drafts.load()!!.source.takenHere)
            assertEquals(FakeSourceImporter.URI, viewModel.state.waitingImage)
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
            assertIs<DraftCard.Restore>(viewModel.state.draftCard)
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
            assertTrue(viewModel.state.deletePhotoAsked)
            assertNull(viewModel.state.userMessage)

            viewModel.onDeletePhotoDismissed()
            advanceUntilIdle()
            assertEquals(photoNotOpened, viewModel.state.userMessage, "Keep photo brings Try again back")

            viewModel.onUserMessageShown()
            viewModel.onDeletePhotoConfirmed()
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
            assertIs<DraftCard.Restore>(viewModel.state.draftCard)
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
    fun anOrdinaryDraftIsNotAskedAboutBeforeThePicker() =
        runTest(dispatcher) {
            keepDraft(takenHere = false)
            val viewModel = start()

            viewModel.onOpenImageClicked()
            advanceUntilIdle()

            assertFalse(viewModel.state.deletePhotoAsked)
            assertEquals(StartRequest.PickImage, viewModel.state.request)
            assertFalse((viewModel.state.draftCard as DraftCard.Restore).takenHere)
        }

    @Test
    fun everyWayInAsksBeforeItReplacesAPhotoTakenHere() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()
            viewModel.onClipboardChanged(hasImage = true)
            assertTrue((viewModel.state.draftCard as DraftCard.Restore).takenHere)

            val ways =
                listOf(
                    viewModel::onOpenImageClicked to StartRequest.PickImage,
                    viewModel::onPasteImageClicked to StartRequest.PasteImage,
                    viewModel::onTakePhotoClicked to StartRequest.TakePhoto(captures.uriOf("photo-1.jpg")),
                )
            ways.forEach { (click, request) ->
                click()
                advanceUntilIdle()
                assertTrue(viewModel.state.deletePhotoAsked)
                assertNull(viewModel.state.request)

                viewModel.onDeletePhotoDismissed()
                advanceUntilIdle()
                assertFalse(viewModel.state.deletePhotoAsked)
                assertNull(viewModel.state.request)

                click()
                advanceUntilIdle()
                viewModel.onDeletePhotoConfirmed()
                advanceUntilIdle()
                assertEquals(request, viewModel.state.request)
                assertTrue(drafts.load()!!.source.takenHere, "The photo stays until another image is there")
                viewModel.onRequestHandled()
            }
        }

    @Test
    fun aPhotoOverOneTakenHereAsksOnlyBeforeTheCamera() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()

            viewModel.onTakePhotoClicked()
            advanceUntilIdle()
            viewModel.onDeletePhotoConfirmed()
            advanceUntilIdle()
            captures.writeTo(assertIs<StartRequest.TakePhoto>(viewModel.state.request).uri)
            viewModel.onRequestHandled()
            viewModel.onPhotoReturned(taken = true)
            advanceUntilIdle()

            assertNull(viewModel.state.waitingImage)
            assertNotNull(viewModel.state.openEditor)
        }

    @Test
    fun anImageChosenOverAPhotoTakenHereAsksOnlyBeforeThePicker() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()

            viewModel.onOpenImageClicked()
            advanceUntilIdle()
            viewModel.onDeletePhotoConfirmed()
            advanceUntilIdle()
            viewModel.onRequestHandled()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertNull(viewModel.state.waitingImage)
            assertNotNull(viewModel.state.openEditor)
        }

    @Test
    fun aChosenImageThatWaitsLetsAPhotoGoThatDidNotOpen() =
        runTest(dispatcher) {
            val viewModel = start()
            failedPhoto(viewModel)
            keepDraft(takenHere = false)

            viewModel.onOpenImageClicked()
            advanceUntilIdle()
            viewModel.onDeletePhotoConfirmed()
            advanceUntilIdle()
            viewModel.onRequestHandled()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertNull(viewModel.state.openEditor)
            assertTrue(captures.photos.isEmpty(), "The user let the photo go for this image")
            assertNull(viewModel.state.userMessage)
        }

    @Test
    fun discardAsksBeforeItDeletesAPhotoTakenHere() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()

            viewModel.onDiscardDraftClicked()
            advanceUntilIdle()
            assertTrue(viewModel.state.deletePhotoAsked)
            assertIs<DraftCard.Restore>(viewModel.state.draftCard)

            viewModel.onDeletePhotoConfirmed()
            advanceUntilIdle()
            assertNull(viewModel.state.draftCard)
            assertNull(drafts.load())
        }

    @Test
    fun pasteWithNoImageSaysSoAndAsksNothing() =
        runTest(dispatcher) {
            keepDraft(takenHere = true)
            val viewModel = start()

            viewModel.onPasteImageClicked()
            advanceUntilIdle()

            assertEquals(UnavailableReason.ClipboardHasNoImage, viewModel.state.refused)
            assertFalse(viewModel.state.deletePhotoAsked)
        }

    @Test
    fun aShareThatComesWhileAPhotoOpensWaitsBesideIt() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val viewModel = start()
            captures.writeTo(openCamera(viewModel))
            drafts.gates += gate
            viewModel.onPhotoReturned(taken = true)
            advanceUntilIdle()

            viewModel.onImageShared(FakeSourceImporter.URI)
            advanceUntilIdle()
            gate.complete(Unit)
            runCurrent()
            advanceUntilIdle()

            assertEquals(FakeSourceImporter.URI, viewModel.state.waitingImage)
            assertNull(viewModel.state.openEditor)
            assertTrue(drafts.load()!!.source.takenHere)
        }
}
