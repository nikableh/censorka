package moe.nikableh.censorka.shell

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri

/**
 * What another app asked Censorka for. The start screen takes it once it is the only screen, so screens above it close
 * and an open editor leaves as back does.
 */
sealed interface OutsideRequest {
    /** A share, or another app asking Censorka to edit an image. Censorka never writes back to an edited image. */
    data class Image(
        val uri: String,
    ) : OutsideRequest

    /** One string, for the activity's saved state and for telling one request from the next. */
    fun encode(): String =
        when (this) {
            is Image -> IMAGE_PREFIX + uri
        }

    companion object {
        fun decode(encoded: String?): OutsideRequest? =
            when {
                encoded == null -> null
                encoded.startsWith(IMAGE_PREFIX) -> Image(encoded.removePrefix(IMAGE_PREFIX))
                else -> null
            }

        private const val IMAGE_PREFIX = "image:"
    }
}

/** The request this intent carries, or null for a plain launch or a relaunch from Recents. */
fun Intent.outsideRequest(): OutsideRequest? {
    // Recents relaunches a killed task with its first intent, and a share taken back then would replace the draft
    if (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    val uri =
        when (action) {
            Intent.ACTION_SEND ->
                getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    ?: clipData
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.uri

            Intent.ACTION_EDIT -> data
            else -> null
        }
    // Only content URIs: a file URI from another app could point into this app's own storage
    return uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let { OutsideRequest.Image(it.toString()) }
}
