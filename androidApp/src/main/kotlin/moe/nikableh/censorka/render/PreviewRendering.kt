package moe.nikableh.censorka.render

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineDispatcher
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.platform.AndroidPhotoDecoder

/**
 * Decodes the draft's source and renders it for the editor preview and the restore card. The activity builds it once
 * and hands it to the routes, so composables never reach into the graph.
 */
class PreviewRendering(
    private val renderer: RedactionRenderer,
    private val decoder: AndroidPhotoDecoder,
    private val compute: CoroutineDispatcher,
) {
    /** Null when the file does not decode. */
    suspend fun decode(
        path: String,
        maxSide: Int,
    ): Bitmap? = decoder.decode(path, maxSide)

    suspend fun render(
        document: Document,
        base: Bitmap,
    ): PreviewImages = renderer.renderPreview(document, base, compute)
}
