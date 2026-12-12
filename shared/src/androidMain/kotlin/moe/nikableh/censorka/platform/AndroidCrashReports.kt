package moe.nikableh.censorka.platform

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.crash.CrashHeader
import moe.nikableh.censorka.data.crash.CrashReportText
import moe.nikableh.censorka.data.crash.FileCrashReportRepository
import moe.nikableh.censorka.data.crash.ProcessExit
import moe.nikableh.censorka.data.crash.ProcessExitKind
import moe.nikableh.censorka.data.crash.ProcessExits
import okio.FileSystem
import java.io.File
import java.io.IOException

fun crashHeader(appInfo: AppInfo): CrashHeader =
    CrashHeader(
        appVersion = appInfo.versionName,
        commit = appInfo.commit,
        system = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        device = "${Build.MANUFACTURER} ${Build.MODEL}",
    )

/**
 * Writes the report of an uncaught exception, blocking. Builds its own repository, since a crash while the graph was
 * being built would build it again.
 */
fun recordCrash(
    paths: AppPaths,
    appInfo: AppInfo,
    dispatchers: AppDispatchers,
    thread: Thread,
    error: Throwable,
) {
    val text = CrashReportText.forException(crashHeader(appInfo), System.currentTimeMillis(), thread.name, error)
    FileCrashReportRepository(FileSystem.SYSTEM, paths, dispatchers).record(text)
}

/**
 * Reads the exit records Android keeps for this app. Only the newest record counts, and only once: [seenFile] holds
 * the timestamp of the newest record already looked at. A JVM crash is left alone, since the uncaught exception
 * handler wrote a fuller report for it, and an older hang behind it would replace that report.
 */
class AndroidProcessExits(
    private val context: Context,
    private val appInfo: AppInfo,
    private val seenFile: File,
    private val dispatchers: AppDispatchers,
) : ProcessExits {
    override suspend fun unseenReport(): String? =
        withContext(dispatchers.io) {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return@withContext null
            val newest = manager.getHistoricalProcessExitReasons(context.packageName, 0, RECORDS).maxByOrNull { it.timestamp }
            val seen = readSeen()
            writeSeen(newest?.timestamp ?: seen ?: 0)
            // With no mark yet this is the first start since install or a data clear, and older records are not ours
            if (newest == null || seen == null || newest.timestamp <= seen) return@withContext null
            val kind =
                when (newest.reason) {
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> ProcessExitKind.NativeCrash
                    ApplicationExitInfo.REASON_ANR -> ProcessExitKind.NotResponding
                    else -> return@withContext null
                }
            val exit =
                ProcessExit(
                    kind = kind,
                    timestampMillis = newest.timestamp,
                    description = newest.description,
                    status = newest.status,
                    trace = if (kind == ProcessExitKind.NotResponding) readTrace(newest) else null,
                )
            CrashReportText.forExit(crashHeader(appInfo), exit)
        }

    private fun readSeen(): Long? =
        try {
            seenFile
                .takeIf { it.exists() }
                ?.readText()
                ?.trim()
                ?.toLongOrNull()
        } catch (e: IOException) {
            null
        }

    private fun writeSeen(timestamp: Long) {
        try {
            seenFile.parentFile?.mkdirs()
            seenFile.writeText(timestamp.toString())
        } catch (e: IOException) {
            // The next start reports the same record again, which repeats a card rather than losing one
        }
    }

    // A dump of every thread can run to megabytes. The main thread comes early, so the head is enough
    private fun readTrace(info: ApplicationExitInfo): String? =
        try {
            info.traceInputStream?.use { stream ->
                val bytes = ByteArray(TRACE_LIMIT)
                var length = 0
                while (length < bytes.size) {
                    val read = stream.read(bytes, length, bytes.size - length)
                    if (read < 0) break
                    length += read
                }
                String(bytes, 0, length, Charsets.UTF_8)
            }
        } catch (e: IOException) {
            null
        }

    private companion object {
        const val TRACE_LIMIT = 256 * 1024

        // Android returns the newest first. A few more cost nothing and do not rely on that order
        const val RECORDS = 4
    }
}
