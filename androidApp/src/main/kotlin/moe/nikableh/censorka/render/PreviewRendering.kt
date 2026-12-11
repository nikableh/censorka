package moe.nikableh.censorka.render

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineDispatcher
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceSampler
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import java.io.IOException

/**
 * Decodes the draft's source and renders it for the editor preview and the restore card. The activity builds it once
 * and hands it to the routes, so composables never reach into the graph.
 */
class PreviewRendering(
    private val renderer: RedactionRenderer,
    private val samplers: SourceSamplers,
    private val decoder: AndroidPhotoDecoder,
    private val compute: CoroutineDispatcher,
) {
    /** Null when the file does not decode. */
    suspend fun decode(
        path: String,
        maxSide: Int,
    ): Bitmap? = decoder.decode(path, maxSide)

    /**
     * Full resolution reads of the source for smart fill, measured at [imageSize]. The caller keeps one per open image,
     * so medians are read once, and closes it when done. Null when the source does not decode at that size.
     */
    suspend fun openSampler(
        path: String,
        imageSize: ImageSize,
    ): SourceSampler? = samplers.open(path, imageSize)

    /** Null when the source can no longer be read for smart fill. */
    suspend fun render(
        document: Document,
        base: Bitmap,
        sampler: SourceSampler,
    ): PreviewImages? =
        try {
            renderer.renderPreview(document, base, sampler, compute)
        } catch (e: IOException) {
            null
        }
}
