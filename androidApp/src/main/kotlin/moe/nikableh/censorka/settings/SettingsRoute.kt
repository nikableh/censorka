package moe.nikableh.censorka.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.editor.BrushSheetActions
import moe.nikableh.censorka.editor.StyleSheetActions
import moe.nikableh.censorka.ui.settings.SettingsViewModel

@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val actions =
        remember(viewModel, onBack, context) {
            SettingsActions(
                onBack = onBack,
                onThemeClick = viewModel::onThemeClicked,
                onSnapStepClick = viewModel::onSnapStepClicked,
                onDefaultFormatClick = viewModel::onDefaultFormatClicked,
                onSaveTargetClick = viewModel::onSaveTargetClicked,
                onDefaultStyleClick = viewModel::onDefaultStyleClicked,
                onDefaultBrushClick = viewModel::onDefaultBrushClicked,
                style =
                    StyleSheetActions(
                        onKindSelect = viewModel::onStyleKindSelected,
                        onStrengthChange = viewModel::onStyleStrengthChanged,
                        onColourSelect = viewModel::onStyleColourSelected,
                        onCustomColourClick = viewModel::onCustomColourClicked,
                        onEyedropperClick = null,
                    ),
                brush =
                    BrushSheetActions(
                        onWidthChange = viewModel::onBrushWidthChanged,
                        onCapsSelect = viewModel::onBrushCapsSelected,
                        onFixedSizeToggle = viewModel::onBrushFixedSizeToggled,
                    ),
                onCustomColourTextChange = viewModel::onCustomColourTextChanged,
                onCustomColourConfirm = viewModel::onCustomColourConfirmed,
                onCustomColourDismiss = viewModel::onCustomColourDismissed,
                onLanguageClick = { context.openAppLanguageSettings() },
                onThemeModeSelect = viewModel::onThemeModeSelected,
                onSnapStepSelect = viewModel::onSnapStepSelected,
                onDefaultFormatSelect = viewModel::onDefaultFormatSelected,
                onSaveTargetSelect = viewModel::onSaveTargetSelected,
                onHapticTickChange = viewModel::onHapticTickChanged,
                onSnapToLayersChange = viewModel::onSnapToLayersChanged,
                onLoupeChange = viewModel::onLoupeChanged,
                onDialogDismiss = viewModel::onDialogDismissed,
                onUserMessageShown = viewModel::onUserMessageShown,
            )
        }
    SettingsScreen(state = state, actions = actions)
}

// Android keeps the per-app language itself, so the app keeps no copy. Some vendor builds lack the page.
private fun Context.openAppLanguageSettings() {
    val uri = Uri.fromParts("package", packageName, null)
    try {
        startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, uri))
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
    }
}
