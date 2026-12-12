package moe.nikableh.censorka.data.template

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.domain.template.TemplateLayer
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FileTemplateRepositoryTest {
    private val folder: Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "censorka-templates-${Random.nextLong().toULong().toString(16)}"
    private val file = folder / "templates.json"
    private val damagedFile = folder / FileTemplateRepository.DAMAGED_FILE_NAME
    private val system = FileSystem.SYSTEM

    private val fixture = TemplatesFixture.v1
    private val a = template("a", "Alpha")
    private val b = template("b", "Beta")
    private val c = template("c", "Gamma")

    @AfterTest
    fun deleteFolder() {
        system.deleteRecursively(folder, mustExist = false)
    }

    private fun TestScope.repository(fileSystem: FileSystem = system) =
        FileTemplateRepository(
            fileSystem,
            AppPaths(settingsFile = "", draftDir = "", templatesFile = file.toString(), exportCacheDir = "", crashReportFile = ""),
            AppDispatchers(StandardTestDispatcher(testScheduler), StandardTestDispatcher(testScheduler)),
        )

    private fun writeFile(text: String) {
        system.createDirectories(folder)
        system.write(file) { writeUtf8(text) }
    }

    private fun readFile(path: Path = file): String = system.read(path) { readUtf8() }

    private fun fileTemplates(): List<Template>? = TemplatesFormat.decode(readFile())

    @Test
    fun readsTheVersion1Fixture() =
        runTest {
            writeFile(TemplatesFixture.v1Text())
            assertEquals(fixture, repository().templates.first())
        }

    @Test
    fun noFileMeansNoTemplatesAndNoFolderIsNeeded() =
        runTest {
            assertEquals(emptyList(), repository().templates.first())
            assertTrue(repository().add(a))
            assertEquals(listOf(a), fileTemplates())
        }

    @Test
    fun addPutsTheNewestFirstAndReEmits() =
        runTest {
            val repository = repository()
            repository.templates.test {
                assertEquals(emptyList(), awaitItem())
                assertTrue(repository.add(a))
                assertEquals(listOf(a), awaitItem())
                assertTrue(repository.add(b))
                assertEquals(listOf(b, a), awaitItem())
            }
            assertEquals(listOf(b, a), fileTemplates())
        }

    @Test
    fun aWriteBeforeAnyReadKeepsTheTemplatesOnDisk() =
        runTest {
            writeFile(TemplatesFixture.v1Text())
            assertTrue(repository().add(a))
            assertEquals(listOf(a) + fixture, fileTemplates())
        }

    @Test
    fun aSecondWriteReplacesTheFile() =
        runTest {
            val counting = FailingFileSystem(system)
            val repository = repository(counting)
            assertTrue(repository.add(a))
            assertTrue(repository.add(b))
            assertEquals(listOf(b, a), fileTemplates())
            assertEquals(listOf(b, a), repository(counting).templates.first())
            assertFalse(system.exists(folder / "templates.json.tmp"))
            assertEquals(2, counting.moves)
        }

    @Test
    fun aMoveRefusedOntoAnExistingFileMovesTheOldOneAsideAndRetries() =
        runTest {
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            assertTrue(repository.add(a))
            failing.planMoves(true)
            assertTrue(repository.add(b))
            assertEquals(listOf(b, a), fileTemplates())
            assertFalse(system.exists(folder / "templates.json.tmp"))
            assertFalse(system.exists(folder / "templates.json.bak"))
        }

    @Test
    fun aFailedRetryPutsThePreviousFileBack() =
        runTest {
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            assertTrue(repository.add(a))
            // Refused, backup passes, retry fails, restore passes
            failing.planMoves(true, false, true, false)
            assertFalse(repository.add(b))
            assertEquals(listOf(a), repository.templates.first())
            assertEquals(listOf(a), repository().templates.first())
            assertFalse(system.exists(folder / "templates.json.tmp"))
        }

    @Test
    fun aFailedMoveLeavesThePreviousFileReadable() =
        runTest {
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            assertTrue(repository.add(a))
            failing.failMoves = true
            assertFalse(repository.add(b))
            assertEquals(listOf(a), repository.templates.first())
            assertEquals(listOf(a), fileTemplates())
        }

    @Test
    fun aBackupThatCannotBeDeletedAfterTheRetryStillCountsAsWritten() =
        runTest {
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            assertTrue(repository.add(a))
            failing.planMoves(true)
            // The stale backup check passes, the delete after the retry fails
            failing.planDeletes(false, true)
            assertTrue(repository.add(b))
            assertEquals(listOf(b, a), repository.templates.first())
            assertEquals(listOf(b, a), fileTemplates())
            failing.planMoves(true)
            assertTrue(repository.add(c))
            assertEquals(listOf(c, b, a), fileTemplates())
            assertFalse(system.exists(folder / "templates.json.bak"))
        }

    @Test
    fun aFileThatCannotBeReadIsNeitherMovedNorOverwritten() =
        runTest {
            writeFile(TemplatesFixture.v1Text())
            val before = readFile()
            val failing = FailingFileSystem(system).apply { failReads = true }
            val repository = repository(failing)
            assertEquals(emptyList(), repository.templates.first())
            assertFalse(repository.add(a))
            assertFalse(repository.delete(fixture.first().id))
            assertEquals(before, readFile())
            assertFalse(system.exists(damagedFile))

            failing.failReads = false
            assertEquals(fixture, repository.templates.first())
            assertTrue(repository.add(a))
            assertEquals(listOf(a) + fixture, fileTemplates())
            assertFalse(system.exists(damagedFile))
        }

    @Test
    fun aBackupLeftWithoutTheFileIsPutBack() =
        runTest {
            writeFile(TemplatesFixture.v1Text())
            system.atomicMove(file, folder / "templates.json.bak")
            assertEquals(fixture, repository().templates.first())
            assertFalse(system.exists(folder / "templates.json.bak"))

            system.atomicMove(file, folder / "templates.json.bak")
            assertTrue(repository().add(a))
            assertEquals(listOf(a) + fixture, fileTemplates())
            assertFalse(system.exists(folder / "templates.json.bak"))
        }

    @Test
    fun aBackupThatCannotBePutBackBlocksWrites() =
        runTest {
            writeFile(TemplatesFixture.v1Text())
            val backup = folder / "templates.json.bak"
            system.atomicMove(file, backup)
            val before = readFile(backup)
            val failing = FailingFileSystem(system).apply { failMoves = true }
            val repository = repository(failing)
            assertEquals(emptyList(), repository.templates.first())
            assertFalse(repository.add(a))
            assertEquals(before, readFile(backup))
            assertFalse(system.exists(file))

            failing.failMoves = false
            assertEquals(fixture, repository.templates.first())
            assertFalse(system.exists(backup))
        }

    @Test
    fun renameTrimsTheName() =
        runTest {
            val repository = repository()
            repository.add(a)
            repository.add(b)
            assertTrue(repository.rename("a", "  Receipts \n"))
            assertEquals(listOf(b, a.copy(name = "Receipts")), repository.templates.first())
            assertEquals(listOf(b, a.copy(name = "Receipts")), fileTemplates())
        }

    @Test
    fun blankNamesAreRefused() =
        runTest {
            val repository = repository()
            repository.add(a)
            val before = readFile()
            assertFalse(repository.rename("a", ""))
            assertFalse(repository.rename("a", "  \t "))
            assertEquals(listOf(a), repository.templates.first())
            assertEquals(before, readFile())
        }

    @Test
    fun unknownIdsAndDuplicateIdsChangeNothing() =
        runTest {
            val repository = repository()
            repository.add(a)
            assertFalse(repository.rename("missing", "Name"))
            assertFalse(repository.delete("missing"))
            assertFalse(repository.add(a.copy(name = "Again")))
            assertFalse(repository.restore(a, 0))
            assertEquals(listOf(a), repository.templates.first())
        }

    @Test
    fun deleteThenRestorePutsItBackWhereItWas() =
        runTest {
            val repository = repository()
            repository.add(a)
            repository.add(b)
            repository.add(c)
            assertTrue(repository.delete("b"))
            assertEquals(listOf(c, a), repository.templates.first())
            assertEquals(listOf(c, a), fileTemplates())
            assertTrue(repository.restore(b, 1))
            assertEquals(listOf(c, b, a), repository.templates.first())
            assertEquals(listOf(c, b, a), fileTemplates())
        }

    @Test
    fun restoreClampsTheIndex() =
        runTest {
            val repository = repository()
            repository.add(a)
            assertTrue(repository.restore(b, 99))
            assertTrue(repository.restore(c, -5))
            assertEquals(listOf(c, a, b), repository.templates.first())
        }

    @Test
    fun aTemplateWithANonFiniteNumberIsRefusedAndWritesNothing() =
        runTest {
            val repository = repository()
            repository.add(a)
            val before = readFile()
            val bad = template("bad", "Bad", width = Float.NaN)
            assertFalse(repository.add(bad))
            assertEquals(before, readFile())
            assertEquals(listOf(a), repository.templates.first())
        }

    @Test
    fun aTornWriteLeavesThePreviousFileReadable() =
        runTest {
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            assertTrue(repository.add(a))
            failing.tearNextWrite = true
            assertFalse(repository.add(b))
            assertEquals(listOf(a), repository.templates.first())
            assertEquals(listOf(a), repository().templates.first())
            assertFalse(system.exists(folder / "templates.json.tmp"))
            assertTrue(repository.add(c))
            assertEquals(listOf(c, a), fileTemplates())
        }

    @Test
    fun aFailedMoveReturnsFalseAndLeavesNoTempFile() =
        runTest {
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            failing.failMoves = true
            assertFalse(repository.add(a))
            assertEquals(emptyList(), repository.templates.first())
            assertFalse(system.exists(file))
            assertFalse(system.exists(folder / "templates.json.tmp"))
            failing.failMoves = false
            assertTrue(repository.add(b))
            assertEquals(listOf(b), fileTemplates())
        }

    @Test
    fun aDamagedFileShowsNoTemplatesAndIsMovedAsideBeforeTheNextWrite() =
        runTest {
            writeFile("not json")
            val repository = repository()
            assertEquals(emptyList(), repository.templates.first())
            assertEquals("not json", readFile())
            assertFalse(system.exists(damagedFile))
            assertTrue(repository.add(a))
            assertEquals("not json", readFile(damagedFile))
            assertEquals(listOf(a), fileTemplates())
            assertTrue(repository.add(b))
            assertEquals("not json", readFile(damagedFile))
        }

    @Test
    fun aDamagedFileIsMovedAsideEvenWhenNothingReadItFirst() =
        runTest {
            writeFile("""{"formatVersion":1,"templates":[{"id":"x"}]}""")
            assertTrue(repository().add(a))
            assertEquals("""{"formatVersion":1,"templates":[{"id":"x"}]}""", readFile(damagedFile))
            assertEquals(listOf(a), fileTemplates())
        }

    @Test
    fun aNewerDamagedFileReplacesAnOlderOne() =
        runTest {
            system.createDirectories(folder)
            system.write(damagedFile) { writeUtf8("older") }
            writeFile("newer")
            assertTrue(repository().add(a))
            assertEquals("newer", readFile(damagedFile))
        }

    @Test
    fun aNewerFormatVersionIsKeptAsideNotOverwritten() =
        runTest {
            val newer = """{"formatVersion":2,"templates":[],"folders":[]}"""
            writeFile(newer)
            val repository = repository()
            assertEquals(emptyList(), repository.templates.first())
            assertTrue(repository.add(a))
            assertEquals(newer, readFile(damagedFile))
            assertEquals(listOf(a), fileTemplates())
        }

    @Test
    fun whenTheDamagedFileCannotBeMovedAsideNothingIsWritten() =
        runTest {
            writeFile("not json")
            val failing = FailingFileSystem(system)
            val repository = repository(failing)
            failing.failMoves = true
            assertFalse(repository.add(a))
            assertEquals("not json", readFile())
            assertEquals(emptyList(), repository.templates.first())
            failing.failMoves = false
            assertTrue(repository.add(a))
            assertEquals("not json", readFile(damagedFile))
            assertEquals(listOf(a), fileTemplates())
        }

    private fun template(
        id: String,
        name: String,
        width: Float = 0.25f,
    ) = Template(
        id = id,
        name = name,
        imageSize = ImageSize(100, 200),
        layers =
            listOf(
                TemplateLayer(
                    LayerShape.Stroke(listOf(Point(0.1f, 0.2f)), width, TipShape.Round, EndCaps.Flat),
                    RedactionStyle.Solid(),
                ),
            ),
    )
}
