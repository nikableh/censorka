package moe.nikableh.censorka.start

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import moe.nikableh.censorka.R
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.rememberRedactedThumbnail
import moe.nikableh.censorka.shell.OutsideRequest
import moe.nikableh.censorka.ui.rememberShareTargetCallback
import moe.nikableh.censorka.ui.start.DraftCard
import moe.nikableh.censorka.ui.start.StartRequest
import moe.nikableh.censorka.ui.start.StartViewModel

@Composable
fun StartRoute(
    outsideRequest: OutsideRequest?,
    onOutsideRequestTake: () -> Unit,
    previewRendering: PreviewRendering,
    onAboutClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onOpenEditor: () -> Unit,
    inView: Boolean,
    splashShowing: Boolean,
    viewModel: StartViewModel = assistedMetroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A shared image passes through here on its way to the editor, which then reports itself, unless it waits in its sheet
    val passesThrough = remember { outsideRequest is OutsideRequest.Image }
    ReportDrawnWhen { !passesThrough || state.waitingImage != null }
    ClipboardImageEffect(onClipboardChange = viewModel::onClipboardChanged)

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            // The picker's grant ends with this process. An image that waits in its sheet past that says it could not open
            if (uri != null) viewModel.onImageChosen(uri.toString())
        }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), viewModel::onPhotoReturned)
    // The shortcut opens the picker without asking about a draft with a photo from here, so the image waits as a share
    // does
    val shortcutPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.onImageShared(uri.toString())
        }
    val currentOnOutsideRequestTake by rememberUpdatedState(onOutsideRequestTake)
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(outsideRequest, windowFocused) {
        when (outsideRequest) {
            null -> {
                return@LaunchedEffect
            }

            is OutsideRequest.Image -> {
                viewModel.onImageShared(outsideRequest.uri)
            }

            OutsideRequest.PickImage -> {
                shortcutPicker.launch(IMAGES_ONLY)
            }

            OutsideRequest.PasteImage -> {
                // Android lets only the focused app read the clipboard
                if (!windowFocused) return@LaunchedEffect
                val uri = context.clipboardImageUri()
                if (uri != null) viewModel.onImageShared(uri.toString()) else viewModel.onClipboardImageMissing()
            }
        }
        currentOnOutsideRequestTake()
    }
    LaunchedEffect(state.request, windowFocused) {
        when (val request = state.request) {
            null -> {
                return@LaunchedEffect
            }

            StartRequest.PickImage -> {
                picker.launch(IMAGES_ONLY)
            }

            StartRequest.PasteImage -> {
                // "Delete this photo?" still has the focus as it closes, and only the focused window reads the clipboard
                if (!windowFocused) return@LaunchedEffect
                val uri = context.clipboardImageUri()
                if (uri != null) viewModel.onImageChosen(uri.toString()) else viewModel.onClipboardImageMissing()
            }

            is StartRequest.TakePhoto -> {
                try {
                    camera.launch(request.uri.toUri())
                } catch (e: ActivityNotFoundException) {
                    viewModel.onCameraMissing()
                }
            }
        }
        viewModel.onRequestHandled()
    }
    LaunchedEffect(windowFocused) {
        // A camera app can come or go in Settings while this screen waits
        if (windowFocused) viewModel.onCameraAppChanged(context.hasCameraApp())
    }
    LaunchedEffect(inView) {
        if (inView) viewModel.onShown()
    }
    val currentOnOpenEditor by rememberUpdatedState(onOpenEditor)
    LaunchedEffect(state.openEditor) {
        if (state.openEditor) {
            currentOnOpenEditor()
            viewModel.onEditorOpened()
        }
    }

    val shareTarget = rememberShareTargetCallback(CRASH_REPORT_TARGET_CHOSEN, onTargetPick = viewModel::onCrashReportShareTargetChosen)
    LaunchedEffect(state.shareCrashReport) {
        val report = state.shareCrashReport ?: return@LaunchedEffect
        context.shareReport(report, shareTarget)
        viewModel.onCrashReportShareHandled()
    }

    val thumbnail = rememberRedactedThumbnail((state.draftCard as? DraftCard.Restore)?.preview, previewRendering, THUMBNAIL_SIDE)
    val waitingThumbnail by produceState<ImageBitmap?>(null, state.waitingImage) {
        value = null
        val waiting = state.waitingImage ?: return@produceState
        value = previewRendering.decodeWaiting(context.contentResolver, waiting, THUMBNAIL_SIDE)?.asImageBitmap()
    }

    StartScreen(
        state = state,
        restoreThumbnail = thumbnail,
        waitingThumbnail = waitingThumbnail,
        covered = splashShowing,
        actions =
            StartActions(
                onAboutClick = onAboutClick,
                onSettingsClick = onSettingsClick,
                onPasteImageClick = viewModel::onPasteImageClicked,
                onOpenImageClick = viewModel::onOpenImageClicked,
                onTakePhotoClick = viewModel::onTakePhotoClicked,
                onRefusalShow = viewModel::onRefusalShown,
                onDeletePhotoConfirm = viewModel::onDeletePhotoConfirmed,
                onDeletePhotoDismiss = viewModel::onDeletePhotoDismissed,
                onRestoreDraftClick = viewModel::onRestoreClicked,
                onDiscardDraftClick = viewModel::onDiscardDraftClicked,
                onDismissDamagedDraftClick = viewModel::onDismissDamagedDraftClicked,
                onOpenWaitingImageClick = viewModel::onWaitingImageOpenClicked,
                onDismissWaitingImageClick = viewModel::onWaitingImageDismissed,
                onShareCrashReportClick = viewModel::onShareCrashReportClicked,
                onDismissCrashReportClick = viewModel::onCrashReportDismissed,
                onUserMessageConsume = viewModel::onUserMessageShown,
                onUserMessageAction = viewModel::onUserMessageAction,
            ),
    )
}

