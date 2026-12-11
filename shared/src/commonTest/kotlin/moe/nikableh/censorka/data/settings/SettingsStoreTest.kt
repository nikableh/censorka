package moe.nikableh.censorka.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.settings.DefaultFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.ThemeMode
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SettingsStoreTest {
    private val path = "/data/settings.json".toPath()

    private suspend fun decode(text: String): Settings = SettingsSerializer.readFrom(Buffer().writeUtf8(text))

    @Test
    fun readsTheVersion1Fixture() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v1.json".toPath()) { readUtf8() }
            assertEquals(
                Settings(
                    formatVersion = 1,
                    themeMode = ThemeMode.Dark,
                    saveTarget = SaveTarget.SameFolder,
                    defaultFormat = DefaultFormat.Webp,
                    snapStepDegrees = 45,
                    hapticTickOnSnap = false,
                    snapToLayers = false,
                    loupe = false,
                ),
                decode(fixture),
            )
        }

    @Test
    fun missingFieldsTakeDefaults() =
        runTest {
            assertEquals(Settings(themeMode = ThemeMode.Light), decode("""{"formatVersion":1,"themeMode":"light"}"""))
        }

    @Test
    fun unknownFieldsAndValuesFromANewerVersionAreIgnored() =
        runTest {
            val settings = decode("""{"formatVersion":9,"themeMode":"sepia","snapStepDegrees":7,"newThing":true}""")
            assertEquals(ThemeMode.System, settings.themeMode)
            assertEquals(15, settings.snapStepDegrees)
        }

    @Test
    fun brokenJsonIsCorruption() =
        runTest {
            assertFailsWith<CorruptionException> { decode("""{"themeMode":""") }
        }

    @Test
    fun writesTheCurrentFormatVersion() =
        runTest {
            val buffer = Buffer()
            SettingsSerializer.writeTo(Settings(formatVersion = 0, loupe = false), buffer)
            val text = buffer.readUtf8()
            assertTrue(""""formatVersion": 1""" in text, text)
            assertEquals(Settings(loupe = false), decode(text))
        }

    @Test
    fun repositoryRoundTripsThroughTheFile() =
        runTest {
            val fileSystem = FakeFileSystem()
            fileSystem.createDirectories(path.parent!!)
            val repository = repository(fileSystem, this)
            assertEquals(Settings(), repository.settings.first())
            assertTrue(repository.update { it.copy(themeMode = ThemeMode.Dark) })
            assertEquals(ThemeMode.Dark, repository.settings.first().themeMode)
            assertTrue(""""dark"""" in fileSystem.read(path) { readUtf8() })
        }

    @Test
    fun damagedFileIsReplacedWithDefaults() =
        runTest {
            val fileSystem = FakeFileSystem()
            fileSystem.createDirectories(path.parent!!)
            fileSystem.write(path) { writeUtf8("not json") }
            assertEquals(Settings(), repository(fileSystem, this).settings.first())
        }

    private fun repository(
        fileSystem: FileSystem,
        scope: TestScope,
    ) = DataStoreSettingsRepository(
        DataStoreFactory.create(
            storage = OkioStorage(fileSystem, SettingsSerializer) { path },
            corruptionHandler = ReplaceFileCorruptionHandler { Settings() },
            scope = scope.backgroundScope,
        ),
    )
}
