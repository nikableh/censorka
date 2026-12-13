package moe.nikableh.censorka.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.settings.ThemeMode
import moe.nikableh.censorka.editor.BrushSheet
import moe.nikableh.censorka.editor.BrushSheetActions
import moe.nikableh.censorka.editor.CustomColourDialog
import moe.nikableh.censorka.editor.StyleSheet
import moe.nikableh.censorka.editor.StyleSheetActions
import moe.nikableh.censorka.editor.capitalized
import moe.nikableh.censorka.editor.text
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.Choice
import moe.nikableh.censorka.ui.ChoiceDialog
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.ListSection
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.PageTopBar
import moe.nikableh.censorka.ui.SwitchRow
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.ValueRow
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.editor.StyleSheetState
import moe.nikableh.censorka.ui.editor.StyleTarget
import moe.nikableh.censorka.ui.pageWidth
import moe.nikableh.censorka.ui.settings.SettingsDialog
import moe.nikableh.censorka.ui.settings.SettingsUiState
import kotlin.math.roundToInt

/** Callbacks of the Settings screen. The Language row is the app's, since it opens a system page. */
data class SettingsActions(
    val onBack: () -> Unit = {},
    val onThemeClick: () -> Unit = {},
    val onSnapStepClick: () -> Unit = {},
    val onDefaultFormatClick: () -> Unit = {},
    val onSaveTargetClick: () -> Unit = {},
    val onDefaultStyleClick: () -> Unit = {},
    val onDefaultBrushClick: () -> Unit = {},
    val onLanguageClick: () -> Unit = {},
    val onThemeModeSelect: (ThemeMode) -> Unit = {},
    val onSnapStepSelect: (Int) -> Unit = {},
    val onDefaultFormatSelect: (DefaultFormat) -> Unit = {},
    val onSaveTargetSelect: (SaveTarget) -> Unit = {},
    val onHapticTickChange: (Boolean) -> Unit = {},
    val onSnapToLayersChange: (Boolean) -> Unit = {},
    val onLoupeChange: (Boolean) -> Unit = {},
    val style: StyleSheetActions = StyleSheetActions(onEyedropperClick = null),
    val brush: BrushSheetActions = BrushSheetActions(),
    val onCustomColourTextChange: (String) -> Unit = {},
    val onCustomColourConfirm: () -> Unit = {},
    val onCustomColourDismiss: () -> Unit = {},
    val onDialogDismiss: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
)

/** Frames 14 to 14d, 42 and 43. */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val scrolled by remember { derivedStateOf { scroll.value > 0 } }
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(message = state.userMessage, hostState = snackbar, onConsume = actions.onUserMessageShown)
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageTopBar(
                title = stringResource(R.string.settings_title),
                onBack = actions.onBack,
                scrolled = scrolled,
                large = true,
            )
        },
        snackbarHost = { MessageHost(snackbar) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .verticalScroll(scroll)
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).union(WindowInsets(bottom = Sizes.bottomInset)),
                    ).pageWidth(WindowInsets.barsAndCutout)
                    .padding(start = Layout.screenMargin, end = Layout.screenMargin, top = Spacing.s8),
            verticalArrangement = Arrangement.spacedBy(Spacing.s24),
        ) {
            SettingsContent(state = state, actions = actions)
        }
    }
    SettingsDialogs(state = state, actions = actions)
}

@Composable
private fun SettingsContent(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    val settings = state.settings
    ListSection(title = stringResource(R.string.settings_section_redaction)) {
        ValueRow(
            title = stringResource(R.string.settings_default_style),
            value = settings.defaultStyle.text().capitalized(),
            position = GroupPosition.First,
            onClick = actions.onDefaultStyleClick,
        )
        ValueRow(
            title = stringResource(R.string.settings_default_brush),
            value =
                stringResource(
                    when (settings.defaultBrush.caps) {
                        EndCaps.Round -> R.string.settings_default_brush_round
                        EndCaps.Flat -> R.string.settings_default_brush_flat
                    },
                    stringResource(R.string.editor_brush_size, settings.defaultBrush.sizePercent.roundToInt()),
                ),
            position = GroupPosition.Last,
            onClick = actions.onDefaultBrushClick,
        )
    }
    ListSection(title = stringResource(R.string.settings_section_ruler)) {
        ValueRow(
            title = stringResource(R.string.settings_snap_step),
            value = stringResource(R.string.settings_snap_step_value, settings.snapStepDegrees),
            position = GroupPosition.First,
            onClick = actions.onSnapStepClick,
        )
        SwitchRow(
            title = stringResource(R.string.settings_haptic_tick),
            checked = settings.hapticTickOnSnap,
            onCheckedChange = actions.onHapticTickChange,
            position = GroupPosition.Middle,
        )
        SwitchRow(
            title = stringResource(R.string.settings_snap_to_layers),
            checked = settings.snapToLayers,
            onCheckedChange = actions.onSnapToLayersChange,
            position = GroupPosition.Last,
        )
    }
    ListSection(title = stringResource(R.string.settings_section_display)) {
        SwitchRow(
            title = stringResource(R.string.settings_loupe),
            supporting = stringResource(R.string.settings_loupe_supporting),
            checked = settings.loupe,
            onCheckedChange = actions.onLoupeChange,
            position = GroupPosition.First,
        )
        ValueRow(
            title = stringResource(R.string.settings_theme),
            value = themeLabel(settings.themeMode),
            position = GroupPosition.Middle,
            onClick = actions.onThemeClick,
        )
        ListRow(
            title = stringResource(R.string.settings_language),
            position = GroupPosition.Last,
            interactionModifier = Modifier.clickable(onClick = actions.onLanguageClick),
        ) {
            TrailingIcon(R.drawable.ic_open_in_new)
        }
    }
    ListSection(title = stringResource(R.string.settings_section_export)) {
        ValueRow(
            title = stringResource(R.string.settings_default_format),
            value = formatLabel(settings.defaultFormat),
            position = GroupPosition.First,
            onClick = actions.onDefaultFormatClick,
        )
        ValueRow(
            title = stringResource(R.string.settings_save_to),
            value = saveTargetLabel(settings.saveTarget),
            position = GroupPosition.Last,
            onClick = actions.onSaveTargetClick,
        )
    }
    ListSection(title = stringResource(R.string.settings_section_privacy)) {
        val alwaysOn = stringResource(R.string.settings_no_network_always_on)
        ListRow(
            title = stringResource(R.string.settings_no_network),
            supporting = stringResource(R.string.settings_no_network_supporting),
            position = GroupPosition.Single,
        ) {
            TrailingIcon(
                icon = R.drawable.ic_verified_user,
                size = IconSizes.large,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { contentDescription = alwaysOn },
            )
        }
    }
}

