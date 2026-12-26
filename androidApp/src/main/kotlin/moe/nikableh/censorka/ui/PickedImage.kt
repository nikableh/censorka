package moe.nikableh.censorka.ui

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo

val IMAGES_ONLY = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

/**
 * The photo picker for the image to edit. It asks for the photo's location too, which the picker otherwise clears, so
 * Export can keep it. Android versions that do not know the request ignore it.
 */
class PickPhotoWithLocation : ActivityResultContracts.PickVisualMedia() {
    // The name is a plain string, so it needs no version check
    @SuppressLint("InlinedApi")
    override fun createIntent(
        context: Context,
        input: PickVisualMediaRequest,
    ): Intent = super.createIntent(context, input).putExtra(MediaStore.EXTRA_REQUEST_LOCATION_METADATA_ACCESS, true)
}

/**
 * The image in the clipboard, or null without one. It reads the clip itself, which shows Android's paste toast, only when
 * it holds an image. Android lets only the focused window read it.
 */
fun Context.clipboardImageUri(): Uri? {
    val clipboard = getSystemService(ClipboardManager::class.java)
    if (!clipboard.holdsImage()) return null
    val clip = clipboard.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
    // A file URI from another app could point into this app's own storage
    return clip.getItemAt(0).uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
}

// The description gives the MIME type without the clip, so Android shows no paste toast
private fun ClipboardManager.holdsImage(): Boolean = primaryClipDescription?.hasMimeType("image/*") == true

/** Says whether the clipboard holds an image, now and on each change while the window has the focus. */
@Composable
fun ClipboardImageEffect(onClipboardChange: (hasImage: Boolean) -> Unit) {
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
