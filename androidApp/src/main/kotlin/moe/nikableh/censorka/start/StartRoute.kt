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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.R
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.rememberRedactedThumbnail
import moe.nikableh.censorka.ui.rememberShareTargetCallback
import moe.nikableh.censorka.ui.start.DraftCard
import moe.nikableh.censorka.ui.start.StartViewModel

@Composable
fun StartRoute(
    sharedImage: String?,
    onSharedImageTake: () -> Unit,
    previewRendering: PreviewRendering,
    onAboutClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onOpenEditor: () -> Unit,
    viewModel: StartViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A shared image passes through here on its way to the editor, which then reports itself
    val passesThrough = remember { sharedImage != null }
    ReportDrawnWhen { !passesThrough }
    ClipboardImageEffect(onClipboardChange = viewModel::onClipboardChanged)

    val currentOnSharedImageTaken by rememberUpdatedState(onSharedImageTake)
    LaunchedEffect(sharedImage) {
        if (sharedImage != null) {
            viewModel.onImageChosen(sharedImage)
            currentOnSharedImageTaken()
        }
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

    val picker =
        rememberLauncherForActivityResult(OpenImageDocument()) { uri ->
            if (uri != null) {
                context.keepAccess(uri)
                viewModel.onImageChosen(uri.toString())
            }
        }
    val thumbnail = rememberRedactedThumbnail((state.draftCard as? DraftCard.Restore)?.preview, previewRendering, THUMBNAIL_SIDE)

    StartScreen(
        state = state,
        restoreThumbnail = thumbnail,
        actions =
            StartActions(
                onAboutClick = onAboutClick,
                onSettingsClick = onSettingsClick,
                onPasteImageClick = {
                    val uri = context.clipboardImageUri()
                    if (uri != null) viewModel.onImageChosen(uri.toString()) else viewModel.onClipboardImageMissing()
                },
                onOpenImageClick = { picker.launch(arrayOf(IMAGE_TYPE)) },
                onRestoreDraftClick = viewModel::onRestoreClicked,
                onDiscardDraftClick = viewModel::onDiscardDraftClicked,
                onDismissDamagedDraftClick = viewModel::onDismissDamagedDraftClicked,
                onShareCrashReportClick = viewModel::onShareCrashReportClicked,
                onDismissCrashReportClick = viewModel::onCrashReportDismissed,
                onUserMessageConsume = viewModel::onUserMessageShown,
            ),
    )
}

/**
 * The document picker with a write grant asked up front, so Same folder and Overwrite in milestone 5 can use it.
 * The persistable flag lets the grant outlive this process.
 */
private class OpenImageDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(
        context: Context,
        input: Array<String>,
    ): Intent =
        super.createIntent(context, input).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
        )
}

// Some providers grant read only, and then asking for write as well throws
private fun Context.keepAccess(uri: Uri) {
    val resolver = contentResolver
    try {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    } catch (e: SecurityException) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // The import copies the image at once, so a grant that does not persist still opens it
        }
    }
}

// Reads the clip itself, which shows Android's paste toast. Only a tap on Paste image gets here.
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

private const val CRASH_REPORT_TARGET_CHOSEN = "CRASH_REPORT_TARGET_CHOSEN"

// The 52 by 70 dp slot of frame 15 at up to 4 pixels a dp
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
