package moe.nikableh.censorka.export

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.ui.text

@Composable
fun ExportFormat.label(): String =
    stringResource(
        when (this) {
            ExportFormat.Png -> R.string.settings_format_png
            ExportFormat.Jpeg -> R.string.settings_format_jpeg
            ExportFormat.Webp -> R.string.settings_format_webp
        },
    )

@Composable
fun SaveTarget.label(): String =
    stringResource(
        when (this) {
            SaveTarget.Album -> R.string.settings_save_album
            SaveTarget.SameFolder -> R.string.settings_save_same_folder
            SaveTarget.Overwrite -> R.string.settings_save_overwrite
        },
    )

/** Frame 24 names the format Censorka cannot write, "Censorka can't write HEIC files", when the type says it. */
@Composable
fun UnavailableReason.exportText(sourceMimeType: String?): String {
    val format = formatName(sourceMimeType)
    return if (this == UnavailableReason.OverwriteFormatNotWritable && format != null) {
        stringResource(R.string.reason_overwrite_format_named, format)
    } else {
        text()
    }
}

/** "HEIC" for image/heic. Null for a type with no short name, such as image/x-adobe-dng. */
internal fun formatName(mimeType: String?): String? {
    val subtype = mimeType?.substringAfter('/', "")?.removePrefix("x-") ?: return null
    return subtype.uppercase().takeIf { it.length in 2..MAX_FORMAT_NAME && it.all(Char::isLetterOrDigit) }
}

private const val MAX_FORMAT_NAME = 5
