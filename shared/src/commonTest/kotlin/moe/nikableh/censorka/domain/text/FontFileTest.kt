package moe.nikableh.censorka.domain.text

import okio.IOException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontFileTest {
    private class ByteArrayBytes(
        private val bytes: ByteArray,
    ) : FontBytes {
        override val size: Long get() = bytes.size.toLong()

        override fun read(
            offset: Long,
            count: Int,
        ): ByteArray = bytes.copyOfRange(offset.toInt(), offset.toInt() + count)
    }

    private fun open(bytes: ByteArray) = FontFile.open(ByteArrayBytes(bytes))

    private val variable =
        fontOf(
            mapOf(
                "OS/2" to os2(400, italic = false),
                "cmap" to basicLetters,
                "fvar" to axes(Triple("wght", 100, 900), Triple("wdth", 75, 125)),
                "name" to names(1 to "Test Light", 4 to "Test Light Regular", 16 to "Test"),
            ),
        )

    @Test
    fun aFontSaysWhatItIs() {
        val face = open(variable).faces.single()
        assertEquals("Test", face.family)
        assertEquals("Test Light Regular", face.fullName)
        val traits = listOf(face).traits()
        assertEquals(FontWeights.Sliding(100..900), traits.weights)
        assertEquals(75..125, traits.widths)
        assertFalse(traits.italic)
    }

    @Test
    fun filesOfOneFamilyGiveItsWeights() {
        fun face(
            weight: Int,
            italic: Boolean,
        ) = open(fontOf(mapOf("OS/2" to os2(weight, italic), "name" to names(1 to "Test")))).faces.single()

        val traits = listOf(face(700, false), face(400, false), face(400, true)).traits()
        assertEquals(FontWeights.Steps(listOf(400, 700)), traits.weights)
        assertEquals(400, traits.weights.nearest(500))
        assertEquals(null, traits.widths)
        assertTrue(traits.italic)
    }

    @Test
    fun aFontSaysWhichLettersItHas() {
        val letters = open(variable).letters(0)
        assertTrue(letters.cover("AZ"))
        assertTrue(letters.cover("\u0410\u044F"))
        assertFalse(letters.cover("A\u4E2D"))
    }

    @Test
    fun aCollectionHoldsSeveralFonts() {
        val head = 12 + 2 * 4
        val first = fontOf(mapOf("name" to names(1 to "One")), start = head)
        val second = fontOf(mapOf("name" to names(1 to "Two")), start = head + first.size)
        val file =
            table {
                writeUtf8("ttcf")
                    .writeInt(0x00010000)
                    .writeInt(2)
                    .writeInt(head)
                    .writeInt(head + first.size)
                write(first).write(second)
            }
        assertEquals(listOf("One", "Two"), open(file).faces.map { it.family })
    }

    @Test
    fun otherFilesAreNoFonts() {
        assertFailsWith<IOException> { open(ByteArray(0)) }
        assertFailsWith<IOException> { open("<html>not a font</html>".encodeToByteArray()) }
        assertFailsWith<IOException> { open(fontOf(mapOf("OS/2" to os2(400, false)))).faces }
    }

    /** The files come from anywhere, so a damaged one may only ever throw what the app catches. */
    @Test
    fun aDamagedFontThrowsNothingElse() {
        fun read(bytes: ByteArray) {
            try {
                val file = open(bytes)
                file.faces
                file.letters(0).cover("AZ")
            } catch (_: IOException) {
                return
            }
        }
        for (length in variable.indices) read(variable.copyOf(length))
        val random = Random(7)
        repeat(20_000) {
            val bytes = variable.copyOf()
            repeat(random.nextInt(1, 5)) {
                bytes[random.nextInt(bytes.size)] =
                    listOf(0, -1, 127, -128, random.nextInt()).random(random).toByte()
            }
            read(bytes)
        }
    }
}
