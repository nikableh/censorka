package moe.nikableh.censorka.domain.text

import okio.Buffer

// The tables of a font file, as far as FontFile reads them

internal fun table(write: Buffer.() -> Unit): ByteArray = Buffer().apply(write).readByteArray()

internal fun names(vararg names: Pair<Int, String>) =
    table {
        writeShort(0).writeShort(names.size).writeShort(6 + names.size * 12)
        var at = 0
        for ((id, name) in names) {
            writeShort(3)
                .writeShort(1)
                .writeShort(0x409)
                .writeShort(id)
                .writeShort(name.length * 2)
                .writeShort(at)
            at += name.length * 2
        }
        for ((_, name) in names) name.forEach { writeShort(it.code) }
    }

internal fun os2(
    weight: Int,
    italic: Boolean,
) = table {
    write(ByteArray(4)).writeShort(weight).write(ByteArray(56)).writeShort(if (italic) 1 else 0)
}

internal fun axes(vararg axes: Triple<String, Int, Int>) =
    table {
        writeInt(0x10000)
            .writeShort(16)
            .writeShort(2)
            .writeShort(axes.size)
            .writeShort(20)
            .writeShort(0)
            .writeShort(0)
        for ((tag, min, max) in axes) {
            writeUtf8(tag)
                .writeInt(min shl 16)
                .writeInt(min shl 16)
                .writeInt(max shl 16)
                .writeShort(0)
                .writeShort(0)
        }
    }

/** A to Z and the Cyrillic letters. */
internal val basicLetters =
    table {
        writeShort(0)
            .writeShort(1)
            .writeShort(3)
            .writeShort(1)
            .writeInt(12)
        writeShort(4)
            .writeShort(40)
            .writeShort(0)
            .writeShort(6)
            .writeShort(0)
            .writeShort(0)
            .writeShort(0)
        for (last in listOf('Z'.code, 0x44F, 0xFFFF)) writeShort(last)
        writeShort(0)
        for (first in listOf('A'.code, 0x410, 0xFFFF)) writeShort(first)
        write(ByteArray(12))
    }

internal fun fontOf(
    tables: Map<String, ByteArray>,
    start: Int = 0,
): ByteArray =
    table {
        writeInt(0x00010000).writeShort(tables.size).write(ByteArray(6))
        var at = start + 12 + tables.size * 16
        for ((tag, bytes) in tables) {
            writeUtf8(tag).writeInt(0).writeInt(at).writeInt(bytes.size)
            at += bytes.size
        }
        tables.values.forEach(::write)
    }

/** A font file of one weight that calls itself [name]. */
internal fun namedFont(name: String): ByteArray =
    fontOf(mapOf("OS/2" to os2(400, italic = false), "cmap" to basicLetters, "name" to names(1 to name)))
