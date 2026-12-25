package moe.nikableh.censorka.data.export

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.data.crash.CrashReport
import moe.nikableh.censorka.data.crash.FileCrashReportRepository
import moe.nikableh.censorka.domain.id.CountingIds
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileStoresTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "censorka-export-${Random.nextLong().toULong().toString(16)}"
    private val exports = root / "exports"
    private val crashFile = root / "crash-report.txt"

    @BeforeTest
    fun createRoot() {
        fileSystem.createDirectories(root)
    }

    @AfterTest
    fun deleteRoot() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun TestScope.paths() =
        AppPaths(
            settingsFile = "",
            draftsDir = "",
            exportCacheDir = exports.toString(),
            captureDir = "",
            fontsDir = "",
            crashReportFile = crashFile.toString(),
        )

    private fun TestScope.dispatchers() = AppDispatchers(StandardTestDispatcher(testScheduler), StandardTestDispatcher(testScheduler))

    @Test
    fun exportFilesOfOneNameGetFoldersOfTheirOwnAndClearDeletesThemAll() =
        runTest {
            val cache = FileExportCache(fileSystem, paths(), dispatchers(), CountingIds())
            val first = assertNotNull(cache.newFile("image-7f3a.jpg"))
            val second = assertNotNull(cache.newFile("image-7f3a.jpg"))
            assertNotEquals(first, second)
            assertEquals("image-7f3a.jpg", first.toPath().name)
            fileSystem.write(first.toPath()) { writeUtf8("a") }
            fileSystem.write(second.toPath()) { writeUtf8("b") }

            cache.delete(first)
            assertFalse(fileSystem.exists(first.toPath().parent!!))
            assertTrue(fileSystem.exists(second.toPath()))

            assertTrue(cache.clear())
            assertFalse(fileSystem.exists(exports))
            assertTrue(cache.clear(), "Clearing an empty cache works too")
        }

    @Test
    fun aRecordedCrashReadsBackUntilDismissed() =
        runTest {
            val reports = FileCrashReportRepository(fileSystem, paths(), dispatchers())
            assertNull(reports.latest.first())

            reports.record("java.lang.IllegalStateException: boom")
            assertEquals(CrashReport("java.lang.IllegalStateException: boom"), reports.latest.first())

            assertTrue(reports.dismiss())
            assertNull(reports.latest.first())
            assertFalse(fileSystem.exists(crashFile))
        }
}
