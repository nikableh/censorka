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
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextOutline
import moe.nikableh.censorka.domain.document.TextSize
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

    // Written by the encoder, so a change that moves a byte of the format shows here
    private val encodedFixture = FileSystem.SYSTEM.read("src/commonTest/fixtures/settings-encoded.json".toPath()) { readUtf8() }

    /** The Settings that fixtures/settings-encoded.json holds. */
    private val fixture =
        Settings(
            themeMode = ThemeMode.Light,
            defaultFormat = DefaultFormat.Png,
            snapStepDegrees = 5,
            hapticTickOnSnap = true,
            snapToLayers = false,
            magnifier = true,
            styleHintDismissed = true,
            defaultStyle = RedactionStyle.Pixelate(0.5f),
            defaultBrush = Brush(sizePercent = 12f, caps = EndCaps.Flat),
            eraserSize = 7.5f,
            textLook = TextLook(font = TextFont.Phone("Noto Serif"), weight = 700, outline = TextOutline(on = true)),
            textSize = 12.5f,
            recentColours = listOf(0xEDEBE3, 0x1C2B3A),
            lastColour = 0x1C2B3A,
            blurStrength = 0.25f,
            pixelateStrength = 0.5f,
        )

    private suspend fun decode(text: String): Settings = SettingsSerializer.readFrom(Buffer().writeUtf8(text))

    @Test
    fun theFixtureWritesAndReadsBack() =
        runTest {
            val buffer = Buffer()
            SettingsSerializer.writeTo(fixture, buffer)
            assertEquals(encodedFixture, buffer.readUtf8())
            assertEquals(fixture, decode(encodedFixture))
            for (style in listOf(RedactionStyle.Solid(0x123456), RedactionStyle.Blur(0.25f), RedactionStyle.SmartFill)) {
                val out = Buffer()
                SettingsSerializer.writeTo(Settings(defaultStyle = style), out)
                assertEquals(style, decode(out.readUtf8()).defaultStyle)
            }
        }

    @Test
    fun theSettingsOfVersion1StayAfterAnUpdate() =
        runTest {
            val released = FileSystem.SYSTEM.read("src/commonTest/fixtures/released/settings-10.json".toPath()) { readUtf8() }
            val fileSystem = FakeFileSystem()
            fileSystem.createDirectories(path.parent!!)
            fileSystem.write(path) { writeUtf8(released) }
            val repository = repository(fileSystem, this)
            assertEquals(ThemeMode.Dark, repository.settings.first().themeMode)
            assertEquals(released, fileSystem.read(path) { readUtf8() }, "Reading writes nothing over it")

            assertTrue(repository.update { it.copy(snapToLayers = true) })
            assertEquals(decode(released).copy(snapToLayers = true), repository.settings.first())
        }

    @Test
    fun aVersionFromBeforeTheFirstReleaseIsNotRead() =
        runTest {
            assertFailsWith<CorruptionException> { decode("""{"formatVersion":${Settings.OLDEST_VERSION - 1},"themeMode":"dark"}""") }
        }

    @Test
    fun unreadableValuesFallBackAloneAndKeepTheRest() =
        runTest {
            val settings =
                decode(
                    """
                    {"formatVersion":11,"themeMode":"dark",
                     "defaultStyle":{"type":"hologram"},
                     "defaultBrush":{"sizePercent":"wide"},"eraserSizePercent":"wide","textLook":{"weight":5000},"textSizePercent":"big",
                     "recentColors":["#12345","#ABCDEF",7,"#000000","#abcdef","#111111","#222222"],
                     "lastColour":"black","blurStrength":"strong","pixelateStrength":0.25}
                    """.trimIndent(),
                )
            assertEquals(ThemeMode.Dark, settings.themeMode)
            assertEquals(RedactionStyle.Solid(), settings.defaultStyle)
            assertEquals(Brush(), settings.defaultBrush)
            assertEquals(Brush.DEFAULT_SIZE, settings.eraserSize)
            assertEquals(TextLook(), settings.textLook)
            assertEquals(TextSize.DEFAULT, settings.textSize)
            // Black is a fixed swatch, the repeat drops, and the row keeps two
            assertEquals(listOf(0xABCDEF, 0x111111), settings.recentColours)
            assertEquals(RedactionStyle.BLACK, settings.lastColour)
            assertEquals(Strength.DEFAULT, settings.blurStrength)
            assertEquals(0.25f, settings.pixelateStrength)
        }

    @Test
    fun outOfRangeValuesAreClamped() =
        runTest {
            val settings =
                decode(
                    """{"formatVersion":11,"defaultStyle":{"type":"blur","strength":9},""" +
                        """"defaultBrush":{"sizePercent":100000,"caps":"star"},"eraserSizePercent":-3,"blurStrength":9,"pixelateStrength":-1}""",
                )
            assertEquals(RedactionStyle.Blur(1f), settings.defaultStyle)
            assertEquals(Brush(sizePercent = Brush.MAX_SIZE), settings.defaultBrush)
            assertEquals(0f, settings.eraserSize)
            assertEquals(1f, settings.blurStrength)
            assertEquals(0f, settings.pixelateStrength)
        }

    @Test
    fun missingFieldsTakeDefaults() =
        runTest {
            assertEquals(Settings(themeMode = ThemeMode.Light), decode("""{"formatVersion":11,"themeMode":"light"}"""))
        }

    /** Version 1.0.0 called the magnifier a loupe, and its files keep that choice. */
    @Test
    fun theMagnifierReadsItsOldKey() =
        runTest {
            assertEquals(Settings(magnifier = false), decode("""{"formatVersion":11,"loupe":false}"""))
        }

    /** Version 1.0.0 had a step of 1 degree. */
    @Test
    fun aStepOfOneDegreeReadsAsTheDefault() =
        runTest {
            assertEquals(Settings(), decode("""{"formatVersion":11,"snapStepDegrees":1}"""))
        }

    @Test
    fun unknownFieldsAndValuesFromANewerVersionAreIgnored() =
        runTest {
            val settings = decode("""{"formatVersion":12,"themeMode":"sepia","snapStepDegrees":7,"newThing":true}""")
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
            SettingsSerializer.writeTo(Settings(formatVersion = 0, magnifier = false), buffer)
            val text = buffer.readUtf8()
            assertTrue(""""formatVersion": 11""" in text, text)
            assertEquals(Settings(magnifier = false), decode(text))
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
