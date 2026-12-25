package moe.nikableh.censorka.data.image

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.data.draft.FailingFileSystem
import moe.nikableh.censorka.domain.id.CountingIds
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FilePhotoCapturesTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "censorka-captures-${Random.nextLong().toULong().toString(16)}"
    private val folder = root / "captures"

    @BeforeTest
    fun createRoot() {
        fileSystem.createDirectories(root)
    }

    @AfterTest
    fun deleteRoot() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun TestScope.captures(files: FileSystem = fileSystem): FilePhotoCaptures {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val paths =
            AppPaths(
                settingsFile = "",
                draftsDir = "",
                exportCacheDir = "",
                captureDir = folder.toString(),
                fontsDir = "",
                crashReportFile = "",
            )
        return FilePhotoCaptures(files, paths, AppDispatchers(dispatcher, dispatcher), CountingIds(), uris = { "content://files/$it" })
    }

    private fun write(
        name: String,
        text: String = "photo",
    ) = fileSystem.write(folder / name) { writeUtf8(text) }

    @Test
    fun aPhotoIsWrittenOnceTheCameraAppPutsBytesInIt() =
        runTest {
            val captures = captures()
            val photo = assertNotNull(captures.newPhoto())
            assertNotEquals(photo, captures.newPhoto())
            assertEquals("content://files/${folder / photo}", captures.uriOf(photo))
            assertFalse(captures.isWritten(photo), "The camera app has not written it")

            write(photo, "")
            assertFalse(captures.isWritten(photo), "The camera app opened it and wrote nothing")

            write(photo)
            assertTrue(captures.isWritten(photo))

            captures.delete(photo)
            assertFalse(fileSystem.exists(folder / photo))
            captures.delete(photo)
        }

    @Test
    fun leftoversGoAndAPhotoOnItsWayBackStays() =
        runTest {
            val captures = captures()
            captures.deleteLeftovers(keep = emptySet())
            val awaited = assertNotNull(captures.newPhoto())
            val lost = assertNotNull(captures.newPhoto())
            write(awaited)
            write(lost)

            captures.deleteLeftovers(keep = setOf(awaited))

            assertEquals(listOf(folder / awaited), fileSystem.list(folder))
        }

    @Test
    fun aPhotoThatCannotBeDeletedIsLeftForTheNextCleanup() =
        runTest {
            val files = FailingFileSystem(fileSystem).apply { failDelete = true }
            val captures = captures(files)
            val photo = assertNotNull(captures.newPhoto())
            write(photo)

            captures.delete(photo)
            assertTrue(fileSystem.exists(folder / photo))

            files.failDelete = false
            captures.deleteLeftovers(keep = emptySet())
            assertFalse(fileSystem.exists(folder / photo))
        }
}
