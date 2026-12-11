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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.domain.render.SourceSampler
import moe.nikableh.censorka.render.PreviewImages
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.previewMaxSide
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel
import moe.nikableh.censorka.ui.message.MessageKey

/**
 * [leaveRequested] is set while a share waits for the editor to close. The editor then runs its close step as back
 * does, and calls [onLeaveRequestDrop] when the user keeps the image or the draft cannot be deleted.
 */
@Composable
fun EditorRoute(
    previewRendering: PreviewRendering,
    leaveRequested: Boolean,
    onLeave: () -> Unit,
    onLeaveRequestDrop: () -> Unit,
    viewModel: EditorViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? EditorUiState.Ready
    val window = LocalWindowInfo.current.containerSize
    val maxSide = remember(window) { previewMaxSide(window.width, window.height) }

    val base by produceState<Bitmap?>(null, ready?.sourcePath, maxSide) {
        val path = ready?.sourcePath ?: return@produceState
        val decoded = previewRendering.decode(path, maxSide)
        if (decoded == null) viewModel.onImageUnreadable() else value = decoded
    }
    val imageSize = ready?.document?.imageSize
    // One sampler per image keeps smart fill medians across undo and redraws
    val sampler by produceState<SourceSampler?>(null, ready?.sourcePath, imageSize) {
        val path = ready?.sourcePath ?: return@produceState
        val size = imageSize ?: return@produceState
        val opened = previewRendering.openSampler(path, size)
        if (opened == null) viewModel.onImageUnreadable() else value = opened
        awaitDispose { opened?.close() }
    }
    // The last render stays on screen while the next one runs, so an undo never flashes an empty canvas
    val preview by produceState<PreviewImages?>(null, base, sampler, ready?.document) {
        val bitmap = base ?: return@produceState
        val source = sampler ?: return@produceState
        val document = ready?.document ?: return@produceState
        val rendered = previewRendering.render(document, bitmap, source)
        if (rendered == null) viewModel.onImageUnreadable() else value = rendered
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
    val currentOnLeaveRequestDrop by rememberUpdatedState(onLeaveRequestDrop)
    LaunchedEffect(leaveRequested, state::class) {
        if (!leaveRequested) return@LaunchedEffect
        when (state) {
            is EditorUiState.Ready -> viewModel.onCloseClicked()

            // Nothing to export on the failure screen, so it leaves the way its Back button does
            is EditorUiState.Failed -> currentOnLeave()

            EditorUiState.Loading -> Unit
        }
    }
    LaunchedEffect(leaveRequested, ready?.userMessage) {
        if (leaveRequested && ready?.userMessage?.key == MessageKey.DraftNotDeleted) currentOnLeaveRequestDrop()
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
                    onDialogDismiss = {
                        // Keeping the image turns down a share that was waiting for it to close
                        if ((viewModel.uiState.value as? EditorUiState.Ready)?.dialog is EditorDialog.CloseConfirm) {
                            currentOnLeaveRequestDrop()
                        }
                        viewModel.onDialogDismissed()
                    },
                    onUserMessageShown = viewModel::onUserMessageShown,
                    onCompareChange = { comparing = it },
                    onLeave = { currentOnLeave() },
                )
            },
    )
}
