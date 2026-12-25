package moe.nikableh.censorka.data.font

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.text.FontBytes
import moe.nikableh.censorka.domain.text.FontFile
import moe.nikableh.censorka.domain.text.FontLibrary
import moe.nikableh.censorka.domain.text.OfferedFont
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileHandle
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

sealed interface AddFontResult {
    data class Added(
        val font: TextFont.Added,
    ) : AddFontResult

    data class Failed(
        val reason: FontFailure,
    ) : AddFontResult
}

enum class FontFailure {
    NotAFont,
    NotDrawable,
    NotCopied,
}

/** The fonts of the phone and the font files the user added, which every image shares. */
@Inject
class FontShelf(
    private val files: AddedFontFiles,
    private val paths: AppPaths,
    private val fileSystem: FileSystem,
    private val importer: SourceImporter,
    private val library: FontLibrary,
    private val dispatchers: AppDispatchers,
) {
    suspend fun phone(words: String): List<OfferedFont> = library.phone(words)

    /** The added fonts by name. A file that no longer reads as a font is left out. */
    suspend fun added(): List<OfferedFont> {
        val names =
            withContext(dispatchers.io) {
                fileSystem
                    .listOrNull(paths.fontsDir.toPath())
                    .orEmpty()
                    .filter { it.name != INCOMING }
                    .mapNotNull(::nameOf)
            }
        return names
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .mapNotNull { name -> TextFont.Added(name).let { font -> library.read(font)?.let { OfferedFont(font, it) } } }
    }

    /** Whether [font] is on this phone. It is ready to draw then. */
    suspend fun has(font: TextFont): Boolean = library.read(font) != null

    /** Copies the font file at the content [uri]. One with the name of a font that is here takes its place. */
    suspend fun add(uri: String): AddFontResult {
        val imported = importer.open(uri) ?: return AddFontResult.Failed(FontFailure.NotCopied)
        val incoming = paths.fontsDir.toPath() / INCOMING
        try {
            val name =
                withContext(dispatchers.io) {
                    imported.source.use { source ->
                        fileSystem.createDirectories(incoming.parent!!)
                        fileSystem.sink(incoming).buffer().use { it.writeAll(source) }
                    }
                    nameOf(incoming)
                } ?: return AddFontResult.Failed(FontFailure.NotAFont)
            if (!library.draws(incoming.toString())) return AddFontResult.Failed(FontFailure.NotDrawable)
            val font = TextFont.Added(name)
            withContext(dispatchers.io) { fileSystem.atomicMove(incoming, files.path(name).toPath()) }
            library.forget(font)
            return AddFontResult.Added(font)
        } catch (_: IOException) {
            return AddFontResult.Failed(FontFailure.NotCopied)
        } finally {
            withContext(NonCancellable + dispatchers.io) { deleteQuietly(incoming) }
        }
    }

    /** False when its file could not be deleted. */
    suspend fun remove(font: TextFont.Added): Boolean {
        val gone = withContext(dispatchers.io) { deleteQuietly(files.path(font.name).toPath()) }
        library.forget(font)
        return gone
    }

    private fun nameOf(file: Path): String? =
        try {
            fileSystem.openReadOnly(file).use { handle ->
                FontFile
                    .open(HandleBytes(handle))
                    .faces
                    .firstOrNull()
                    ?.fullName
            }
        } catch (_: IOException) {
            null
        }

    private fun deleteQuietly(file: Path): Boolean =
        try {
            fileSystem.delete(file)
            true
        } catch (_: IOException) {
            false
        }

    private class HandleBytes(
        private val handle: FileHandle,
    ) : FontBytes {
        override val size: Long = handle.size()

        override fun read(
            offset: Long,
            count: Int,
        ): ByteArray {
            val bytes = ByteArray(count)
            var done = 0
            while (done < count) {
                val read = handle.read(offset + done, bytes, done, count - done)
                if (read <= 0) throw IOException("A font is cut short")
                done += read
            }
            return bytes
        }
    }

    private companion object {
        /** A copy that is not checked yet. One left by a killed process is written over by the next. */
        const val INCOMING = "incoming"
    }
}
