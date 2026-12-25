package moe.nikableh.censorka.start

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import kotlinx.coroutines.delay
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.rememberRedactedThumbnail
import moe.nikableh.censorka.shell.OutsideRequest
import moe.nikableh.censorka.ui.ClipboardImageEffect
import moe.nikableh.censorka.ui.IMAGES_ONLY
import moe.nikableh.censorka.ui.PickPhotoWithLocation
import moe.nikableh.censorka.ui.clipboardImageUri
import moe.nikableh.censorka.ui.rememberShareTargetCallback
import moe.nikableh.censorka.ui.start.DraftRow
import moe.nikableh.censorka.ui.start.StartRequest
import moe.nikableh.censorka.ui.start.StartViewModel

@Composable
fun StartRoute(
    outsideRequest: OutsideRequest?,
    onOutsideRequestTake: () -> Unit,
    previewRendering: PreviewRendering,
    onAboutClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onOpenEditor: (DraftId) -> Unit,
    inView: Boolean,
    viewModel: StartViewModel = assistedMetroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A shared image passes through here on its way to the editor, which then reports itself
    val passesThrough = remember { outsideRequest is OutsideRequest.Image }
    ReportDrawnWhen { !passesThrough && state.drafts != null }
    ClipboardImageEffect(onClipboardChange = viewModel::onClipboardChanged)

    val picker =
        rememberLauncherForActivityResult(PickPhotoWithLocation()) { uri ->
            if (uri != null) viewModel.onImageChosen(uri.toString())
        }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), viewModel::onPhotoReturned)
    val currentOnOutsideRequestTake by rememberUpdatedState(onOutsideRequestTake)
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(outsideRequest, windowFocused) {
        when (outsideRequest) {
            null -> {
                return@LaunchedEffect
            }

            is OutsideRequest.Image -> {
                viewModel.onImageChosen(outsideRequest.uri)
            }

            OutsideRequest.PickImage -> {
                picker.launch(IMAGES_ONLY)
            }

            OutsideRequest.PasteImage -> {
                // Android lets only the focused app read the clipboard
                if (!windowFocused) return@LaunchedEffect
                val uri = context.clipboardImageUri()
                if (uri != null) viewModel.onImageChosen(uri.toString()) else viewModel.onClipboardImageMissing()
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
                // Android lets only the focused app read the clipboard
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
    val activity = LocalActivity.current
    LaunchedEffect(state.openEditor) {
        // After back closes the app, Android may keep it drawing for seconds. An editor opened then would never be left
        if (activity?.isFinishing == true) return@LaunchedEffect
        state.openEditor?.takeIf(viewModel::stillOpens)?.let {
            currentOnOpenEditor(it)
            viewModel.onEditorOpened()
        }
    }

    LifecycleStartEffect(viewModel) {
        onStopOrDispose { if (activity?.isChangingConfigurations != true) viewModel.onHidden() }
    }

    val shareTarget = rememberShareTargetCallback(CRASH_REPORT_TARGET_CHOSEN, onTargetPick = viewModel::onCrashReportShareTargetChosen)
    LaunchedEffect(state.shareCrashReport) {
        val report = state.shareCrashReport ?: return@LaunchedEffect
        context.shareReport(report, shareTarget)
        viewModel.onCrashReportShareHandled()
    }

    StartScreen(
        state = state,
        now = rememberNow(state.drafts),
        thumbnail = { rememberRedactedThumbnail(it, previewRendering) },
        actions =
            StartActions(
                onAboutClick = onAboutClick,
                onSettingsClick = onSettingsClick,
                onPasteImageClick = viewModel::onPasteImageClicked,
                onOpenImageClick = viewModel::onOpenImageClicked,
                onTakePhotoClick = viewModel::onTakePhotoClicked,
                onRefusalShow = viewModel::onRefusalShown,
                onDraftClick = viewModel::onDraftClicked,
                onDeleteDraftClick = viewModel::onDeleteDraftClicked,
                onDraftSwipe = viewModel::onDraftSwiped,
                onDeleteConfirm = viewModel::onDeleteConfirmed,
                onDeleteDismiss = viewModel::onDeleteDismissed,
                onShareCrashReportClick = viewModel::onShareCrashReportClicked,
                onDismissCrashReportClick = viewModel::onCrashReportDismissed,
                onUserMessageConsume = viewModel::onUserMessageShown,
                onUserMessageAction = viewModel::onUserMessageAction,
            ),
    )
}

/** The time the rows count from. It moves every minute while the screen shows, and at once when [drafts] change. */
@Composable
private fun rememberNow(drafts: List<DraftRow>?): Long {
    val owner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), drafts, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(DateUtils.MINUTE_IN_MILLIS)
            }
        }
    }
    return now
}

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

private const val CRASH_REPORT_TARGET_CHOSEN = "CRASH_REPORT_TARGET_CHOSEN"
