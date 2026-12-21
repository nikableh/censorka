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
import moe.nikableh.censorka.domain.settings.Settings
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

    @Test
    fun aStyleHintThatFailsToSaveStillHidesWhileSettingsIsOpen() =
        runTest(dispatcher) {
            repository.failWrites = true
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                assertEquals(true, awaitItem().showStyleHint)
                viewModel.onStyleHintDismissed()
                dispatcher.scheduler.advanceUntilIdle()
                val state = expectMostRecentItem()
                assertEquals(false, state.showStyleHint)
                assertEquals(MessageKey.SettingsNotSaved, state.userMessage?.key)
            }
            assertEquals(false, repository.state.value.styleHintDismissed)
        }

    @Test
    fun theStyleIsWrittenOnceWhenItsSheetCloses() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                viewModel.onRedactionStyleClicked()
                viewModel.onStyleColourSelected(0xFFFFFF)
                viewModel.onStyleKindSelected(StyleKind.Blur)
                viewModel.onStyleStrengthChanged(0.5f)
                dispatcher.scheduler.advanceUntilIdle()
                assertEquals(RedactionStyle.Solid(), repository.state.value.defaultStyle)
                assertEquals(SettingsDialog.Style(RedactionStyle.Blur(0.5f), Brush()), expectMostRecentItem().dialog)
                viewModel.onStyleKindSelected(StyleKind.Solid)
                viewModel.onDialogDismissed()
                dispatcher.scheduler.advanceUntilIdle()
                assertEquals(RedactionStyle.Solid(0xFFFFFF), repository.state.value.defaultStyle)
                assertNull(expectMostRecentItem().dialog)
            }
        }

    @Test
    fun theSheetStartsFromWhatTheEditorKeptAndWritesItBack() =
        runTest(dispatcher) {
            repository.state.value =
                Settings(defaultStyle = RedactionStyle.SmartFill, lastColour = 0x123456, blurStrength = 0.2f, pixelateStrength = 0.8f)
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.test {
                awaitItem()
                dispatcher.scheduler.advanceUntilIdle()
                viewModel.onRedactionStyleClicked()
                val shown =
                    listOf(StyleKind.Blur, StyleKind.Pixelate, StyleKind.Solid).map {
                        viewModel.onStyleKindSelected(it)
                        dispatcher.scheduler.advanceUntilIdle()
                        (viewModel.uiState.value.dialog as SettingsDialog.Style).style
                    }
                assertEquals(listOf(RedactionStyle.Blur(0.2f), RedactionStyle.Pixelate(0.8f), RedactionStyle.Solid(0x123456)), shown)
                viewModel.onStyleKindSelected(StyleKind.Blur)
                viewModel.onStyleStrengthChanged(0.5f)
                viewModel.onDialogDismissed()
                dispatcher.scheduler.advanceUntilIdle()
                cancelAndIgnoreRemainingEvents()
            }
            val written = repository.state.value
            assertEquals(RedactionStyle.Blur(0.5f), written.defaultStyle)
            assertEquals(0x123456, written.lastColour)
            assertEquals(0.5f, written.blurStrength)
            assertEquals(0.8f, written.pixelateStrength)
        }

    @Test
    fun aCustomDefaultColourJoinsTheRecentOnes() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.onRedactionStyleClicked()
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
    fun theBrushIsWrittenWhenTheStyleSheetCloses() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(repository)
            viewModel.onRedactionStyleClicked()
            viewModel.onBrushSizeChanged(40f)
            viewModel.onBrushCapsSelected(EndCaps.Flat)
            viewModel.onDialogDismissed()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(Brush(40f, EndCaps.Flat), repository.state.value.defaultBrush)
        }
}
