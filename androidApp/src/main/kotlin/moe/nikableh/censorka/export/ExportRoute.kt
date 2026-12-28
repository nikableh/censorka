package moe.nikableh.censorka.export

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import moe.nikableh.censorka.MainActivity
import moe.nikableh.censorka.R
import moe.nikableh.censorka.di.ExportPreviewViewModelFactory
import moe.nikableh.censorka.di.ExportViewModelFactory
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.rememberRedactedThumbnail
import moe.nikableh.censorka.shell.sharedFileUri
import moe.nikableh.censorka.ui.export.EditorRequest
import moe.nikableh.censorka.ui.export.ExportHandOff
import moe.nikableh.censorka.ui.export.ExportPreviewViewModel
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.ExportViewModel
import moe.nikableh.censorka.ui.export.HandOffKind

/**
 * Frame 13's route. Show leaves Export and hand [onEditorRequest] the request, which the editor applies,
 * since it is the only writer of the document. [onHome] goes to the start screen once Home has left the image.
 */
@Composable
fun ExportRoute(
    draft: DraftId,
    previewRendering: PreviewRendering,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onEditorRequest: (EditorRequest) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExportViewModel = assistedMetroViewModel<ExportViewModel, ExportViewModelFactory> { create(draft) },
    previewViewModel: ExportPreviewViewModel =
        assistedMetroViewModel<ExportPreviewViewModel, ExportPreviewViewModelFactory> { create(draft) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? ExportUiState.Ready
    val context = LocalContext.current
    val thumbnail = rememberRedactedThumbnail(ready?.preview, previewRendering)
    // Collected for the whole of Export, which keeps the preview encoding before it opens
    val previewState by previewViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(ready?.handOff) {
        val handOff = ready?.handOff ?: return@LaunchedEffect
        viewModel.onHandOffResult(taken = context.handOff(handOff))
    }
    LaunchedEffect(ready?.openSaved) {
        val uri = ready?.openSaved ?: return@LaunchedEffect
        viewModel.onOpenSavedHandled(opened = context.view(uri))
    }
    val currentOnEditorRequest by rememberUpdatedState(onEditorRequest)
    LaunchedEffect(ready?.editorRequest) {
        val request = ready?.editorRequest ?: return@LaunchedEffect
        viewModel.onEditorRequestHandled()
        currentOnEditorRequest(request)
    }
    val currentOnHome by rememberUpdatedState(onHome)
    LaunchedEffect(ready?.goHome) {
        if (ready?.goHome == true) {
            viewModel.onHomeHandled()
            currentOnHome()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        ExportScreen(
            state = state,
            thumbnail = thumbnail,
            result = previewState.result,
            // Under the preview's black, so a screen reader stays in the preview
            modifier = if (previewState.open) Modifier.clearAndSetSemantics {} else Modifier,
            actions =
                remember(viewModel, previewViewModel, onBack) {
                    ExportActions(
                        onBack = onBack,
                        onHomeClick = viewModel::onHomeClicked,
                        onPreviewClick = previewViewModel::onOpen,
                        onKeepMetadataChange = viewModel::onKeepMetadataChanged,
                        onMetadataRemovedToggle = viewModel::onMetadataRemovedToggled,
                        onShowHiddenLayersClick = viewModel::onShowHiddenLayersClicked,
                        onFormatSelect = viewModel::onFormatSelected,
                        onQualityChange = viewModel::onQualityChanged,
                        onResizeClick = viewModel::onResizeClicked,
                        resize =
                            ResizeActions(
                                onPercentType = viewModel::onResizePercentTyped,
                                onSideType = viewModel::onResizeSideTyped,
                                onKeepRatioChange = viewModel::onResizeRatioKept,
                                onLimitChange = viewModel::onFileLimitChanged,
                                onKilobytesType = viewModel::onFileLimitTyped,
                                onOriginalSizeClick = viewModel::onOriginalSizeClicked,
                                onConfirm = viewModel::onResizeConfirmed,
                                onDismiss = viewModel::onResizeDismissed,
                            ),
                        onSaveClick = viewModel::onSaveClicked,
                        onShareClick = viewModel::onShareClicked,
                        onCopyClick = viewModel::onCopyClicked,
                        onUserMessageShown = viewModel::onUserMessageShown,
                        onUserMessageAction = viewModel::onUserMessageActionClicked,
                    )
                },
        )
        ready?.let { ExportPreviewRoute(draft, it.fileName, previewRendering) }
    }
}

/** Hands the encoded file to the share sheet or to the clipboard. False when neither could take it. */
private fun Context.handOff(handOff: ExportHandOff): Boolean {
    val uri =
        try {
            sharedFileUri(handOff.path)
        } catch (e: IllegalArgumentException) {
            return false
        }
    return when (handOff.kind) {
        HandOffKind.Share -> {
            val send =
                Intent(Intent.ACTION_SEND)
                    .setType(handOff.mimeType)
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The chooser grants only what the clip names, so the URI goes there too
            send.clipData = ClipData.newRawUri(null, uri)
            try {
                val chooser =
                    Intent
                        .createChooser(send, null)
                        // Sharing into Censorka would only reopen the export as a new image
                        .putExtra(
                            Intent.EXTRA_EXCLUDE_COMPONENTS,
                            arrayOf(ComponentName(this, MainActivity::class.java)),
                        )
                startActivity(chooser)
                true
            } catch (e: ActivityNotFoundException) {
                false
            }
        }

        HandOffKind.Copy -> {
            val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
            clipboard.setPrimaryClip(ClipData.newUri(contentResolver, getString(R.string.export_clip_label), uri))
            true
        }
    }
}

/** Open on a saved message. False when no app could view it, or the grant went away since the save. */
private fun Context.view(uri: String): Boolean {
    val intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri.toUri(), IMAGE_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}

private const val IMAGE_TYPE = "image/*"
