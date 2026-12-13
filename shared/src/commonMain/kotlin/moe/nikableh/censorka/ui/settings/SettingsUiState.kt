package moe.nikableh.censorka.ui.settings

import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.editor.EditorDialog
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

    /** Frame 3's sheet on the style new layers start with. [customColour] is frame 33 over it. */
    data class DefaultStyle(
        val style: RedactionStyle,
        val customColour: EditorDialog.CustomColour? = null,
    ) : SettingsDialog

    /** Frame 4's sheet on the brush the editor starts with. */
    data class DefaultBrush(
        val brush: Brush,
    ) : SettingsDialog
}
