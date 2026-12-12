package moe.nikableh.censorka.data.crash

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The build and the device a report came from. */
data class CrashHeader(
    val appVersion: String,
    val commit: String,
    /** Such as "Android 17 (API 37)". */
    val system: String,
    /** Manufacturer and model. */
    val device: String,
)

/** A death of the last process that no exception handler saw, read from the platform's exit records. */
data class ProcessExit(
    val kind: ProcessExitKind,
    val timestampMillis: Long,
    val description: String?,
    val status: Int,
    /** The thread dump of a hang. Null for a native crash, whose record is binary. */
    val trace: String?,
)

enum class ProcessExitKind {
    NativeCrash,
    NotResponding,
}

/** Exit records the platform keeps across starts, each handed out once. */
fun interface ProcessExits {
    /** A report for the newest exit not seen before when it was a native crash or a hang, otherwise null. */
    suspend fun unseenReport(): String?
}

/**
 * Report text a user can share without giving away what they redacted. Exception messages can carry a content URI,
 * a path or a file name, so every one of those is replaced before the text is kept.
 */
object CrashReportText {
    /** Share hands the text over in an intent extra, and a binder transaction has a size limit. */
    const val MAX_LENGTH = 32_000

    fun forException(
        header: CrashHeader,
        timestampMillis: Long,
        threadName: String,
        error: Throwable,
    ): String =
        build(header, timestampMillis) {
            appendLine("Uncaught exception in thread \"$threadName\"")
            appendLine()
            append(error.stackTraceToString())
        }

    fun forExit(
        header: CrashHeader,
        exit: ProcessExit,
    ): String =
        build(header, exit.timestampMillis) {
            appendLine(
                when (exit.kind) {
                    ProcessExitKind.NativeCrash -> "Native crash"
                    ProcessExitKind.NotResponding -> "App not responding"
                },
            )
            exit.description?.let { appendLine("Description: $it") }
            appendLine("Status: ${exit.status}")
            exit.trace?.let { trace ->
                appendLine()
                append(mainThread(trace))
            }
        }

    /** Replaces URIs, paths outside the system's own libraries, and image and document file names. */
    fun scrub(text: String): String =
        text
            .replace(URI, "<uri>")
            .replace(PATH, "<path>")
            .replace(FILE_NAME, "<file>")

    // A hang's dump holds every thread. The main thread's stack is the part that says what hung
    private fun mainThread(trace: String): String {
        val start = trace.indexOf("\n\"main\"").takeIf { it >= 0 }?.plus(1) ?: if (trace.startsWith("\"main\"")) 0 else -1
        if (start < 0) return trace
        val end = trace.indexOf("\n\n", start).takeIf { it >= 0 } ?: trace.length
        return trace.substring(start, end)
    }

    @OptIn(ExperimentalTime::class)
    private fun build(
        header: CrashHeader,
        timestampMillis: Long,
        body: StringBuilder.() -> Unit,
    ): String {
        val text =
            buildString {
                appendLine("Censorka ${header.appVersion} (${header.commit})")
                appendLine(header.system)
                appendLine(header.device)
                appendLine("Time: ${Instant.fromEpochMilliseconds(timestampMillis)}")
                appendLine()
                body()
            }
        val clean = scrub(text)
        return if (clean.length <= MAX_LENGTH) clean else clean.take(MAX_LENGTH - CUT.length) + CUT
    }

    private const val CUT = "\n[Cut to fit a share]"
    private val URI = Regex("""\b(?:content|file)://\S+""")

    // A slash after a letter, digit, dot or dollar is part of a name such as a component, not the start of a path
    private val PATH = Regex("""(?<![\w.$/])/(?!(?:apex|system|vendor)/)[^\s'"(),:]+""")
    private val FILE_NAME =
        Regex("""[^\s/\\:'"(),]+\.(?i:jpe?g|png|webp|heic|heif|avif|gif|bmp|dng|tiff?|pdf|txt)\b""")
}
