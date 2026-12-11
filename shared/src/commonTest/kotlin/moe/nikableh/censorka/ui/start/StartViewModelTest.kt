package moe.nikableh.censorka.ui.start

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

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

    @Test
    fun pasteImageFollowsClipboard() =
        runTest(dispatcher) {
            val viewModel = StartViewModel(FakeDraftRepository())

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
            val viewModel = StartViewModel(FakeDraftRepository(DraftStatus.Restorable(layerCount = 3)))

            viewModel.uiState.test {
                assertEquals(StartUiState(), awaitItem())
                assertEquals(DraftCard.Restore(layerCount = 3), awaitItem().draftCard)

                viewModel.onDiscardDraftClicked()
                assertEquals(null, awaitItem().draftCard)
            }
        }

    @Test
    fun damagedDraftShowsTheDamagedCardUntilDismissed() =
        runTest(dispatcher) {
            val viewModel = StartViewModel(FakeDraftRepository(DraftStatus.Damaged))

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
            val viewModel = StartViewModel(drafts)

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
