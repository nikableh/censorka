package moe.nikableh.censorka.export

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.MainActivity
import moe.nikableh.censorka.R
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.rememberRedactedThumbnail
import moe.nikableh.censorka.ui.export.EditorRequest
import moe.nikableh.censorka.ui.export.ExportHandOff
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.ExportViewModel
import moe.nikableh.censorka.ui.export.HandOffKind
import moe.nikableh.censorka.ui.export.HandOffResult
import moe.nikableh.censorka.ui.rememberShareTargetCallback
import java.io.File

/**
 * Frame 13's route. Show and Review leave Export and hand [onEditorRequest] the request, which the editor applies,
 * since it is the only writer of the document.
 */
@Composable
fun ExportRoute(
    previewRendering: PreviewRendering,
    onBack: () -> Unit,
    onEditorRequest: (EditorRequest) -> Unit,
    viewModel: ExportViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? ExportUiState.Ready
    val context = LocalContext.current
    val thumbnail = rememberRedactedThumbnail(ready?.preview, previewRendering, THUMBNAIL_SIDE)

    ConsentEffect(ready?.pendingConsent?.uri, onResult = viewModel::onConsentResult)
    val shareTarget = rememberShareTargetCallback(SHARE_TARGET_CHOSEN, onTargetPick = viewModel::onShareTargetChosen)
    LaunchedEffect(ready?.handOff) {
        val handOff = ready?.handOff ?: return@LaunchedEffect
        viewModel.onHandOffResult(context.handOff(handOff, shareTarget))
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

    ExportScreen(
        state = state,
        thumbnail = thumbnail,
        actions =
            remember(viewModel, onBack) {
                ExportActions(
                    onBack = onBack,
                    onShowHiddenLayersClick = viewModel::onShowHiddenLayersClicked,
                    onReviewTemplateLayersClick = viewModel::onReviewTemplateLayersClicked,
                    onFormatSelect = viewModel::onFormatSelected,
                    onQualityChange = viewModel::onQualityChanged,
                    onSaveToClick = viewModel::onSaveToClicked,
                    onSaveTargetSelect = viewModel::onSaveTargetSelected,
                    onDialogDismiss = viewModel::onDialogDismissed,
                    onSaveClick = viewModel::onSaveClicked,
                    onOverwriteConfirm = viewModel::onOverwriteConfirmed,
                    onShareClick = viewModel::onShareClicked,
                    onCopyClick = viewModel::onCopyClicked,
                    onUserMessageShown = viewModel::onUserMessageShown,
                    onUserMessageAction = viewModel::onUserMessageActionClicked,
                )
            },
    )
}

/**
 * Launches Android's consent dialog for [uri] once. The URI it was launched for is saved, so a rotation while the
 * dialog is up does not open a second one, and the result still arrives through the registry.
 */
@Composable
private fun ConsentEffect(
    uri: String?,
    onResult: (granted: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var launchedFor by rememberSaveable { mutableStateOf<String?>(null) }
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            launchedFor = null
            currentOnResult(result.resultCode == Activity.RESULT_OK)
        }
    LaunchedEffect(uri) {
        if (uri == null || launchedFor == uri) return@LaunchedEffect
        val request =
            try {
                MediaStore.createWriteRequest(context.contentResolver, listOf(uri.toUri()))
            } catch (e: IllegalArgumentException) {
                // Not a MediaStore item after all, so there is nothing Android could allow
                currentOnResult(false)
                return@LaunchedEffect
            }
        launchedFor = uri
        launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }
}

/** Hands the encoded file to the share sheet, which reports a picked app to [shareTarget], or to the clipboard. */
private fun Context.handOff(
    handOff: ExportHandOff,
    shareTarget: IntentSender,
): HandOffResult {
    val uri =
        try {
            FileProvider.getUriForFile(this, "$packageName.exports", File(handOff.path))
        } catch (e: IllegalArgumentException) {
            return HandOffResult.Failed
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
                        .createChooser(send, null, shareTarget)
                        // Sharing into Censorka would only reopen the export as a new image
                        .putExtra(
                            Intent.EXTRA_EXCLUDE_COMPONENTS,
                            arrayOf(ComponentName(this, MainActivity::class.java)),
                        )
                startActivity(chooser)
                HandOffResult.ChooserOpened
            } catch (e: ActivityNotFoundException) {
                HandOffResult.Failed
            }
        }

        HandOffKind.Copy -> {
            val clipboard = getSystemService(ClipboardManager::class.java) ?: return HandOffResult.Failed
            clipboard.setPrimaryClip(ClipData.newUri(contentResolver, getString(R.string.export_clip_label), uri))
            HandOffResult.Delivered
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

private const val SHARE_TARGET_CHOSEN = "EXPORT_SHARE_TARGET_CHOSEN"

// The 64 by 86 dp slot at up to 4 pixels a dp
private const val THUMBNAIL_SIDE = 344
