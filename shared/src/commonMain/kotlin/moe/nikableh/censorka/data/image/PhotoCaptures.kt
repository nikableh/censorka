package moe.nikableh.censorka.data.image

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/** Gives the URI another app needs to write or read a file of this app. The platform implements it. */
fun interface SharedFileUris {
    fun uriOf(path: String): String
}

/**
 * Photos on their way from the camera app to the draft. Each is a file of its own, so a grant to the camera app covers
 * that photo and nothing else. A file is known by its name, which outlives the process in saved state.
 */
interface PhotoCaptures {
    /** The name for a photo that does not exist yet. Null when there is nowhere to put it. */
    suspend fun newPhoto(): String?

    /** The content URI the camera app writes [name] to and the import reads it from. */
    fun uriOf(name: String): String

    /** Whether the camera app wrote anything to [name]. */
    suspend fun isWritten(name: String): Boolean

    /** Does nothing for a photo that is already gone. */
    suspend fun delete(name: String)

    /** Deletes what a crash or a lost result left behind, except the photos in [keep]. */
    suspend fun deleteLeftovers(keep: Set<String>)
}

@Inject
class FilePhotoCaptures(
    private val fileSystem: FileSystem,
    paths: AppPaths,
    private val dispatchers: AppDispatchers,
    private val ids: IdGenerator,
    private val uris: SharedFileUris,
) : PhotoCaptures {
    private val root: Path = paths.captureDir.toPath()

    override suspend fun newPhoto(): String? =
        withContext(dispatchers.io) {
            try {
                fileSystem.createDirectories(root)
                "${ids.newId()}.jpg"
            } catch (e: IOException) {
                null
            }
        }

    override fun uriOf(name: String): String = uris.uriOf((root / name).toString())

    override suspend fun isWritten(name: String): Boolean =
        withContext(dispatchers.io) {
            try {
                (fileSystem.metadataOrNull(root / name)?.size ?: 0) > 0
            } catch (e: IOException) {
                false
            }
        }

    override suspend fun delete(name: String) = withContext(dispatchers.io) { deleteFile(root / name) }

    override suspend fun deleteLeftovers(keep: Set<String>) =
        withContext(dispatchers.io) {
            fileSystem
                .listOrNull(root)
                .orEmpty()
                .filterNot { it.name in keep }
                .forEach(::deleteFile)
        }

    private fun deleteFile(path: Path) {
        try {
            fileSystem.delete(path)
        } catch (e: IOException) {
            // The start screen's next first showing in a process tries again
        }
    }
}
