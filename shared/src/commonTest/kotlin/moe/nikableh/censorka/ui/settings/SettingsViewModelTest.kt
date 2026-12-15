package moe.nikableh.censorka.ui.settings

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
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
                viewModel.onLoupeChanged(false)
                assertEquals(MessageKey.SettingsNotSaved, awaitItem().userMessage?.key)
                viewModel.onUserMessageShown()
                assertNull(awaitItem().userMessage)
            }
            assertEquals(true, repository.state.value.loupe)
        }

    @Test
    fun theDefaultStyleIsWrittenOnceWhenItsSheetCloses() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                viewModel.onDefaultStyleClicked()
                viewModel.onStyleColourSelected(0xFFFFFF)
                viewModel.onStyleKindSelected(StyleKind.Blur)
                viewModel.onStyleStrengthChanged(0.5f)
                dispatcher.scheduler.advanceUntilIdle()
                assertEquals(RedactionStyle.Solid(), repository.state.value.defaultStyle)
                assertEquals(SettingsDialog.DefaultStyle(RedactionStyle.Blur(0.5f)), expectMostRecentItem().dialog)
                viewModel.onStyleKindSelected(StyleKind.Solid)
                viewModel.onDialogDismissed()
                dispatcher.scheduler.advanceUntilIdle()
                assertEquals(RedactionStyle.Solid(0xFFFFFF), repository.state.value.defaultStyle)
                assertNull(expectMostRecentItem().dialog)
            }
        }

    @Test
    fun aCustomDefaultColourJoinsTheRecentOnes() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.onDefaultStyleClicked()
            viewModel.onCustomColourClicked()
            viewModel.onCustomColourTextChanged("12")
            viewModel.onCustomColourConfirmed()
            viewModel.onCustomColourTextChanged("#1C2B3A")
            viewModel.onCustomColourConfirmed()
            viewModel.onDialogDismissed()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(0x1C2B3A), repository.state.value.defaultStyle)
            assertEquals(listOf(0x1C2B3A), repository.state.value.recentColours)
        }

    @Test
    fun theDefaultBrushIsWrittenWhenItsSheetCloses() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.onDefaultBrushClicked()
            viewModel.onBrushWidthChanged(40f)
            viewModel.onBrushCapsSelected(EndCaps.Flat)
            viewModel.onBrushFixedSizeToggled()
            viewModel.onDialogDismissed()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(Brush(40f, EndCaps.Flat, fixedSizeOnScreen = true), repository.state.value.defaultBrush)
        }
}
