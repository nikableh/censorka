package moe.nikableh.censorka.ui.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.settings.ThemeMode

/** App-wide state the activity needs before any screen draws. */
data class ShellUiState(
    /** Null until the settings file has been read. */
    val themeMode: ThemeMode? = null,
)

@Inject
class ShellViewModel(
    repository: SettingsRepository,
) : ViewModel() {
    val uiState: StateFlow<ShellUiState> =
        repository.settings
            .map { it.themeMode }
            .distinctUntilChanged()
            .map { ShellUiState(themeMode = it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShellUiState())
}