@Composable
private fun SettingsDialogs(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    val settings = state.settings
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    when (val dialog = state.dialog) {
        SettingsDialog.Theme -> {
            ChoiceDialog(
                title = stringResource(R.string.settings_theme),
                choices = ThemeMode.entries.map { Choice(it, themeLabel(it)) },
                selected = settings.themeMode,
                onSelect = actions.onThemeModeSelect,
                onDismiss = actions.onDialogDismiss,
            )
        }

        SettingsDialog.SnapStep -> {
            ChoiceDialog(
                title = stringResource(R.string.settings_snap_step),
                choices = SnapSteps.all.map { Choice(it, stringResource(R.string.settings_snap_step_value, it)) },
                selected = settings.snapStepDegrees,
                onSelect = actions.onSnapStepSelect,
                onDismiss = actions.onDialogDismiss,
            )
        }

        SettingsDialog.DefaultFormat -> {
            ChoiceDialog(
                title = stringResource(R.string.settings_default_format),
                choices = DefaultFormat.entries.map { Choice(it, formatLabel(it), formatSupporting(it)) },
                selected = settings.defaultFormat,
                onSelect = actions.onDefaultFormatSelect,
                onDismiss = actions.onDialogDismiss,
            )
        }

        SettingsDialog.SaveTarget -> {
            ChoiceDialog(
                title = stringResource(R.string.settings_save_to),
                choices = SaveTarget.entries.map { Choice(it, saveTargetLabel(it), saveTargetSupporting(it)) },
                selected = settings.saveTarget,
                onSelect = actions.onSaveTargetSelect,
                onDismiss = actions.onDialogDismiss,
            )
        }

        is SettingsDialog.DefaultStyle -> {
            StyleSheet(
                state = StyleSheetState(StyleTarget.NewLayers, dialog.style),
                recentColours = settings.recentColours,
                showHint = !hintDismissed,
                actions = actions.style.copy(onHintDismiss = { hintDismissed = true }, onDismiss = actions.onDialogDismiss),
            )
            dialog.customColour?.let {
                CustomColourDialog(it, actions.onCustomColourTextChange, actions.onCustomColourConfirm, actions.onCustomColourDismiss)
            }
        }

        is SettingsDialog.DefaultBrush -> {
            BrushSheet(dialog.brush, actions.brush.copy(onDismiss = actions.onDialogDismiss))
        }

        null -> {
            Unit
        }
    }
}

@Composable
private fun themeLabel(mode: ThemeMode) =
    stringResource(
        when (mode) {
            ThemeMode.System -> R.string.settings_theme_system
            ThemeMode.Light -> R.string.settings_theme_light
            ThemeMode.Dark -> R.string.settings_theme_dark
        },
    )

@Composable
private fun formatLabel(format: DefaultFormat) =
    stringResource(
        when (format) {
            DefaultFormat.SameAsOriginal -> R.string.settings_format_same
            DefaultFormat.Png -> R.string.settings_format_png
            DefaultFormat.Jpeg -> R.string.settings_format_jpeg
            DefaultFormat.Webp -> R.string.settings_format_webp
        },
    )

@Composable
private fun formatSupporting(format: DefaultFormat) =
    stringResource(
        when (format) {
            DefaultFormat.SameAsOriginal -> R.string.settings_format_same_supporting
            DefaultFormat.Png -> R.string.settings_format_png_supporting
            DefaultFormat.Jpeg -> R.string.settings_format_jpeg_supporting
            DefaultFormat.Webp -> R.string.settings_format_webp_supporting
        },
    )

@Composable
private fun saveTargetLabel(target: SaveTarget) =
    stringResource(
        when (target) {
            SaveTarget.Album -> R.string.settings_save_album
            SaveTarget.SameFolder -> R.string.settings_save_same_folder
            SaveTarget.Overwrite -> R.string.settings_save_overwrite
        },
    )

@Composable
private fun saveTargetSupporting(target: SaveTarget) =
    stringResource(
        when (target) {
            SaveTarget.Album -> R.string.settings_save_album_supporting
            SaveTarget.SameFolder -> R.string.settings_save_same_folder_supporting
            SaveTarget.Overwrite -> R.string.settings_save_overwrite_supporting
        },
    )

@Preview(widthDp = 390, heightDp = 844)
@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun SettingsScreenPreview() {
    CensorkaTheme(darkTheme = false) {
        SettingsScreen(state = SettingsUiState(), actions = SettingsActions())
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun SettingsThemeDialogDarkPreview() {
    CensorkaTheme(darkTheme = true) {
        SettingsScreen(state = SettingsUiState(dialog = SettingsDialog.Theme), actions = SettingsActions())
    }
}
