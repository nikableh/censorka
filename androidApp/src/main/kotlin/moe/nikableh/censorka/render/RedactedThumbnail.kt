package moe.nikableh.censorka.render

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * [preview]'s document drawn over its source, with the longer side decoded at [maxSide] pixels. The start screen's
 * restore card and Export's file card show it. Null while it renders and when the source does not decode.
 */
@Composable
fun rememberRedactedThumbnail(
    preview: DraftPreview?,
    rendering: PreviewRendering,
    maxSide: Int,
): ImageBitmap? {
    val thumbnail by produceState<Bitmap?>(null, preview, maxSide) {
        value = null
        if (preview == null) return@produceState
        val base = rendering.decode(preview.sourcePath, maxSide) ?: return@produceState
        value =
            rendering.sampler(preview.sourcePath, preview.document.imageSize).use { rendering.render(preview.document, base, it)?.redacted }
    }
    return remember(thumbnail) { thumbnail?.asImageBitmap() }
}
