package moe.nikableh.censorka.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.settings.DefaultFormat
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

    private val version5 =
        Settings(
            formatVersion = 5,
            themeMode = ThemeMode.Light,
            defaultFormat = DefaultFormat.Png,
            snapStepDegrees = 5,
            hapticTickOnSnap = true,
            snapToLayers = false,
            loupe = true,
            defaultStyle = RedactionStyle.Pixelate(0.5f),
            defaultBrush = Brush(sizePercent = 12f, caps = EndCaps.Flat),
            recentColours = listOf(0xEDEBE3, 0x1C2B3A),
        )

    /** Widths before version 5 were in image pixels or dp, so only the caps carry over. */
    private val olderBrush = Brush(caps = EndCaps.Flat)

    private suspend fun decode(text: String): Settings = SettingsSerializer.readFrom(Buffer().writeUtf8(text))

    @Test
    fun readsTheVersion1Fixture() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v1.json".toPath()) { readUtf8() }
            assertEquals(
                Settings(
                    formatVersion = 1,
                    themeMode = ThemeMode.Dark,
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
    fun version1FilesGetTheVersion2Defaults() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v1.json".toPath()) { readUtf8() }
            val settings = decode(fixture)
            assertEquals(RedactionStyle.Solid(), settings.defaultStyle)
            assertEquals(Brush(), settings.defaultBrush)
            assertEquals(emptyList(), settings.recentColours)
        }

    @Test
    fun readsTheVersion2FixtureWithoutItsTip() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v2.json".toPath()) { readUtf8() }
            assertEquals(version5.copy(formatVersion = 2, defaultBrush = olderBrush), decode(fixture))
        }

    @Test
    fun readsTheVersion3FixtureWithoutItsSaveTargetOrWidth() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v3.json".toPath()) { readUtf8() }
            assertEquals(version5.copy(formatVersion = 3, defaultBrush = olderBrush), decode(fixture))
        }

    @Test
    fun readsTheVersion4FixtureWithoutItsWidth() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v4.json".toPath()) { readUtf8() }
            assertEquals(version5.copy(formatVersion = 4, defaultBrush = olderBrush), decode(fixture))
        }

    @Test
    fun readsTheVersion5Fixture() =
        runTest {
            val fixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-v5.json".toPath()) { readUtf8() }
            assertEquals(version5, decode(fixture))
        }

    @Test
    fun version5RoundTrips() =
        runTest {
            val buffer = Buffer()
            SettingsSerializer.writeTo(version5, buffer)
            assertEquals(version5, decode(buffer.readUtf8()))
            for (style in listOf(RedactionStyle.Solid(0x123456), RedactionStyle.Blur(0.25f), RedactionStyle.SmartFill)) {
                val out = Buffer()
                SettingsSerializer.writeTo(Settings(defaultStyle = style), out)
                assertEquals(style, decode(out.readUtf8()).defaultStyle)
            }
        }

    @Test
    fun unreadableValuesFallBackAloneAndKeepTheRest() =
        runTest {
            val settings =
                decode(
                    """
                    {"formatVersion":5,"themeMode":"dark",
                     "defaultStyle":{"type":"hologram"},
                     "defaultBrush":{"sizePercent":"wide"},
                     "recentColors":["#12345","#ABCDEF",7,"#000000","#abcdef","#111111","#222222"]}
                    """.trimIndent(),
                )
            assertEquals(ThemeMode.Dark, settings.themeMode)
            assertEquals(RedactionStyle.Solid(), settings.defaultStyle)
            assertEquals(Brush(), settings.defaultBrush)
            // Black is a fixed swatch, the repeat drops, and the row keeps two
            assertEquals(listOf(0xABCDEF, 0x111111), settings.recentColours)
        }

    @Test
    fun outOfRangeValuesAreClamped() =
        runTest {
            val settings =
                decode(
                    """{"formatVersion":5,"defaultStyle":{"type":"blur","strength":9},"defaultBrush":{"sizePercent":100000,"caps":"star"}}""",
                )
            assertEquals(RedactionStyle.Blur(1f), settings.defaultStyle)
            assertEquals(Brush(sizePercent = Brush.sizeScale.max), settings.defaultBrush)
        }

    @Test
    fun missingFieldsTakeDefaults() =
        runTest {
            assertEquals(Settings(formatVersion = 1, themeMode = ThemeMode.Light), decode("""{"formatVersion":1,"themeMode":"light"}"""))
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
            assertTrue(""""formatVersion": 5""" in text, text)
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
