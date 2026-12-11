package moe.nikableh.censorka.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.settings.ThemeMode
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@Inject
class SettingsViewModel(
    private val repository: SettingsRepository,
) : ViewModel() {
    private val dialog = MutableStateFlow<SettingsDialog?>(null)
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    val uiState: StateFlow<SettingsUiState> =
        combine(repository.settings, dialog, userMessage) { settings, dialog, message ->
            SettingsUiState(settings = settings, dialog = dialog, userMessage = message)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun onThemeClicked() = open(SettingsDialog.Theme)

    fun onSnapStepClicked() = open(SettingsDialog.SnapStep)

    fun onDefaultFormatClicked() = open(SettingsDialog.DefaultFormat)

    fun onSaveTargetClicked() = open(SettingsDialog.SaveTarget)

    fun onDialogDismissed() {
        dialog.value = null
    }

    fun onThemeModeSelected(mode: ThemeMode) = choose { it.copy(themeMode = mode) }

    fun onSnapStepSelected(degrees: Int) = choose { it.copy(snapStepDegrees = SnapSteps.coerce(degrees)) }

    fun onDefaultFormatSelected(format: DefaultFormat) = choose { it.copy(defaultFormat = format) }

    fun onSaveTargetSelected(target: SaveTarget) = choose { it.copy(saveTarget = target) }

    fun onHapticTickChanged(enabled: Boolean) = write { it.copy(hapticTickOnSnap = enabled) }

    fun onSnapToLayersChanged(enabled: Boolean) = write { it.copy(snapToLayers = enabled) }

    fun onLoupeChanged(enabled: Boolean) = write { it.copy(loupe = enabled) }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    private fun open(target: SettingsDialog) {
        dialog.value = target
    }

    // A choice in a dialog applies at once and closes it, as the frames show.
    private fun choose(transform: (Settings) -> Settings) {
        dialog.value = null
        write(transform)
    }

    private fun write(transform: (Settings) -> Settings) {
        viewModelScope.launch {
            if (!repository.update(transform)) {
                userMessage.value = UserMessage(MessageKey.SettingsNotSaved, kind = MessageKind.Sticky)
            }
        }
    }
}
