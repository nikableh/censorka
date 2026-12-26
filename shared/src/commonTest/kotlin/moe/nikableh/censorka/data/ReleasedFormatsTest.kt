package moe.nikableh.censorka.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.nikableh.censorka.data.draft.DraftCodec
import moe.nikableh.censorka.data.settings.SettingsSerializer
import moe.nikableh.censorka.domain.settings.Settings
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Every format a released version of the app wrote, in fixtures/released, reads and loses nothing. A user who updates has
 * these files, so a failure here is fixed in the code. The files are never edited or deleted.
 */
class ReleasedFormatsTest {
    private val released = "src/commonTest/fixtures/released".toPath()

    /** Keys the app has no use for any more. Nothing the user made or chose may be among them. */
    private val dropped = setOf("$.formatVersion", "$.hasUnexportedChanges")

    private fun files(name: String): Map<Int, String> =
        FileSystem.SYSTEM
            .list(released)
            .filter { it.name.startsWith("$name-") }
            .associate { it.name.removeSurrounding("$name-", ".json").toInt() to FileSystem.SYSTEM.read(it) { readUtf8() } }

    @Test
    fun everyReleasedDraftReadsAndLosesNothing() {
        val drafts = files("draft")
        assertEquals(DraftCodec.OLDEST_VERSION, drafts.keys.min())
        for ((version, text) in drafts) {
            val draft = assertNotNull(DraftCodec.decode(text), "Version $version")
            val written = Json.parseToJsonElement(DraftCodec.encode(draft))
            assertEquals(DraftCodec.FORMAT_VERSION, written.version())
            assertKept(Json.parseToJsonElement(text), written, "$")
        }
    }

    @Test
    fun everyReleasedSettingsFileReadsAndLosesNothing() =
        runTest {
            val settings = files("settings")
            assertEquals(Settings.OLDEST_VERSION, settings.keys.min())
            for (text in settings.values) {
                val written = Json.parseToJsonElement(rewriteSettings(text))
                assertEquals(Settings.FORMAT_VERSION, written.version())
                assertKept(Json.parseToJsonElement(text), written, "$")
            }
        }

    /** One draft holds one value of some of these, so the file alone cannot show that the others still read. */
    @Test
    fun everyValueVersion1CouldWriteStillReads() {
        val text = files("draft").getValue(25)
        val values =
            mapOf(
                """"aspect":"fourThree"""" to listOf("free", "original", "square", "sixteenNine").map { """"aspect":"$it"""" },
                """"shape":"lasso"""" to listOf("rectangle", "ellipse", "polygon").map { """"shape":"$it"""" },
                """"format":"webp"""" to listOf("png", "jpeg").map { """"format":"$it"""" },
            )
        for ((old, others) in values) {
            for (other in others) {
                val changed = text.replace(old, other)
                assertNotEquals(text, changed, old)
                assertNotNull(DraftCodec.decode(changed), other)
            }
        }
    }

    /** One value that no longer reads would reset the whole file. */
    @Test
    fun everySettingVersion1CouldWriteStays() =
        runTest {
            val text = files("settings").getValue(10)
            val values =
                mapOf(
                    """"themeMode": "dark"""" to listOf("system", "light").map { """"themeMode": "$it"""" },
                    """"defaultFormat": "webp"""" to listOf("sameAsOriginal", "png", "jpeg").map { """"defaultFormat": "$it"""" },
                    """"snapStepDegrees": 30""" to listOf(5, 10, 15, 45, 90).map { """"snapStepDegrees": $it""" },
                )
            for ((old, others) in values) {
                for (other in others) {
                    val changed = text.replace(old, other)
                    assertNotEquals(text, changed, old)
                    assertKept(Json.parseToJsonElement(changed), Json.parseToJsonElement(rewriteSettings(changed)), "$")
                }
            }
        }

    private suspend fun rewriteSettings(text: String): String {
        val written = Buffer()
        SettingsSerializer.writeTo(SettingsSerializer.readFrom(Buffer().writeUtf8(text)), written)
        return written.readUtf8()
    }

    private fun JsonElement.version() = jsonObject.getValue("formatVersion").jsonPrimitive.int

    /** Whether [new] has all of [old]. It may have more. */
    private fun assertKept(
        old: JsonElement,
        new: JsonElement?,
        path: String,
    ) {
        when (old) {
            is JsonObject -> {
                assertTrue(new is JsonObject, path)
                for ((key, value) in old) if ("$path.$key" !in dropped) assertKept(value, new[key], "$path.$key")
            }

            is JsonArray -> {
                assertTrue(new is JsonArray, path)
                assertEquals(old.size, new.size, path)
                old.forEachIndexed { i, value -> assertKept(value, new[i], "$path[$i]") }
            }

            else -> {
                assertEquals(old, new, path)
            }
        }
    }
}
