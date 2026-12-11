package moe.nikableh.censorka.ui.start

import app.cash.turbine.test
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
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.image.FakePhotoDecoder
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    ): StartViewModel = StartViewModel(drafts, ImageOpener(FakeSourceImporter(), decoder, drafts, Autosaver(drafts, backgroundScope)))

    @Test
    fun choosingAnImageOpensTheEditorOnceTheDraftIsSaved() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.openEditor)
            assertEquals(Availability.Available, viewModel.uiState.value.openImage)
            assertEquals(
                0,
                drafts
                    .load()!!
                    .history.document.layers.size,
            )

            viewModel.onEditorOpened()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.openEditor)
        }

    @Test
    fun aShareWhileAnImageIsOpeningSaysItWasNotOpened() =
        runTest(dispatcher) {
            val drafts = FakeDraftRepository()
            val gate = CompletableDeferred<Unit>()
            drafts.gates += gate
            val viewModel = startViewModel(drafts)
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.ImageOpening), viewModel.uiState.value.openImage)

            viewModel.onImageChosen("content://images/2")
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.SharedImageNotOpened, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)

            // The autosaver writes on the background scope, which advanceUntilIdle alone does not run
            gate.complete(Unit)
            runCurrent()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.openEditor)
            assertEquals(FakeSourceImporter.URI, drafts.load()!!.source.uri)
        }

    @Test
    fun aDraftThatCannotBeReplacedSaysSo() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository().apply { failDeletes = true })
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
            assertFalse(viewModel.uiState.value.openEditor)
        }

    @Test
    fun anImageThatDoesNotDecodeSaysSoAndStays() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository(), FakePhotoDecoder(size = null))
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.openEditor)
            assertEquals(UserMessage(MessageKey.ImageNotSupported, kind = MessageKind.Sticky), state.userMessage)
        }

    @Test
    fun restoreOpensTheEditor() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository(DraftStatus.Restorable(layerCount = 3)))
            backgroundScope.launch { viewModel.uiState.collect {} }

            viewModel.onRestoreClicked()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.openEditor)
        }

    @Test
    fun pasteImageFollowsClipboard() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository())

            viewModel.uiState.test {
                assertEquals(StartUiState(showPasteImage = false), awaitItem())

                viewModel.onClipboardChanged(hasImage = true)
                assertEquals(StartUiState(showPasteImage = true), awaitItem())

                viewModel.onClipboardChanged(hasImage = false)
                assertEquals(StartUiState(showPasteImage = false), awaitItem())
            }
        }

    @Test
    fun restorableDraftShowsTheRestoreCardUntilDiscarded() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository(DraftStatus.Restorable(layerCount = 3)))

            viewModel.uiState.test {
                assertEquals(StartUiState(), awaitItem())
                assertEquals(DraftCard.Restore(layerCount = 3), awaitItem().draftCard)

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

            val document = drafts.load()!!.history.document
            assertEquals(
                DraftCard.Restore(layerCount = 0, preview = DraftPreview(document, drafts.sourcePath)),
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

            assertEquals(UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky), viewModel.uiState.value.userMessage)
            assertFalse(viewModel.uiState.value.openEditor)
        }

    @Test
    fun damagedDraftShowsTheDamagedCardUntilDismissed() =
        runTest(dispatcher) {
            val viewModel = startViewModel(FakeDraftRepository(DraftStatus.Damaged))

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
            val drafts = FakeDraftRepository(DraftStatus.Restorable(layerCount = 1)).apply { failDeletes = true }
            val viewModel = startViewModel(drafts)

            viewModel.uiState.test {
                assertEquals(StartUiState(), awaitItem())
                assertEquals(DraftCard.Restore(layerCount = 1), awaitItem().draftCard)

                viewModel.onDiscardDraftClicked()
                val state = awaitItem()
                assertEquals(DraftCard.Restore(layerCount = 1), state.draftCard)
                assertEquals(UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky), state.userMessage)

                viewModel.onUserMessageShown()
                assertEquals(null, awaitItem().userMessage)
            }
        }
}
