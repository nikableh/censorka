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
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import moe.nikableh.censorka.di.ExportPreviewViewModelFactory
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.shell.OverlayBackFrame
import moe.nikableh.censorka.ui.export.ExportPreviewViewModel
import moe.nikableh.censorka.ui.export.PreviewImage

/**
 * Export's full screen preview, drawn over Export while it is open, so a drag to close shows Export through the black.
 * [fileName] is the name Export shows, which Save copy gives the file. The ViewModel lives in Export's entry, so
 * [ExportRoute] opens the same one. Both files are decoded while the preview is closed too, so it opens on a picture.
 */
@Composable
fun ExportPreviewRoute(
    draft: DraftId,
    fileName: String,
    previewRendering: PreviewRendering,
    modifier: Modifier = Modifier,
    viewModel: ExportPreviewViewModel = assistedMetroViewModel<ExportPreviewViewModel, ExportPreviewViewModelFactory> { create(draft) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val result = rememberPreviewPicture(state.result, previewRendering)
    val original = rememberPreviewPicture(state.original, previewRendering)
    val back = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(state = back, isBackEnabled = state.open, onBackCompleted = viewModel::onClose)
    AnimatedVisibility(visible = state.open, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        // Kept while the preview fades out, which happens after the state has closed
        var shown by remember { mutableStateOf(state) }
        if (state.open) shown = state
        var comparing by remember { mutableStateOf(false) }
        PaleBarIcons()
        OverlayBackFrame(back, closed = !state.open) {
            ExportPreviewScreen(
                state = shown,
                fileName = fileName,
                comparing = comparing,
                result = result,
                original = original,
                actions = remember(viewModel) { ExportPreviewActions(onCompareChange = { comparing = it }, onClose = viewModel::onClose) },
            )
        }
    }
}

/** Decodes a side's file once it is encoded, sampled to the window, and frees it when the file or Export goes. */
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
