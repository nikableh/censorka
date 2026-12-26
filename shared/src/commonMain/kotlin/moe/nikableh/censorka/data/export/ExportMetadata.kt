package moe.nikableh.censorka.data.export

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
import moe.nikableh.censorka.platform.AppDispatchers
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

/** Takes the metadata of a draft's source to an encoded file, for Keep metadata on Export. */
interface ExportMetadata {
    /**
     * What the source of [files] carries, as it is there. Empty for a format this app reads no metadata from. Null when
     * the file could not be read.
     */
    suspend fun read(files: DraftFiles): PhotoMetadata?

    /**
     * Adds [metadata] to the encoded file at [path], cleaned for a copy of [size] by [PhotoMetadata.forCopy]. False when
     * the write failed, and the file is then not to be used.
     */
    suspend fun write(
        metadata: PhotoMetadata,
        path: String,
        format: ExportFormat,
        size: ImageSize,
    ): Boolean
}

@Inject
class FileExportMetadata(
    private val fileSystem: FileSystem,
    private val dispatchers: AppDispatchers,
) : ExportMetadata {
    override suspend fun read(files: DraftFiles): PhotoMetadata? =
        withContext(dispatchers.io) {
            try {
                fileSystem.openReadOnly(files.sourcePath.toPath()).use { it.readMetadata() }
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun write(
        metadata: PhotoMetadata,
        path: String,
        format: ExportFormat,
        size: ImageSize,
    ): Boolean =
        withContext(dispatchers.io) {
            val encoded = path.toPath()
            // In the same folder, which goes whole when the export is deleted
            val copy = "$path.part".toPath()
            try {
                fileSystem.source(encoded).buffer().use { source ->
                    fileSystem.sink(copy).buffer().use { sink ->
                        copyWithMetadata(source, sink, metadata.forCopy(size), format, size)
                    }
                }
                fileSystem.atomicMove(copy, encoded)
                true
            } catch (e: IOException) {
                false
            }
        }
}
