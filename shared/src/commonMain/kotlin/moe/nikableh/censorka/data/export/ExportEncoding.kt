package moe.nikableh.censorka.data.export

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize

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
 * Flattens a draft's document and encodes it into a new file in the export cache. Save copy, Share, Copy and
 * the export preview all come here, so the preview shows exactly the file a save writes.
 *
 * One encode runs at a time. A flatten holds the whole image at full size, and two at once would run out of memory
 * where one alone fits. A request for a draft's document, format and quality that a file in the cache already holds gets a
 * copy of that file without the wait, so Save copy after the preview has encoded the same choices is a file copy. Whether
 * the file keeps the photo's metadata is one of those choices.
 */
@Inject
@SingleIn(AppScope::class)
class ExportEncoding(
    private val flattener: ExportFlattener,
    private val encoder: PhotoEncoder,
    private val cache: ExportCache,
    private val metadata: ExportMetadata,
) {
    private val lock = Mutex()

    /** The latest files encoded, newest first. A file deleted since fails its copy and drops out. */
    private val made = mutableListOf<Made>()
    private val madeLock = Mutex()

    suspend fun encode(
        files: DraftFiles,
        document: Document,
        format: ExportFormat,
        quality: Int,
        fileName: String,
        keepMetadata: Boolean = false,
    ): Encoded {
        val key = Key(files, document, format, quality, keepMetadata)
        copyOf(key, fileName)?.let { return it }
        return lock.withLock {
            copyOf(key, fileName)?.let { return@withLock it }
            val path = cache.newFile(fileName) ?: return@withLock Encoded.Failed(ExportFailure.WriteFailed)
            try {
                encodeTo(path, key).also { encoded ->
                    if (encoded is Encoded.File) remember(Made(key, encoded)) else cache.delete(path)
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { cache.delete(path) }
                throw e
            }
        }
    }

    private suspend fun copyOf(
        key: Key,
        fileName: String,
    ): Encoded.File? {
        val source = madeLock.withLock { made.firstOrNull { it.key == key } } ?: return null
        val path = cache.newFile(fileName) ?: return null
        if (cache.copy(source.file.path, path)) return source.file.copy(path = path)
        cache.delete(path)
        madeLock.withLock { made.remove(source) }
        return null
    }

    private suspend fun remember(file: Made) =
        madeLock.withLock {
            made.add(0, file)
            while (made.size > KEPT) made.removeAt(made.lastIndex)
        }

    private suspend fun encodeTo(
        path: String,
        key: Key,
    ): Encoded {
        val encoded =
            when (val flattened = flattener.flatten(key.document, key.files)) {
                is FlattenResult.Failed -> {
                    Encoded.Failed(flattened.reason)
                }

                is FlattenResult.Flattened -> {
                    flattened.image.use { image ->
                        when (val result = encoder.encode(image, key.format, key.quality, path)) {
                            EncodeResult.Encoded -> Encoded.File(path, image.width, image.height)
                            is EncodeResult.Failed -> Encoded.Failed(result.reason)
                        }
                    }
                }
            }
        return if (key.keepMetadata && encoded is Encoded.File) addMetadata(encoded, key) else encoded
    }

    private suspend fun addMetadata(
        file: Encoded.File,
        key: Key,
    ): Encoded {
        val kept = metadata.read(key.files) ?: return Encoded.Failed(ExportFailure.SourceUnreadable)
        val written = metadata.write(kept, file.path, key.format, ImageSize(file.width, file.height))
        return if (written) file else Encoded.Failed(ExportFailure.WriteFailed)
    }

    private data class Key(
        val files: DraftFiles,
        val document: Document,
        val format: ExportFormat,
        val quality: Int,
        val keepMetadata: Boolean,
    )

    private data class Made(
        val key: Key,
        val file: Encoded.File,
    )

    private companion object {
        /** The preview's two files and a save's, with room for one more. */
        const val KEPT = 4
    }
}
