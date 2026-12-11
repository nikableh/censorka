package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.CensorkaApplication
import moe.nikableh.censorka.render.PreviewImages
import moe.nikableh.censorka.render.previewMaxSide
import moe.nikableh.censorka.render.renderPreview
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel

@Composable
fun EditorRoute(
    onLeave: () -> Unit,
    viewModel: EditorViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? EditorUiState.Ready
    val app = LocalContext.current.applicationContext as CensorkaApplication
    val window = LocalWindowInfo.current.containerSize
    val maxSide = remember(window) { previewMaxSide(window.width, window.height) }

    val base by produceState<Bitmap?>(null, ready?.sourcePath, maxSide) {
        val path = ready?.sourcePath ?: return@produceState
        val decoded = app.photoDecoder.decode(path, maxSide)
        if (decoded == null) viewModel.onImageUnreadable() else value = decoded
    }
    // The last render stays on screen while the next one runs, so an undo never flashes an empty canvas
    val preview by produceState<PreviewImages?>(null, base, ready?.document) {
        val bitmap = base ?: return@produceState
        val document = ready?.document ?: return@produceState
        value = app.graph.redactionRenderer.renderPreview(document, bitmap, app.dispatchers.compute)
    }
    val images = remember(preview) { preview?.let { EditorImages(it.original.asImageBitmap(), it.redacted.asImageBitmap()) } }
    var comparing by remember { mutableStateOf(false) }
    val viewState = remember { CanvasViewState() }

    // Closing always goes through the ViewModel, even with nothing to confirm, because it deletes the draft
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = ready != null && !ready.closed,
        onBackCompleted = viewModel::onCloseClicked,
    )
    val currentOnLeave by rememberUpdatedState(onLeave)
    LaunchedEffect(ready?.closed) {
        if (ready?.closed == true) {
            viewModel.onClosedHandled()
            currentOnLeave()
        }
    }

    EditorScreen(
        state = state,
        images = images,
        comparing = comparing,
        viewState = viewState,
        actions =
            remember(viewModel) {
                EditorActions(
                    onCloseClick = viewModel::onCloseClicked,
                    onUndoClick = viewModel::onUndoClicked,
                    onRedoClick = viewModel::onRedoClicked,
                    onHistoryClick = viewModel::onHistoryClicked,
                    onHistoryStepClick = viewModel::onHistoryStepClicked,
                    onSheetDismiss = viewModel::onSheetDismissed,
                    onSnapToLayersClick = viewModel::onSnapToLayersToggled,
                    onCloseConfirm = viewModel::onCloseConfirmed,
                    onDialogDismiss = viewModel::onDialogDismissed,
                    onUserMessageShown = viewModel::onUserMessageShown,
                    onCompareChange = { comparing = it },
                    onLeave = { currentOnLeave() },
                )
            },
    )
}
