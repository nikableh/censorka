package moe.nikableh.censorka.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RecentColours
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.settings.ThemeMode
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.StyleMemory
import moe.nikableh.censorka.ui.editor.customColourDialog
import moe.nikableh.censorka.ui.editor.typedRgb
import moe.nikableh.censorka.ui.editor.withStrength
import moe.nikableh.censorka.ui.editor.withText
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@Inject
class SettingsViewModel(
    private val repository: SettingsRepository,
) : ViewModel() {
    private val dialog = MutableStateFlow<SettingsDialog?>(null)

    /** Set by "Got it", so the hint stays hidden if the write fails. */
    private val styleHintDismissed = MutableStateFlow(false)
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** Keeps the colour and strengths while kinds are switched, as the editor's sheet does. Set when the sheet opens. */
    private var styleMemory = StyleMemory()

    val uiState: StateFlow<SettingsUiState> =
        combine(repository.settings, dialog, styleHintDismissed, userMessage) { settings, dialog, hintDismissed, message ->
            SettingsUiState(
                settings = settings,
                dialog = dialog,
                showStyleHint = !(hintDismissed || settings.styleHintDismissed),
                userMessage = message,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun onThemeClicked() = open(SettingsDialog.Theme)

    fun onSnapStepClicked() = open(SettingsDialog.SnapStep)

    fun onDefaultFormatClicked() = open(SettingsDialog.DefaultFormat)

    fun onRedactionStyleClicked() {
        val settings = uiState.value.settings
        styleMemory = StyleMemory.of(settings)
        open(SettingsDialog.Style(settings.defaultStyle, settings.defaultBrush))
    }

    /** The Redaction style sheet writes once when it closes, as it does in the editor. */
    fun onDialogDismissed() {
        val closing = dialog.value
        dialog.value = null
        if (closing is SettingsDialog.Style) {
            write { styleMemory.writeTo(it).copy(defaultStyle = closing.style, defaultBrush = closing.brush) }
        }
    }

    fun onStyleKindSelected(kind: StyleKind) = editStyle { if (it.kind == kind) it else styleMemory.styleOf(kind) }

    fun onStyleStrengthChanged(strength: Float) = editStyle { it.withStrength(strength) }

    fun onStyleColourSelected(rgb: Int) = editStyle { RedactionStyle.Solid(rgb and RGB) }

    fun onStyleHintDismissed() {
        styleHintDismissed.value = true
        write { it.copy(styleHintDismissed = true) }
    }

    fun onCustomColourClicked() = editStyleDialog { it.copy(customColour = customColourDialog(styleMemory.rgb)) }

    fun onCustomColourTextChanged(text: String) =
        editStyleDialog { it.copy(customColour = it.customColour?.withText(text) as? EditorDialog.CustomColour) }

    fun onCustomColourDismissed() = editStyleDialog { it.copy(customColour = null) }

    fun onCustomColourConfirmed() {
        val custom = (dialog.value as? SettingsDialog.Style)?.customColour ?: return
        if (!custom.confirm.isAvailable) return
        val rgb = custom.typedRgb()
        onCustomColourDismissed()
        onStyleColourSelected(rgb)
        write { it.copy(recentColours = RecentColours.add(it.recentColours, rgb)) }
    }

    fun onBrushSizeChanged(percent: Float) = editBrush { it.copy(sizePercent = Brush.coerceSize(percent)) }

    fun onBrushCapsSelected(caps: EndCaps) = editBrush { it.copy(caps = caps) }

    fun onThemeModeSelected(mode: ThemeMode) = choose { it.copy(themeMode = mode) }

    fun onSnapStepSelected(degrees: Int) = choose { it.copy(snapStepDegrees = SnapSteps.coerce(degrees)) }

    fun onDefaultFormatSelected(format: DefaultFormat) = choose { it.copy(defaultFormat = format) }

    fun onHapticTickChanged(enabled: Boolean) = write { it.copy(hapticTickOnSnap = enabled) }

    fun onSnapToLayersChanged(enabled: Boolean) = write { it.copy(snapToLayers = enabled) }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    private fun editStyleDialog(change: (SettingsDialog.Style) -> SettingsDialog.Style) =
        dialog.update { if (it is SettingsDialog.Style) change(it) else it }

    private fun editStyle(change: (RedactionStyle) -> RedactionStyle) {
        editStyleDialog { it.copy(style = change(it.style)) }
        (dialog.value as? SettingsDialog.Style)?.let { styleMemory = styleMemory.remember(it.style) }
    }

    private fun editBrush(change: (Brush) -> Brush) = editStyleDialog { it.copy(brush = change(it.brush)) }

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

private const val RGB = 0xFFFFFF
