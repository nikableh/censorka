package moe.nikableh.censorka.domain.text

import okio.IOException

/** A font file, read a piece at a time, since a phone's largest is over 20 MB. */
interface FontBytes {
    val size: Long

    /** [count] bytes from [offset] on, which lie inside the file. */
    fun read(
        offset: Long,
        count: Int,
    ): ByteArray
}

/** An axis a variable font moves along. */
data class FontAxis(
    val tag: String,
    val min: Float,
    val max: Float,
) {
    companion object {
        const val WEIGHT = "wght"
        const val WIDTH = "wdth"
        const val SLANT = "slnt"
        const val ITALIC = "ital"
        const val OPTICAL_SIZE = "opsz"
    }
}

/** What one font of a file says of itself. [index] is its place in a collection. */
data class FontFace(
    val index: Int,
    val family: String,
    val fullName: String,
    val weight: Int,
    val italic: Boolean,
    val axes: List<FontAxis>,
) {
    fun axis(tag: String): FontAxis? = axes.find { it.tag == tag }
}

/**
 * Reads what TrueType and OpenType files say of themselves. The files come from anywhere, so every offset in them is
 * checked, and one that does not hold throws [IOException].
 */
class FontFile private constructor(
    private val bytes: FontBytes,
    private val starts: List<Long>,
) {
    val faces: List<FontFace> by lazy { starts.mapIndexed(::face) }

    /** The letters of the font at [index], as code points. */
    fun letters(index: Int): FontLetters {
        val table = tables(starts[index])["cmap"] ?: throw IOException("A font has no letters")
        val count = table.u16(2)
        val maps =
            (0 until minOf(count, MAX_RECORDS)).map { record ->
                val at = 4L + record * 8
                Triple(table.u16(at), table.u16(at + 2), table.u32(at + 4))
            }
        val (_, _, offset) =
            maps.find { (platform, encoding, _) -> (platform == WINDOWS && encoding == 10) || (platform == 0 && encoding in 4..6) }
                ?: maps.find { (platform, encoding, _) -> (platform == WINDOWS && encoding == 1) || (platform == 0 && encoding <= 3) }
                ?: return FontLetters(IntArray(0))
        return when (table.u16(offset)) {
            4 -> table.segments(offset)
            12 -> table.groups(offset)
            else -> FontLetters(IntArray(0))
        }
    }

    private fun face(
        index: Int,
        start: Long,
    ): FontFace {
        val tables = tables(start)
        val names = tables["name"]?.names().orEmpty()
        val family = names[TYPOGRAPHIC_FAMILY] ?: names[FAMILY] ?: throw IOException("A font has no name")
        val os2 = tables["OS/2"]
        return FontFace(
            index = index,
            family = family,
            fullName = names[FULL_NAME] ?: family,
            weight = os2?.u16(4)?.takeIf { it in 1..1000 } ?: 400,
            italic = os2 != null && os2.size >= 64 && os2.u16(62) and 1 != 0,
            axes = tables["fvar"]?.axes().orEmpty(),
        )
    }

    private fun tables(start: Long): Map<String, Table> {
        val file = Table(0, bytes.size)
        val count = file.u16(start + 4)
        if (count > MAX_RECORDS) throw IOException("A font has $count tables")
        return (0 until count).associate { record ->
            val at = start + 12 + record * 16
            val offset = file.u32(at + 8)
            val length = file.u32(at + 12)
            if (offset + length > bytes.size) throw IOException("A font is cut short")
            file.tag(at) to Table(offset, length)
        }
    }

    /** A piece of the file, whose offsets count from its start. */
    private inner class Table(
        private val start: Long,
        val size: Long,
    ) {
        fun read(
            at: Long,
            count: Int,
        ): ByteArray {
            if (at < 0 || count < 0 || at + count > size) throw IOException("A font points outside itself")
            return bytes.read(start + at, count)
        }

        fun u16(at: Long): Int = read(at, 2).u16(0)

        fun u32(at: Long): Long = read(at, 4).u32(0)

        fun tag(at: Long): String = read(at, 4).decodeToString()

        fun names(): Map<Int, String> {
            val count = u16(2)
            val strings = u16(4)
            val records = read(6, minOf(count, MAX_NAMES) * 12)
            val best = HashMap<Int, Pair<Int, String>>()
            for (record in 0 until records.size / 12) {
                val at = record * 12
                val platform = records.u16(at)
                val name = records.u16(at + 6)
                if (name != FAMILY && name != FULL_NAME && name != TYPOGRAPHIC_FAMILY) continue
                val rank =
                    when {
                        platform == WINDOWS && records.u16(at + 4) == ENGLISH -> 3
                        platform == 0 || platform == WINDOWS -> 2
                        else -> 1
                    }
                if ((best[name]?.first ?: 0) >= rank) continue
                val text = read(strings.toLong() + records.u16(at + 10), records.u16(at + 8))
                val decoded = if (rank == 1) text.decodeToString() else text.utf16()
                val shown = decoded.filterNot { it.isISOControl() }.trim().take(MAX_NAME)
                if (shown.isNotEmpty()) best[name] = rank to shown
            }
            return best.mapValues { it.value.second }
        }

        fun axes(): List<FontAxis> {
            val offset = u16(4).toLong()
            val count = u16(8)
            val length = u16(10)
            if (length < 20) throw IOException("A font's axes are cut short")
            return (0 until minOf(count, MAX_RECORDS)).map { axis ->
                val at = offset + axis.toLong() * length
                FontAxis(tag(at), fixed(at + 4), fixed(at + 12))
            }
        }

        private fun fixed(at: Long): Float = u32(at).toInt() / 65536f

        fun segments(at: Long): FontLetters {
            val length = u16(at + 2)
            val table = read(at, minOf(length.toLong(), size - at).toInt())
            if (table.size < 16) throw IOException("A font's letters are cut short")
            val count = table.u16(6) / 2
            if (16 + count * 8 > table.size) throw IOException("A font's letters are cut short")
            val ranges = IntArray(count * 2)
            for (segment in 0 until count) {
                ranges[segment * 2] = table.u16(16 + count * 2 + segment * 2)
                ranges[segment * 2 + 1] = table.u16(14 + segment * 2)
            }
            return FontLetters(ranges)
        }

        fun groups(at: Long): FontLetters {
            val count = u32(at + 12)
            if (count > MAX_GROUPS) throw IOException("A font has $count groups of letters")
            val table = read(at + 16, count.toInt() * 12)
            return FontLetters(
                IntArray(count.toInt() * 2) { table.u32(it / 2 * 12 + it % 2 * 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
            )
        }
    }

    companion object {
        /** Throws [IOException] for a file that is no TrueType or OpenType font. */
        fun open(bytes: FontBytes): FontFile {
            if (bytes.size < 12) throw IOException("Not a font")
            val head = bytes.read(0, 12)
            val starts =
                when (head.u32(0)) {
                    0x00010000L, TRUE, OTTO -> {
                        listOf(0L)
                    }

                    TTCF -> {
                        val count = head.u32(8)
                        if (count !in 1..MAX_RECORDS || 12 + count * 4 > bytes.size) throw IOException("Not a font collection")
                        val offsets = bytes.read(12, count.toInt() * 4)
                        List(count.toInt()) { offsets.u32(it * 4) }
                    }

                    else -> {
                        throw IOException("Not a font")
                    }
                }
            if (starts.any { it + 12 > bytes.size }) throw IOException("A font points outside itself")
            return FontFile(bytes, starts)
        }

        private const val TRUE = 0x74727565L
        private const val OTTO = 0x4F54544FL
        private const val TTCF = 0x74746366L
        private const val WINDOWS = 3
        private const val ENGLISH = 0x409
        private const val FAMILY = 1
        private const val FULL_NAME = 4
        private const val TYPOGRAPHIC_FAMILY = 16
        private const val MAX_RECORDS = 256
        private const val MAX_NAMES = 4_096
        private const val MAX_NAME = 128
        private const val MAX_GROUPS = 200_000L
    }
}

/** The code points a font has letters for, as pairs of first and last. */
class FontLetters(
    private val ranges: IntArray,
) {
    operator fun contains(codePoint: Int): Boolean = (ranges.indices step 2).any { codePoint in ranges[it]..ranges[it + 1] }

    /** Whether the font has every letter and digit of [words]. Signs, spaces and emoji may come from another font. */
    fun cover(words: String): Boolean {
        var at = 0
        while (at < words.length) {
            val high = words[at++]
            val pair = high.isHighSurrogate() && at < words.length && words[at].isLowSurrogate()
            val code = if (pair) 0x10000 + ((high.code - 0xD800) shl 10) + (words[at++].code - 0xDC00) else high.code
            if (!pair && high.isLetterOrDigit() && code !in this) return false
        }
        return true
    }
}

private fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xFF shl 8) or (this[at + 1].toInt() and 0xFF)

private fun ByteArray.u32(at: Int): Long = (u16(at).toLong() shl 16) or u16(at + 2).toLong()

private fun ByteArray.utf16(): String = CharArray(size / 2) { u16(it * 2).toChar() }.concatToString()
