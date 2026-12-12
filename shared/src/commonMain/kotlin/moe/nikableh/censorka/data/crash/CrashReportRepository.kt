package moe.nikableh.censorka.data.crash

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * The text of a crash report: the exception type, message and stack trace, the app version and commit, the Android
 * version and the device model. Never anything from the image, its name or path, layer names or template names.
 */
data class CrashReport(
    val text: String,
)

/** The report of the last crash, which the start screen offers to share, frame 28. */
interface CrashReportRepository {
    /** Reads on collection and again after every dismiss. Null when there is no report. */
    val latest: Flow<CrashReport?>

    /** Deletes the report. Returns false when that failed. */
    suspend fun dismiss(): Boolean

    /** Keeps [text] as the report in place of any older one. Returns false when the write failed. */
    suspend fun save(text: String): Boolean
}

/**
 * One report file. The platform's uncaught exception handler writes it through [record] while the app is going
 * down, and the next start reads it. A newer crash replaces an older report.
 */
@Inject
class FileCrashReportRepository(
    private val fileSystem: FileSystem,
    paths: AppPaths,
    private val dispatchers: AppDispatchers,
) : CrashReportRepository {
    private val file: Path = paths.crashReportFile.toPath()
    private val changes = MutableStateFlow(0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val latest: Flow<CrashReport?> =
        changes.flatMapLatest {
            flow { emit(withContext(dispatchers.io) { read() }) }
        }

    override suspend fun dismiss(): Boolean =
        withContext(dispatchers.io) {
            try {
                fileSystem.delete(file)
                true
            } catch (e: IOException) {
                false
            }
        }.also { changes.value++ }

    override suspend fun save(text: String): Boolean = withContext(dispatchers.io) { write(text) }.also { changes.value++ }

    /**
     * Writes [text] as the report, blocking the calling thread, since an uncaught exception handler cannot suspend. A
     * failed write is dropped, because the app is crashing and has nowhere to say so.
     */
    fun record(text: String) {
        write(text)
        changes.value++
    }

    private fun write(text: String): Boolean {
        val temp = file.parent?.div("${file.name}.tmp") ?: return false
        return try {
            file.parent?.let(fileSystem::createDirectories)
            fileSystem.write(temp) { writeUtf8(text) }
            fileSystem.atomicMove(temp, file)
            true
        } catch (e: IOException) {
            false
        }
    }

    private fun read(): CrashReport? =
        try {
            if (fileSystem.exists(file)) {
                fileSystem.read(file) { readUtf8() }.takeIf { it.isNotBlank() }?.let(::CrashReport)
            } else {
                null
            }
        } catch (e: IOException) {
            null
        }
}
