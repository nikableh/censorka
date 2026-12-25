package moe.nikableh.censorka.domain.metadata

import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * [source], EXIF's TIFF block, made fit for a redacted copy of [size]. Null when it does not parse.
 *
 * The block is changed in place, because a maker note may point at its own data by position. Tags in [DROPPED_TAGS] go, and
 * so does any value that holds a JPEG. The second directory, which is the embedded thumbnail, is cut off. Then every byte
 * that no remaining tag refers to is cleared, so nothing dropped is still in there.
 */
internal fun cleanExif(
    source: ByteArray,
    size: ImageSize,
): ByteArray? {
    val tiff = Tiff.of(source.copyOf()) ?: return null
    val used = BooleanArray(source.size)
    used.fill(true, 0, Tiff.HEADER)
    if (tiff.clean(tiff.root, Directory.Main, size, used, mutableSetOf()) == 0) return null
    val end = used.lastIndexOf(true) + 1
    for (i in 0 until end) if (!used[i]) tiff.bytes[i] = 0
    return tiff.bytes.copyOf(end)
}

/** What the tags of [block] say. Tags every encoder writes, such as the size, count for nothing. */
internal fun exifKinds(block: ByteArray): Set<MetadataKind> {
    val tiff = Tiff.of(block) ?: return emptySet()
    val kinds = mutableSetOf<MetadataKind>()
    val main = tiff.entries(tiff.root)
    val exif = main.firstOrNull { it.tag == EXIF_POINTER }?.let { tiff.entries(tiff.pointer(it)) }.orEmpty()
    for (entry in main + exif) {
        val kind = TAG_KINDS[entry.tag] ?: continue
        if (!tiff.isBlank(entry)) kinds += kind
    }
    if (tiff.coordinates().any { !tiff.isBlank(it) }) kinds += MetadataKind.Location
    return kinds
}

/** Android clears the coordinates and leaves their tags when an app may not see the location. */
internal fun hidesLocation(block: ByteArray): Boolean {
    val tiff = Tiff.of(block) ?: return false
    val coordinates = tiff.coordinates()
    return coordinates.isNotEmpty() && coordinates.all(tiff::isBlank)
}

private fun Tiff.coordinates(): List<Entry> {
    val gps = entries(root).firstOrNull { it.tag == GPS_POINTER } ?: return emptyList()
    return entries(pointer(gps)).filter { it.tag == GPS_LATITUDE || it.tag == GPS_LONGITUDE }
}

private enum class Directory { Main, Exif, Gps, Other }

private class Entry(
    /** Where its 12 bytes start. */
    val at: Int,
    val tag: Int,
    val type: Int,
    val valueAt: Int,
    val valueSize: Int,
)