// Reads the clip itself, which shows Android's paste toast, only when it holds an image
private fun Context.clipboardImageUri(): Uri? {
    val clipboard = getSystemService(ClipboardManager::class.java)
    if (!clipboard.holdsImage()) return null
    val clip = clipboard.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
    // A file URI from another app could point into this app's own storage
    return clip.getItemAt(0).uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
}

// The description gives the MIME type without the clip, so Android shows no paste toast
private fun ClipboardManager.holdsImage(): Boolean = primaryClipDescription?.hasMimeType(IMAGE_TYPE) == true

// The manifest's queries entry makes the camera app visible to this check
private fun Context.hasCameraApp(): Boolean = Intent(MediaStore.ACTION_IMAGE_CAPTURE).resolveActivity(packageManager) != null

/** Share report on frame 28. The app has no network, so the share sheet is the only way a report leaves. */
private fun Context.shareReport(
    report: String,
    shareTarget: IntentSender,
) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.crash_report_subject))
            .putExtra(Intent.EXTRA_TEXT, report)
    try {
        startActivity(Intent.createChooser(send, null, shareTarget))
    } catch (e: ActivityNotFoundException) {
        // No app takes text, so the report stays for Not now
    }
}

private const val IMAGE_TYPE = "image/*"

private val IMAGES_ONLY = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

private const val CRASH_REPORT_TARGET_CHOSEN = "CRASH_REPORT_TARGET_CHOSEN"

// The 70 dp of frame 15's slot and the 96 dp of the waiting image sheet's, at up to 4 pixels a dp
private const val THUMBNAIL_SIDE = 512

@Composable
private fun ClipboardImageEffect(onClipboardChange: (hasImage: Boolean) -> Unit) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val currentOnChange by rememberUpdatedState(onClipboardChange)

    fun report() = currentOnChange(clipboard.holdsImage())

    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused) report()
    }
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { report() }
        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }
}
