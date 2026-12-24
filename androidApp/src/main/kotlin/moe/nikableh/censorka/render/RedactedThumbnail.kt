package moe.nikableh.censorka.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * [preview]'s document drawn over its source. The start screen's restore card and Export's file card show it. The last
 * one drawn is there from the first frame. Null while a new one renders and when the source does not decode.
 */
@Composable
fun rememberRedactedThumbnail(
    preview: DraftPreview?,
    rendering: PreviewRendering,
): ImageBitmap? {
    val kept = remember(preview, rendering) { preview?.let(rendering::keptThumbnail) }
    val drawn by produceState<ImageBitmap?>(null, preview, rendering) {
        value = null
        if (preview != null && kept == null) value = rendering.thumbnail(preview)
    }
    return kept ?: drawn
}

/** The longer side a thumbnail decodes at, which covers the 96 dp of `components.imageThumbnail` at 4 pixels a dp. */
const val THUMBNAIL_SIDE = 512
