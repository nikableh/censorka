package moe.nikableh.censorka.ui.settings

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.ThemeMode
import moe.nikableh.censorka.ui.message.MessageKey
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeSettingsRepository()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun choosingAThemeAppliesItAndClosesTheDialog() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                assertNull(awaitItem().dialog)
                viewModel.onThemeClicked()
                assertEquals(SettingsDialog.Theme, awaitItem().dialog)
                viewModel.onThemeModeSelected(ThemeMode.Dark)
                assertNull(awaitItem().dialog)
                assertEquals(ThemeMode.Dark, awaitItem().settings.themeMode)
            }
        }

    @Test
    fun dismissKeepsTheCurrentValue() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                awaitItem()
                viewModel.onDefaultFormatClicked()
                assertEquals(SettingsDialog.DefaultFormat, awaitItem().dialog)
                viewModel.onDialogDismissed()
                val state = awaitItem()
                assertNull(state.dialog)
                assertEquals(DefaultFormat.SameAsOriginal, state.settings.defaultFormat)
            }
        }

    @Test
    fun aSnapStepOutsideTheListFallsBackToTheDefault() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.onSnapStepSelected(7)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(15, repository.state.value.snapStepDegrees)
            viewModel.onSnapStepSelected(45)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(45, repository.state.value.snapStepDegrees)
        }

    @Test
    fun aFailedWriteShowsAStickyMessage() =
        runTest(dispatcher) {
            repository.failWrites = true
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                awaitItem()
                viewModel.onHapticTickChanged(false)
                assertEquals(MessageKey.SettingsNotSaved, awaitItem().userMessage?.key)
                viewModel.onUserMessageShown()
                assertNull(awaitItem().userMessage)
            }
            assertEquals(true, repository.state.value.hapticTickOnSnap)
        }
}
