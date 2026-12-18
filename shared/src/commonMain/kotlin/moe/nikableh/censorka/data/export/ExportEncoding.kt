package moe.nikableh.censorka.data.export

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.export.ExportFormat

sealed interface Encoded {
    /** The file in the export cache, and its size in pixels. */
    data class File(
        val path: String,
        val width: Int,
        val height: Int,
    ) : Encoded

    data class Failed(
        val reason: ExportFailure,
    ) : Encoded
}

/**
 * Flattens the open image's document and encodes it into a new file in the export cache. Save copy, Share, Copy and
 * the export preview all come here, so the preview shows exactly the file a save writes.
 *
 * One encode runs at a time. A flatten holds the whole image at full size, and two at once would run out of memory
 * where one alone fits.
 */
@Inject
@SingleIn(AppScope::class)
class ExportEncoding(
    private val drafts: DraftRepository,
    private val flattener: ExportFlattener,
    private val encoder: PhotoEncoder,
    private val cache: ExportCache,
) {
    private val lock = Mutex()

    suspend fun encode(
        document: Document,
        format: ExportFormat,
        quality: Int,
        fileName: String,
    ): Encoded =
        lock.withLock {
            val path = cache.newFile(fileName) ?: return@withLock Encoded.Failed(ExportFailure.WriteFailed)
            try {
                encodeTo(path, document, format, quality).also { if (it is Encoded.Failed) cache.delete(path) }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { cache.delete(path) }
                throw e
            }
        }

    private suspend fun encodeTo(
        path: String,
        document: Document,
        format: ExportFormat,
        quality: Int,
    ): Encoded =
        when (val flattened = flattener.flatten(document, drafts.sourcePath)) {
            is FlattenResult.Failed -> {
                Encoded.Failed(flattened.reason)
            }

            is FlattenResult.Flattened -> {
                flattened.image.use { image ->
                    when (val result = encoder.encode(image, format, quality, path)) {
                        EncodeResult.Encoded -> Encoded.File(path, image.width, image.height)
                        is EncodeResult.Failed -> Encoded.Failed(result.reason)
                    }
                }
            }
        }
}
