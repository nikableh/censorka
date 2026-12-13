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
import moe.nikableh.censorka.domain.settings.SaveTarget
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
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** Keeps the colour and strength while kinds are switched, as the editor's sheet does. */
    private var styleMemory = StyleMemory()

    val uiState: StateFlow<SettingsUiState> =
        combine(repository.settings, dialog, userMessage) { settings, dialog, message ->
            SettingsUiState(settings = settings, dialog = dialog, userMessage = message)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun onThemeClicked() = open(SettingsDialog.Theme)

    fun onSnapStepClicked() = open(SettingsDialog.SnapStep)

    fun onDefaultFormatClicked() = open(SettingsDialog.DefaultFormat)

    fun onSaveTargetClicked() = open(SettingsDialog.SaveTarget)

    fun onDefaultStyleClicked() {
        val style = uiState.value.settings.defaultStyle
        styleMemory = styleMemory.remember(style)
        open(SettingsDialog.DefaultStyle(style))
    }

    fun onDefaultBrushClicked() = open(SettingsDialog.DefaultBrush(uiState.value.settings.defaultBrush))

    /** The style and brush sheets write once when they close, as they do in the editor. */
    fun onDialogDismissed() {
        val closing = dialog.value
        dialog.value = null
        when (closing) {
            is SettingsDialog.DefaultStyle -> write { it.copy(defaultStyle = closing.style) }
            is SettingsDialog.DefaultBrush -> write { it.copy(defaultBrush = closing.brush) }
            else -> Unit
        }
    }

    fun onStyleKindSelected(kind: StyleKind) = editStyle { if (it.kind == kind) it else styleMemory.styleOf(kind) }

    fun onStyleStrengthChanged(strength: Float) = editStyle { it.withStrength(strength) }

    fun onStyleColourSelected(rgb: Int) = editStyle { RedactionStyle.Solid(rgb and RGB) }

    fun onCustomColourClicked() = editStyleDialog { it.copy(customColour = customColourDialog(styleMemory.rgb)) }

    fun onCustomColourTextChanged(text: String) =
        editStyleDialog { it.copy(customColour = it.customColour?.withText(text) as? EditorDialog.CustomColour) }

    fun onCustomColourDismissed() = editStyleDialog { it.copy(customColour = null) }

    fun onCustomColourConfirmed() {
        val custom = (dialog.value as? SettingsDialog.DefaultStyle)?.customColour ?: return
        if (!custom.confirm.isAvailable) return
        val rgb = custom.typedRgb()
        onCustomColourDismissed()
        onStyleColourSelected(rgb)
        write { it.copy(recentColours = RecentColours.add(it.recentColours, rgb)) }
    }

    fun onBrushWidthChanged(width: Float) = editBrush { it.copy(width = Brush.coerceWidth(width)) }

    fun onBrushCapsSelected(caps: EndCaps) = editBrush { it.copy(caps = caps) }

    fun onBrushFixedSizeToggled() = editBrush { it.copy(fixedSizeOnScreen = !it.fixedSizeOnScreen) }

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

    private fun editStyleDialog(change: (SettingsDialog.DefaultStyle) -> SettingsDialog.DefaultStyle) =
        dialog.update { if (it is SettingsDialog.DefaultStyle) change(it) else it }

    private fun editStyle(change: (RedactionStyle) -> RedactionStyle) {
        editStyleDialog { it.copy(style = change(it.style)) }
        (dialog.value as? SettingsDialog.DefaultStyle)?.let { styleMemory = styleMemory.remember(it.style) }
    }

    private fun editBrush(change: (Brush) -> Brush) =
        dialog.update { if (it is SettingsDialog.DefaultBrush) it.copy(brush = change(it.brush)) else it }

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
