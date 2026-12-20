package moe.nikableh.censorka.start

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import moe.nikableh.censorka.R
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.rememberRedactedThumbnail
import moe.nikableh.censorka.shell.OutsideRequest
import moe.nikableh.censorka.ui.rememberShareTargetCallback
import moe.nikableh.censorka.ui.start.DraftCard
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
    viewModel: StartViewModel = assistedMetroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A shared image passes through here on its way to the editor, which then reports itself, unless it waits in its sheet
    val passesThrough = remember { outsideRequest is OutsideRequest.Image }
    ReportDrawnWhen { !passesThrough || state.waitingShare != null }
    ClipboardImageEffect(onClipboardChange = viewModel::onClipboardChanged)

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            // The import copies the image at once, so the picker's grant does not have to outlive this process
            if (uri != null) viewModel.onImageChosen(uri.toString())
        }
    // The shortcut opens the picker over the start screen before its draft card is in sight, so the image waits as a
    // share does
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
    val sharedThumbnail by produceState<ImageBitmap?>(null, state.waitingShare) {
        value = null
        val share = state.waitingShare ?: return@produceState
        value = previewRendering.decodeShared(context.contentResolver, share, THUMBNAIL_SIDE)?.asImageBitmap()
    }

    StartScreen(
        state = state,
        restoreThumbnail = thumbnail,
        sharedThumbnail = sharedThumbnail,
        actions =
            StartActions(
                onAboutClick = onAboutClick,
                onSettingsClick = onSettingsClick,
                onPasteImageClick = {
                    val uri = context.clipboardImageUri()
                    if (uri != null) viewModel.onImageChosen(uri.toString()) else viewModel.onClipboardImageMissing()
                },
                onOpenImageClick = { picker.launch(IMAGES_ONLY) },
                onRestoreDraftClick = viewModel::onRestoreClicked,
                onDiscardDraftClick = viewModel::onDiscardDraftClicked,
                onDismissDamagedDraftClick = viewModel::onDismissDamagedDraftClicked,
                onOpenSharedImageClick = viewModel::onSharedImageOpenClicked,
                onDismissSharedImageClick = viewModel::onSharedImageDismissed,
                onShareCrashReportClick = viewModel::onShareCrashReportClicked,
                onDismissCrashReportClick = viewModel::onCrashReportDismissed,
                onUserMessageConsume = viewModel::onUserMessageShown,
            ),
    )
}

// Reads the clip itself, which shows Android's paste toast. Only Paste image, the button or its shortcut, gets here.
private fun Context.clipboardImageUri(): Uri? {
    val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return null
    if (!clip.description.hasMimeType(IMAGE_TYPE) || clip.itemCount == 0) return null
    // A file URI from another app could point into this app's own storage
    return clip.getItemAt(0).uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
}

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

// The 70 dp of frame 15's slot and the 96 dp of the shared image sheet's, at up to 4 pixels a dp
private const val THUMBNAIL_SIDE = 512

@Composable
private fun ClipboardImageEffect(onClipboardChange: (hasImage: Boolean) -> Unit) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val currentOnChange by rememberUpdatedState(onClipboardChange)

    // Reading only the description gives the MIME type without the clip, so Android shows no paste toast
    fun report() = currentOnChange(clipboard.primaryClipDescription?.hasMimeType(IMAGE_TYPE) == true)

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
