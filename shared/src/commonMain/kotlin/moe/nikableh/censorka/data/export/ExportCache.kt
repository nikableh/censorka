package moe.nikableh.censorka.data.export

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Encoded files on their way out: a save's temp file before it is copied, and the file Share and Copy hand to another
 * app. Each file gets a folder of its own, so two exports of one name never write over a file another app still reads.
 * The whole cache goes when the next image opens and at the next app start, so a file handed to another app outlives
 * the screen it came from.
 */
interface ExportCache {
    /** A path for a new file of [fileName] in an empty folder of its own. Null when the folder could not be made. */
    suspend fun newFile(fileName: String): String?

    /** Copies [from] to [to], a path from [newFile]. False when [from] is gone or the copy failed. */
    suspend fun copy(
        from: String,
        to: String,
    ): Boolean

    /** How many bytes the file at [path] has, or null when it cannot be read. */
    suspend fun size(path: String): Long?

    /** Deletes a file from [newFile] and its folder. Does nothing for a path that is already gone. */
    suspend fun delete(path: String)

    /** Deletes every file. Returns false when something stayed. */
    suspend fun clear(): Boolean
}

@Inject
class FileExportCache(
    private val fileSystem: FileSystem,
    paths: AppPaths,
    private val dispatchers: AppDispatchers,
    private val ids: IdGenerator,
) : ExportCache {
    private val root: Path = paths.exportCacheDir.toPath()

    override suspend fun newFile(fileName: String): String? =
        withContext(dispatchers.io) {
            val folder = root / ids.newId()
            try {
                fileSystem.createDirectories(folder)
                (folder / fileName).toString()
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun copy(
        from: String,
        to: String,
    ): Boolean =
        withContext(dispatchers.io) {
            try {
                fileSystem.copy(from.toPath(), to.toPath())
                true
            } catch (e: IOException) {
                false
            }
        }

    override suspend fun size(path: String): Long? =
        withContext(dispatchers.io) {
            try {
                fileSystem.metadataOrNull(path.toPath())?.size
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun delete(path: String) =
        withContext(dispatchers.io) {
            val file = path.toPath()
            val folder = file.parent
            try {
                if (folder != null && folder.parent == root) fileSystem.deleteRecursively(folder) else fileSystem.delete(file)
            } catch (e: IOException) {
                // Left for clear(), which runs when the next image opens
            }
        }

    override suspend fun clear(): Boolean =
        withContext(dispatchers.io) {
            try {
                fileSystem.deleteRecursively(root)
                true
            } catch (e: IOException) {
                false
            }
        }
}
