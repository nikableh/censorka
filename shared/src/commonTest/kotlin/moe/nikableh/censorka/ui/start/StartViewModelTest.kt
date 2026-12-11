package moe.nikableh.censorka.ui.start

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
            val viewModel = StartViewModel()

            viewModel.uiState.test {
                assertEquals(StartUiState(showPasteImage = false), awaitItem())

                viewModel.onClipboardChanged(hasImage = true)
                assertEquals(StartUiState(showPasteImage = true), awaitItem())

                viewModel.onClipboardChanged(hasImage = false)
                assertEquals(StartUiState(showPasteImage = false), awaitItem())
            }
        }
}
