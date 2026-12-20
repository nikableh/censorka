package moe.nikableh.censorka.shell

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri

/**
 * What another app or a launcher shortcut asked Censorka for. The start screen takes it once it is the only screen,
 * so screens above it close and an open editor leaves as back does.
 */
sealed interface OutsideRequest {
    /** A share, or another app asking Censorka to edit an image. Censorka never writes back to an edited image. */
    data class Image(
        val uri: String,
    ) : OutsideRequest

    /** The Open image shortcut. */
    data object PickImage : OutsideRequest

    /** The Paste image shortcut. */
    data object PasteImage : OutsideRequest

    /** One string, for the activity's saved state and for telling one request from the next. */
    fun encode(): String =
        when (this) {
            is Image -> IMAGE_PREFIX + uri
            PickImage -> ACTION_OPEN_IMAGE
            PasteImage -> ACTION_PASTE_IMAGE
        }

    companion object {
        fun decode(encoded: String?): OutsideRequest? =
            when {
                encoded == null -> null
                encoded.startsWith(IMAGE_PREFIX) -> Image(encoded.removePrefix(IMAGE_PREFIX))
                encoded == ACTION_OPEN_IMAGE -> PickImage
                encoded == ACTION_PASTE_IMAGE -> PasteImage
                else -> null
            }

        /** The actions of the launcher shortcuts in res/xml/shortcuts.xml. */
        const val ACTION_OPEN_IMAGE = "moe.nikableh.censorka.action.OPEN_IMAGE"
        const val ACTION_PASTE_IMAGE = "moe.nikableh.censorka.action.PASTE_IMAGE"

        private const val IMAGE_PREFIX = "image:"
    }
}

/** The request this intent carries, or null for a plain launch or a relaunch from Recents. */
fun Intent.outsideRequest(): OutsideRequest? {
    // Recents relaunches a killed task with its first intent, and a share taken back then would replace the draft
    if (launchedFromHistory()) return null
    return when (action) {
        Intent.ACTION_SEND -> {
            imageRequest(
                getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    ?: clipData
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.uri,
            )
        }

        Intent.ACTION_EDIT -> {
            imageRequest(data)
        }

        OutsideRequest.ACTION_OPEN_IMAGE -> {
            OutsideRequest.PickImage
        }

        OutsideRequest.ACTION_PASTE_IMAGE -> {
            OutsideRequest.PasteImage
        }

        else -> {
            null
        }
    }
}

/** Whether this intent is Up from the Settings that App info opens, which starts the app on Settings above Start. */
fun Intent.opensSettings(): Boolean = action == Intent.ACTION_APPLICATION_PREFERENCES && !launchedFromHistory()

private fun Intent.launchedFromHistory() = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

// Only content URIs: a file URI from another app could point into this app's own storage
private fun imageRequest(uri: Uri?): OutsideRequest? =
    uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let { OutsideRequest.Image(it.toString()) }
