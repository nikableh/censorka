package moe.nikableh.censorka.data.crash

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CrashReportTextTest {
    private val header = CrashHeader("1.0", "abc1234", "Android 17 (API 37)", "Google Pixel 9")

    @Test
    fun anExceptionReportKeepsTheTypeAndStackButNotUriPathOrFileName() {
        val cause = IllegalStateException("cannot read /storage/emulated/0/DCIM/Camera/passport-scan.jpg")
        val error =
            SecurityException(
                "Permission Denial: reading content://com.android.providers.media.documents/document/image%3A1000 " +
                    "for IMG_0412.HEIC",
                cause,
            )

        val text = CrashReportText.forException(header, 0, "main", error)

        assertContains(text, "Censorka 1.0 (abc1234)")
        assertContains(text, "Android 17 (API 37)")
        assertContains(text, "Google Pixel 9")
        assertContains(text, "Uncaught exception in thread \"main\"")
        assertContains(text, "SecurityException: Permission Denial: reading <uri> for <file>")
        assertContains(text, "Caused by: java.lang.IllegalStateException: cannot read <path>")
        assertContains(text, "CrashReportTextTest")
        for (secret in listOf("passport", "IMG_0412", "image%3A1000", "DCIM", "storage")) {
            assertFalse(secret in text, "$secret is in the report")
        }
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
