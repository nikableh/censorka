package moe.nikableh.censorka.export

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.export.ExportFormat

@Composable
fun ExportFormat.label(): String =
    stringResource(
        when (this) {
            ExportFormat.Png -> R.string.settings_format_png
            ExportFormat.Jpeg -> R.string.settings_format_jpeg
            ExportFormat.Webp -> R.string.settings_format_webp
        },
    )