/** Reads and writes the numbers of a TIFF block in its own byte order. */
private class Tiff(
    val bytes: ByteArray,
    private val little: Boolean,
) {
    val root: Int get() = u32(4).toOffset()

    fun u16(at: Int): Int = if (little) u8(at) or (u8(at + 1) shl 8) else (u8(at) shl 8) or u8(at + 1)

    fun u32(at: Int): Long =
        if (little) u16(at).toLong() or (u16(at + 2).toLong() shl 16) else (u16(at).toLong() shl 16) or u16(at + 2).toLong()

    fun put16(
        at: Int,
        value: Int,
    ) {
        bytes[at] = (if (little) value else value shr 8).toByte()
        bytes[at + 1] = (if (little) value shr 8 else value).toByte()
    }

    fun put32(
        at: Int,
        value: Int,
    ) {
        put16(at, if (little) value else value ushr 16)
        put16(at + 2, if (little) value ushr 16 else value)
    }

    fun pointer(entry: Entry): Int = u32(entry.at + 8).toOffset()

    /** The entries of the directory at [at] whose values lie inside the block. */
    fun entries(at: Int): List<Entry> {
        if (at < HEADER || at + 2 > bytes.size) return emptyList()
        val count = u16(at)
        if (at + 2 + count * ENTRY > bytes.size) return emptyList()
        return (0 until count).mapNotNull { entry(at + 2 + it * ENTRY) }
    }

    private fun entry(at: Int): Entry? {
        val type = u16(at + 2)
        val unit = TYPE_SIZES[type] ?: return null
        val size = u32(at + 4) * unit
        val valueAt = if (size <= INLINE) (at + 8).toLong() else u32(at + 8)
        if (size == 0L || valueAt + size > bytes.size) return null
        return Entry(at, u16(at), type, valueAt.toInt(), size.toInt())
    }

    fun isBlank(entry: Entry): Boolean {
        // A comment starts with 8 bytes that name its character set
        val start = if (entry.tag == USER_COMMENT) entry.valueAt + 8 else entry.valueAt
        return (start until entry.valueAt + entry.valueSize).all { bytes[it] == 0.toByte() || bytes[it] == ' '.code.toByte() }
    }

    /** Rewrites the directory at [at] with the entries that stay, marks their bytes in [used] and returns their count. */
    fun clean(
        at: Int,
        directory: Directory,
        size: ImageSize,
        used: BooleanArray,
        seen: MutableSet<Int>,
    ): Int {
        if (!seen.add(at)) return 0
        val stay = entries(at).filter { stays(it, directory, size, used, seen) }
        val kept = stay.map { bytes.copyOfRange(it.at, it.at + ENTRY) }
        // An inline value moves with its entry, so only the others have bytes of their own
        for (entry in stay) if (entry.valueSize > INLINE) used.fill(true, entry.valueAt, entry.valueAt + entry.valueSize)
        if (kept.isEmpty()) return 0
        put16(at, kept.size)
        kept.forEachIndexed { i, entry ->
            val to = at + 2 + i * ENTRY
            entry.copyInto(bytes, to)
            correct(to, directory, size)
        }
        val next = at + 2 + kept.size * ENTRY
        val end = minOf(next + 4, bytes.size)
        bytes.fill(0, next, end)
        used.fill(true, at, end)
        return kept.size
    }

    private fun stays(
        entry: Entry,
        directory: Directory,
        size: ImageSize,
        used: BooleanArray,
        seen: MutableSet<Int>,
    ): Boolean =
        when {
            entry.tag in DROPPED_TAGS -> false
            directory == Directory.Main && entry.tag == EXIF_POINTER -> clean(pointer(entry), Directory.Exif, size, used, seen) > 0
            directory == Directory.Main && entry.tag == GPS_POINTER -> clean(pointer(entry), Directory.Gps, size, used, seen) > 0
            directory == Directory.Exif && entry.tag == INTEROP_POINTER -> clean(pointer(entry), Directory.Other, size, used, seen) > 0
            directory == Directory.Gps && entry.type in GPS_CLEARED_TYPES && isBlank(entry) -> false
            else -> !bytes.holdsJpeg(entry.valueAt, entry.valueAt + entry.valueSize)
        }

    private fun correct(
        at: Int,
        directory: Directory,
        size: ImageSize,
    ) {
        when (directory to u16(at)) {
            Directory.Main to ORIENTATION, Directory.Exif to COLOUR_SPACE -> setNumber(at, SHORT, 1)
            Directory.Main to IMAGE_WIDTH, Directory.Exif to PIXEL_WIDTH -> setNumber(at, LONG, size.width)
            Directory.Main to IMAGE_HEIGHT, Directory.Exif to PIXEL_HEIGHT -> setNumber(at, LONG, size.height)
        }
    }

    private fun setNumber(
        at: Int,
        type: Int,
        value: Int,
    ) {
        put16(at + 2, type)
        put32(at + 4, 1)
        put32(at + 8, 0)
        if (type == SHORT) put16(at + 8, value) else put32(at + 8, value)
    }

    private fun u8(at: Int): Int = bytes[at].toInt() and 0xFF

    private fun Long.toOffset(): Int = if (this in 0..bytes.size) toInt() else 0

    companion object {
        const val HEADER = 8
        const val ENTRY = 12
        const val INLINE = 4
        const val SHORT = 3
        const val LONG = 4
        val TYPE_SIZES =
            mapOf(
                1 to 1,
                2 to 1,
                3 to 2,
                4 to 4,
                5 to 8,
                6 to 1,
                7 to 1,
                8 to 2,
                9 to 4,
                10 to 8,
                11 to 4,
                12 to 8,
                13 to 4,
                129 to 1,
            )

        fun of(bytes: ByteArray): Tiff? {
            if (bytes.size < HEADER) return null
            val little =
                when (bytes.copyOf(4).toList()) {
                    listOf<Byte>(0x49, 0x49, 0x2A, 0) -> true
                    listOf<Byte>(0x4D, 0x4D, 0, 0x2A) -> false
                    else -> return null
                }
            return Tiff(bytes, little)
        }
    }
}

private const val IMAGE_WIDTH = 0x0100
private const val IMAGE_HEIGHT = 0x0101
private const val ORIENTATION = 0x0112
private const val EXIF_POINTER = 0x8769
private const val GPS_POINTER = 0x8825
private const val INTEROP_POINTER = 0xA005
private const val COLOUR_SPACE = 0xA001
private const val PIXEL_WIDTH = 0xA002
private const val PIXEL_HEIGHT = 0xA003
private const val USER_COMMENT = 0x9286
private const val GPS_LATITUDE = 0x0002
private const val GPS_LONGITUDE = 0x0004

/** Text and fractions. A single zero byte can be a real answer, such as an altitude above the sea. */
private val GPS_CLEARED_TYPES = setOf(2, 5)

/** Tags that point at or hold pixels, or a whole block of another kind that is read and cleaned on its own. */
private val DROPPED_TAGS =
    setOf(
        // Pixel strips, tiles, further directories and JPEG previews
        0x0111,
        0x0117,
        0x0144,
        0x0145,
        0x014A,
        0x0201,
        0x0202,
        // XMP, IPTC, Photoshop, a colour profile the sRGB copy no longer has, and a raw converter's private data
        0x02BC,
        0x83BB,
        0x8649,
        0x8773,
        0xC634,
        // The original's file name in a raw file
        0xC68B,
        // Padding
        0xEA1C,
        0xEA1D,
    )

private val TAG_KINDS: Map<Int, MetadataKind> =
    buildMap {
        listOf(0x0132, 0x9003, 0x9004).forEach { put(it, MetadataKind.Dates) }
        // Make, model, exposure, sensitivity, focal length, serial numbers and lens
        listOf(
            0x010F,
            0x0110,
            0x829A,
            0x829D,
            0x8827,
            0x920A,
            0xA431,
            0xA432,
            0xA433,
            0xA434,
            0xA435,
        ).forEach { put(it, MetadataKind.Camera) }
        // Description, artist, copyright, comment, owner and the fields Windows adds
        listOf(
            0x010E,
            0x013B,
            0x8298,
            USER_COMMENT,
            0xA430,
            0x9C9B,
            0x9C9C,
            0x9C9D,
            0x9C9E,
            0x9C9F,
        ).forEach { put(it, MetadataKind.Author) }
        // Software, the maker note and the image's unique id
        listOf(0x0131, 0x927C, 0xA420).forEach { put(it, MetadataKind.Other) }
    }
