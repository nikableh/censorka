package moe.nikableh.censorka.ui.settings

import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.message.UserMessage

data class SettingsUiState(
    val settings: Settings = Settings(),
    val dialog: SettingsDialog? = null,
    /** The blur and pixelate hint in the style sheet, until "Got it" hides it for good. */
    val showStyleHint: Boolean = true,
    val userMessage: UserMessage? = null,
)

sealed interface SettingsDialog {
    data object Theme : SettingsDialog

    data object SnapStep : SettingsDialog

    data object DefaultFormat : SettingsDialog

    /**
     * The editor's Redaction style sheet, frames 3 and 4, on the style and brush it last used. [customColour] is frame
     * 33 over it.
     */
    data class Style(
        val style: RedactionStyle,
        val brush: Brush,
        val customColour: EditorDialog.CustomColour? = null,
    ) : SettingsDialog
}
