package moe.nikableh.censorka.data.crash

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CrashReportTextTest {
    private val header = CrashHeader("1.0", "abc1234", "Android 17 (API 37)", "Google Pixel 9")

    @Test
    fun anExceptionReportKeepsTheTypeAndStackButNoMessageThatNamesAFile() {
        val cause = IllegalStateException("cannot read /storage/emulated/0/DCIM/Mom passport 2024.jpg")
        val suppressed = IllegalArgumentException("Pictures/Tax returns/")
        val error =
            SecurityException("Permission Denial: reading content://media/external/images/media/1000", cause).apply {
                addSuppressed(suppressed)
            }

        val text = CrashReportText.forException(header, 0, "main", error)

        assertContains(text, "Censorka 1.0 (abc1234)")
        assertContains(text, "Android 17 (API 37)")
        assertContains(text, "Google Pixel 9")
        assertContains(text, "Uncaught exception in thread \"main\"")
        assertContains(text, "java.lang.SecurityException: <message hidden, it named a file>")
        assertContains(text, "Caused by: java.lang.IllegalStateException: <message hidden, it named a file>")
        assertContains(text, "Suppressed: java.lang.IllegalArgumentException: <message hidden, it named a file>")
        assertContains(text, "CrashReportTextTest")
        for (secret in listOf("passport", "Mom", "Tax", "1000", "DCIM", "storage", "Pictures")) {
            assertFalse(secret in text, "$secret is in the report")
        }
    }

    @Test
    fun aMessageKeepsOnlyItsFirstLineAndOnlyWhenItNamesNoFile() {
        assertEquals(
            "Unexpected JSON token at offset 12",
            CrashReportText.safeMessage("Unexpected JSON token at offset 12\n{\"name\":\"Mom\"}"),
        )
        assertEquals("<message hidden, it named a file>", CrashReportText.safeMessage("Mom passport 2024.JPG"))
        assertEquals("<message hidden, it named a file>", CrashReportText.safeMessage("""C:\Users\x"""))
        assertEquals("index 3 out of bounds for length 2", CrashReportText.safeMessage("index 3 out of bounds for length 2"))
    }

    @Test
    fun aCauseThatLoopsBackEndsTheChain() {
        val first = IllegalStateException("first")
        val second = IllegalArgumentException("second /secret", first)
        first.initCause(second)

        val text = CrashReportText.forException(header, 0, "main", first)

        assertContains(text, "IllegalStateException: first")
        assertFalse("secret" in text)
    }

    @Test
    fun componentNamesAndSystemLibrariesStay() {
        val text =
            CrashReportText.scrub(
                "Input dispatching timed out (moe.nikableh.censorka/.MainActivity)\n" +
                    "native: #00 pc 0005 /apex/com.android.runtime/lib64/bionic/libc.so (syscall+28)\n" +
                    "at java.base/java.lang.Thread.run(Thread.java:1012)",
            )

        assertContains(text, "moe.nikableh.censorka/.MainActivity")
        assertContains(text, "/apex/com.android.runtime/lib64/bionic/libc.so")
        assertContains(text, "java.base/java.lang.Thread.run")
    }

    @Test
    fun aHangKeepsOnlyTheMainThread() {
        val trace =
            "----- pid 4242 at 2026-12-12 -----\n\n" +
                "\"Signal Catcher\" daemon prio=10 tid=7 Runnable\n  at signal\n\n" +
                "\"main\" prio=5 tid=1 Blocked\n  at moe.nikableh.censorka.Foo.bar(Foo.kt:12)\n\n" +
                "\"DefaultDispatcher-worker-1\" prio=5 tid=20 Waiting\n  at park\n"

        val text =
            CrashReportText.forExit(
                header,
                ProcessExit(ProcessExitKind.NotResponding, 0, "Input dispatching timed out", 0, trace),
            )

        assertContains(text, "App not responding")
        assertContains(text, "Description: Input dispatching timed out")
        assertContains(text, "\"main\" prio=5 tid=1 Blocked\n  at moe.nikableh.censorka.Foo.bar(Foo.kt:12)")
        assertFalse("Signal Catcher" in text)
        assertFalse("DefaultDispatcher" in text)
    }

    @Test
    fun aNativeCrashSaysWhatTheRecordHas() {
        val text = CrashReportText.forExit(header, ProcessExit(ProcessExitKind.NativeCrash, 0, "crash", 6, null))

        assertContains(text, "Native crash\nDescription: crash\nStatus: 6")
    }

    @Test
    fun aLongReportIsCutToFitAShare() {
        val error = StackOverflowError("x".repeat(CrashReportText.MAX_LENGTH * 2))

        val text = CrashReportText.forException(header, 0, "main", error)

        assertEquals(CrashReportText.MAX_LENGTH, text.length)
        assertTrue(text.endsWith("[Cut to fit a share]"))
    }
}
