package moe.nikableh.censorka.ui.settings

import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.UserMessage

data class SettingsUiState(
    val settings: Settings = Settings(),
    val dialog: SettingsDialog? = null,
    val userMessage: UserMessage? = null,
)

sealed interface SettingsDialog {
    data object Theme : SettingsDialog

    data object SnapStep : SettingsDialog

    data object DefaultFormat : SettingsDialog

    data object SaveTarget : SettingsDialog
}
