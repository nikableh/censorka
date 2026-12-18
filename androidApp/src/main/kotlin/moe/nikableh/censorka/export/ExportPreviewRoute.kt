package moe.nikableh.censorka.export

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.ui.export.ExportPreviewUiState
import moe.nikableh.censorka.ui.export.ExportPreviewViewModel
import moe.nikableh.censorka.ui.export.PreviewImage

/**
 * Export's full screen preview, drawn over Export while it is open, so a drag to close shows Export through the black.
 * [fileName] is the name Export shows, which Save copy gives the file. The ViewModel lives in Export's entry, so
 * [ExportRoute] opens the same one.
 */
@Composable
fun ExportPreviewRoute(
    fileName: String,
    previewRendering: PreviewRendering,
    modifier: Modifier = Modifier,
    viewModel: ExportPreviewViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val open = state as? ExportPreviewUiState.Open
    // Kept while the preview fades out, which happens after the state has closed
    var last by remember { mutableStateOf(open) }
    if (open != null) last = open
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = open != null,
        onBackCompleted = viewModel::onClose,
    )
    AnimatedVisibility(visible = open != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        val shown = last ?: return@AnimatedVisibility
        PaleBarIcons()
        ExportPreviewScreen(
            state = shown,
            fileName = fileName,
            result = rememberPreviewPicture(shown.result, previewRendering),
            original = rememberPreviewPicture(shown.original, previewRendering),
            actions = remember(viewModel) { ExportPreviewActions(onSideSelect = viewModel::onSideSelected, onClose = viewModel::onClose) },
        )
    }
}

/** Decodes a side's file once it is encoded, sampled to the window, and frees it when the file or the preview goes. */
@Composable
private fun rememberPreviewPicture(
    image: PreviewImage,
    previewRendering: PreviewRendering,
): PreviewPicture {
    val path = (image as? PreviewImage.Ready)?.path
    val window = LocalWindowInfo.current.containerSize
    val picture by produceState<PreviewPicture>(PreviewPicture.Loading, path) {
        value = PreviewPicture.Loading
        if (path == null) return@produceState
        val opened = previewRendering.openPicture(path, window)
        value = if (opened == null) PreviewPicture.Unreadable else PreviewPicture.Shown(opened)
        awaitDispose { opened?.close() }
    }
    return picture
}

/** Light status and navigation bar icons over the black, in the light theme too. The icons go back as they were. */
@Composable
private fun PaleBarIcons() {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    DisposableEffect(window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}
