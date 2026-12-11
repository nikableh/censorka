package moe.nikableh.censorka.data.template

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

/**
 * Keeps the templates in one JSON file. Every write replaces the whole file atomically. A file that reads but does not
 * decode shows as no templates and is moved aside to [DAMAGED_FILE_NAME] before the next write replaces it. A file
 * that cannot be read shows as no templates too, but stays untouched and every write is refused until a read works.
 */
@Inject
class FileTemplateRepository(
    private val fileSystem: FileSystem,
    paths: AppPaths,
    private val dispatchers: AppDispatchers,
) : TemplateRepository {
    private val file: Path = paths.templatesFile.toPath()
    private val folder: Path = requireNotNull(file.parent) { "Templates file $file has no folder" }
    private val tempFile: Path = folder / "${file.name}.tmp"
    private val backupFile: Path = folder / "${file.name}.bak"
    private val damagedFile: Path = folder / DAMAGED_FILE_NAME

    private val mutex = Mutex()

    /** Null until the file has been read. */
    private val state = MutableStateFlow<List<Template>?>(null)

    /** The file on disk could not be read and still has to be moved aside. Guarded by [mutex]. */
    private var damaged = false

    override val templates: Flow<List<Template>> =
        flow {
            if (mutex.withLock { loaded() } == null) emit(emptyList())
            emitAll(state.filterNotNull())
        }

    override suspend fun add(template: Template): Boolean =
        write { list ->
            if (list.any { it.id == template.id }) null else listOf(template) + list
        }

    override suspend fun rename(
        id: String,
        name: String,
    ): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return write { list ->
            if (list.none { it.id == id }) null else list.map { if (it.id == id) it.copy(name = trimmed) else it }
        }
    }

    override suspend fun delete(id: String): Boolean =
        write { list ->
            if (list.none { it.id == id }) null else list.filterNot { it.id == id }
        }

    override suspend fun restore(
        template: Template,
        index: Int,
    ): Boolean =
        write { list ->
            if (list.any { it.id == template.id }) {
                null
            } else {
                list.toMutableList().apply { add(index.coerceIn(0, size), template) }
            }
        }

    /** [change] returns null to refuse, which writes nothing and returns false. */
    private suspend fun write(change: (List<Template>) -> List<Template>?): Boolean =
        mutex.withLock {
            val current = loaded() ?: return@withLock false
            val next = change(current) ?: return@withLock false
            val text =
                try {
                    TemplatesFormat.encode(next)
                } catch (e: IllegalArgumentException) {
                    return@withLock false
                }
            withContext(dispatchers.io) {
                try {
                    if (damaged) {
                        moveDamagedAside()
                        damaged = false
                    }
                    writeAtomically(text)
                    // Set here so a caller cancelled after the move still leaves state matching the file
                    state.value = next
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    false
                }
            }
        }

    /** Call with [mutex] held. Null when the file could not be read, which caches nothing so the next call retries. */
    private suspend fun loaded(): List<Template>? {
        state.value?.let { return it }
        val list = withContext(dispatchers.io) { read() } ?: return null
        state.value = list
        return list
    }

    private fun read(): List<Template>? {
        val text =
            try {
                if (!fileSystem.exists(file) && fileSystem.exists(backupFile)) fileSystem.atomicMove(backupFile, file)
                fileSystem.read(file) { readUtf8() }
            } catch (e: IOException) {
                // The JVM also reports a file it may not open as not found, so only a missing file means no templates
                return if (e is FileNotFoundException && !mayExist(file) && !mayExist(backupFile)) emptyList() else null
            }
        val list = TemplatesFormat.decode(text)
        damaged = list == null
        return list.orEmpty()
    }

    private fun mayExist(path: Path): Boolean =
        try {
            fileSystem.exists(path)
        } catch (e: IOException) {
            true
        }

    private fun moveDamagedAside() {
        fileSystem.delete(damagedFile, mustExist = false)
        fileSystem.atomicMove(file, damagedFile)
    }

    private fun writeAtomically(text: String) {
        fileSystem.createDirectories(folder)
        try {
            fileSystem.openReadWrite(tempFile).use { handle ->
                handle.resize(0)
                handle.sink().buffer().use { it.writeUtf8(text) }
                handle.flush()
            }
            replace(tempFile, file)
        } catch (e: IOException) {
            try {
                fileSystem.delete(tempFile, mustExist = false)
            } catch (_: IOException) {
                // The failed write is what the caller needs to hear about. A stale temp file is truncated next time.
            }
            throw e
        }
    }

    private fun replace(
        source: Path,
        target: Path,
    ) {
        try {
            fileSystem.atomicMove(source, target)
        } catch (e: FileNotFoundException) {
            throw e
        } catch (e: IOException) {
            if (!fileSystem.exists(source) || !fileSystem.exists(target)) throw e
            // A move that refuses an existing target, which older Windows JVM moves do, gets one retry with the
            // target out of the way. Android renames over the target. The previous file stays as a backup until
            // the new one is in place, so a failed retry loses nothing.
            fileSystem.delete(backupFile, mustExist = false)
            fileSystem.atomicMove(target, backupFile)
            try {
                fileSystem.atomicMove(source, target)
            } catch (retry: IOException) {
                fileSystem.atomicMove(backupFile, target)
                throw retry
            }
            try {
                fileSystem.delete(backupFile, mustExist = false)
            } catch (_: IOException) {
                // The new file is in place. The next fallback deletes the stale backup before it moves anything.
            }
        }
    }

    companion object {
        const val DAMAGED_FILE_NAME: String = "templates.damaged.json"
    }
}
