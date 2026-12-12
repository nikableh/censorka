package moe.nikableh.censorka.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.platform.AndroidProcessExits
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashReportsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val seen = context.noBackupFilesDir.resolve("crash-exit-seen.txt")
    private val exits =
        AndroidProcessExits(context, AppInfo("1.0", "abc1234"), seen, AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined))

    private fun addExit(
        reason: Int,
        timestamp: Long,
        trace: String? = null,
    ) {
        val builder =
            ApplicationExitInfoBuilder
                .newBuilder()
                .setReason(reason)
                .setTimestamp(timestamp)
                .setDescription("Input dispatching timed out")
                .setProcessName(context.packageName)
        trace?.let { builder.setTraceInputStream(it.byteInputStream()) }
        shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(builder.build())
    }

    @Test
    fun theHandlerWritesAndStillEndsTheProcessWhenTheWriteFails() {
        var written: Throwable? = null
        var passedOn: Throwable? = null
        val error = IllegalStateException("boom")

        CrashHandler({ _, e -> passedOn = e }) { _, e -> written = e }.uncaughtException(Thread.currentThread(), error)
        assertSame(error, written)
        assertSame(error, passedOn)

        passedOn = null
        CrashHandler({ _, e -> passedOn = e }) { _, _ -> throw OutOfMemoryError() }.uncaughtException(Thread.currentThread(), error)
        assertSame("A failed write still hands the crash on", error, passedOn)
    }

    @Test
    fun aHangAfterTheFirstStartIsReportedOnce() =
        runBlocking {
            assertNull("The first start only marks where it is", exits.unseenReport())

            addExit(
                ApplicationExitInfo.REASON_ANR,
                1_000,
                "\"main\" prio=5 tid=1 Blocked\n  at moe.nikableh.censorka.Foo.bar(Foo.kt:12)\n\n\"other\" tid=2\n",
            )
            val report = exits.unseenReport()!!

            assertTrue(report.contains("App not responding"))
            assertTrue(report.contains("Foo.kt:12"))
            assertFalse(report.contains("\"other\""))
            assertNull("A record is reported once", exits.unseenReport())
            assertEquals("1000", seen.readText())
        }

    @Test
    fun aJvmCrashIsLeftToTheHandlerReport() =
        runBlocking {
            exits.unseenReport()
            addExit(ApplicationExitInfo.REASON_ANR, 1_000)
            addExit(ApplicationExitInfo.REASON_CRASH, 2_000)

            assertNull("The handler's report of the newer crash stays", exits.unseenReport())
            assertEquals("2000", seen.readText())
        }

    @Test
    fun aNativeCrashIsReported() =
        runBlocking {
            exits.unseenReport()
            addExit(ApplicationExitInfo.REASON_CRASH_NATIVE, 3_000)

            assertTrue(exits.unseenReport()!!.contains("Native crash"))
        }
}
