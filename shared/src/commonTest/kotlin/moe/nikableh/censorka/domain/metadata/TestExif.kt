package moe.nikableh.censorka.domain.metadata

import okio.Buffer

/** One tag with its value already in the block's byte order. */
class TestTag(
    val tag: Int,
    val type: Int,
    val count: Int,
    val value: ByteArray,
)

/** Writes EXIF blocks by hand, in either byte order. */
class TestExif(
    private val little: Boolean = true,
) {
    fun text(
        tag: Int,
        text: String,
    ) = (text.encodeToByteArray() + 0).let { TestTag(tag, 2, it.size, it) }

    fun short(
        tag: Int,
        value: Int,
    ) = TestTag(tag, 3, 1, Buffer().short(value).readByteArray())

    fun long(
        tag: Int,
        value: Int,
    ) = TestTag(tag, 4, 1, Buffer().int(value).readByteArray())

    fun fractions(
        tag: Int,
        vararg values: Int,
    ) = TestTag(tag, 5, values.size, Buffer().apply { values.forEach { int(it).int(if (it == 0) 0 else 1) } }.readByteArray())

    fun bytes(
        tag: Int,
        value: ByteArray,
    ) = TestTag(tag, 7, value.size, value)

    /** The main directory with pointers to [exif] and [gps], and a second one with [thumbnail] at the end. */
    fun block(
        main: List<TestTag>,
        exif: List<TestTag> = emptyList(),
        gps: List<TestTag> = emptyList(),
        thumbnail: ByteArray? = null,
    ): ByteArray {
        val pointers = (if (exif.isEmpty()) 0 else 1) + (if (gps.isEmpty()) 0 else 1)
        val exifAt = 8 + directorySize(main.size + pointers)
        val gpsAt = exifAt + if (exif.isEmpty()) 0 else directorySize(exif.size)
        val secondAt = gpsAt + if (gps.isEmpty()) 0 else directorySize(gps.size)
        val dataAt = secondAt + if (thumbnail == null) 0 else directorySize(2)
        val all = main + listOfNotNull(long(0x8769, exifAt).takeIf { exif.isNotEmpty() }, long(0x8825, gpsAt).takeIf { gps.isNotEmpty() })
        val directories = listOf(all, exif, gps).filter { it.isNotEmpty() }
        val valuesSize = directories.flatten().filter { it.value.size > 4 }.sumOf { it.value.size }
        val out = Buffer().writeUtf8(if (little) "II" else "MM").short(42).int(8)
        val data = Buffer()
        directories.forEachIndexed { i, directory ->
            out.directory(directory, if (i == 0 && thumbnail != null) secondAt else 0, dataAt, data)
        }
        if (thumbnail != null) {
            out.directory(listOf(long(0x0201, dataAt + valuesSize), long(0x0202, thumbnail.size)), 0, dataAt, data)
            data.write(thumbnail)
        }
        out.writeAll(data)
        return out.readByteArray()
    }

    private fun Buffer.directory(
        tags: List<TestTag>,
        next: Int,
        dataAt: Int,
        data: Buffer,
    ) {
        short(tags.size)
        for (tag in tags) {
            short(tag.tag).short(tag.type).int(tag.count)
            if (tag.value.size <= 4) {
                write(tag.value.copyOf(4))
            } else {
                int(dataAt + data.size.toInt())
                data.write(tag.value)
            }
        }
        int(next)
    }

    private fun directorySize(tags: Int) = 2 + 12 * tags + 4

    private fun Buffer.short(value: Int): Buffer = if (little) writeShortLe(value) else writeShort(value)

    private fun Buffer.int(value: Int): Buffer = if (little) writeIntLe(value) else writeInt(value)
}

/** The start of a JPEG and some bytes after it, as a preview inside metadata begins. */
val TEST_JPEG: ByteArray = byteArrayOf(-1, 0xD8.toByte(), -1, 0xDB.toByte()) + "the picture itself".encodeToByteArray()

fun ByteArray.contains(text: String): Boolean = contains(text.encodeToByteArray())

fun ByteArray.contains(part: ByteArray): Boolean = indexOf(part) >= 0

fun ByteArray.indexOf(part: ByteArray): Int = Buffer().write(this).indexOf(Buffer().write(part).readByteString()).toInt()
