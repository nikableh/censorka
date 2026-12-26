package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.metadata.MetadataText
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
import moe.nikableh.censorka.domain.metadata.be16
import moe.nikableh.censorka.domain.metadata.be32
import moe.nikableh.censorka.domain.metadata.iptcOfPhotoshop
import okio.Buffer
import okio.ByteString.Companion.decodeHex
import okio.EOFException
import okio.FileHandle
import okio.IOException
import okio.Inflater
import okio.InflaterSource
import okio.buffer
import okio.use

/**
 * Finds the metadata in JPEG, PNG, WebP, HEIC and AVIF. It walks the file's own structure and never reads the pixels, so
 * the size of the photo does not matter. Any other format, and any file that breaks its format's rules, gives what was
 * found up to there. Throws [IOException] when the file cannot be read.
 */
internal fun FileHandle.readMetadata(): PhotoMetadata {
    val head = bytesAt(0, HEAD) ?: return PhotoMetadata()
    return when {
        head.startsWith(JPEG_START) -> readJpeg()
        head.startsWith(PNG_SIGNATURE) -> readPng()
        head.decodeToString(0, 4) == "RIFF" && head.decodeToString(8, 12) == "WEBP" -> readWebp()
        head.decodeToString(4, 8) == "ftyp" -> readIsoMedia()
        else -> PhotoMetadata()
    }
}

/** Collects blocks. The first of a kind wins, since a second belongs to a further image in the file. */
private class Found {
    var exif: ByteArray? = null
        set(value) {
            if (field == null) field = value
        }
    var xmp: ByteArray? = null
        set(value) {
            if (field == null) field = value
        }
    var iptc: ByteArray? = null
        set(value) {
            if (field == null) field = value
        }
    val texts = mutableListOf<MetadataText>()

    fun metadata() = PhotoMetadata(exif, xmp, iptc, texts.toList())
}

private fun FileHandle.readJpeg(): PhotoMetadata {
    val found = Found()
    var at = JPEG_START.size.toLong()
    while (true) {
        val header = bytesAt(at, 4) ?: break
        if (header[0] != 0xFF.toByte()) break
        val marker = header[1].toInt() and 0xFF
        // Any number of fill bytes may stand before a marker
        if (marker == 0xFF) {
            at++
            continue
        }
        // The pixels start here, and what follows them is another image
        if (marker == 0xDA || marker == 0xD9) break
        val size = header.be16(2)
        if (size < 2) break
        if (marker in setOf(0xE1, 0xED, 0xFE)) bytesAt(at + 4, size - 2)?.let { found.addSegment(marker, it) }
        at += 2 + size
    }
    return found.metadata()
}

private fun Found.addSegment(
    marker: Int,
    payload: ByteArray,
) {
    when {
        marker == 0xFE -> texts += MetadataText(COMMENT, payload.decodeToString().trimEnd('\u0000'))
        marker == 0xE1 && payload.startsWith(EXIF_ID) -> exif = payload.copyOfRange(EXIF_ID.size, payload.size)
        marker == 0xE1 && payload.startsWith(XMP_ID) -> xmp = payload.copyOfRange(XMP_ID.size, payload.size)
        marker == 0xED && payload.startsWith(PHOTOSHOP_ID) -> iptc = iptcOfPhotoshop(payload.copyOfRange(PHOTOSHOP_ID.size, payload.size))
    }
}

private fun FileHandle.readPng(): PhotoMetadata {
    val found = Found()
    var at = PNG_SIGNATURE.size.toLong()
    while (true) {
        val header = bytesAt(at, 8) ?: break
        val size = header.be32(0)
        val type = header.decodeToString(4, 8)
        if (size < 0 || type == "IEND") break
        if (type in PNG_METADATA) bytesAt(at + 8, size)?.let { found.addChunk(type, it) }
        // The length, the type and the checksum around the data
        at += 12L + size
    }
    return found.metadata()
}

private fun Found.addChunk(
    type: String,
    data: ByteArray,
) {
    if (type == "eXIf") {
        exif = data
        return
    }
    val chunk = Buffer().write(data)
    val keyword = chunk.readLatin1() ?: return
    val text =
        when (type) {
            "tEXt" -> {
                chunk.readByteArray().latin1()
            }

            "zTXt" -> {
                if (chunk.size < 1) return
                chunk.skip(1)
                chunk.inflate()?.latin1()
            }

            else -> {
                if (chunk.size < 2) return
                val compressed = chunk.readByte() != 0.toByte()
                chunk.skip(1)
                // The language, and the keyword in that language
                if (chunk.readLatin1() == null || chunk.readLatin1() == null) return
                (if (compressed) chunk.inflate() else chunk.readByteArray())?.decodeToString()
            }
        } ?: return
    when {
        keyword == XMP_KEYWORD -> xmp = text.encodeToByteArray()
        keyword.startsWith(RAW_PROFILE) -> addRawProfile(keyword.removePrefix(RAW_PROFILE), text)
        else -> texts += MetadataText(keyword, text)
    }
}

/** ImageMagick's way to store a block in PNG: a name, a length and the bytes in hex. */
private fun Found.addRawProfile(
    name: String,
    text: String,
) {
    val lines = text.trim().lines()
    val hex = lines.drop(2).joinToString("") { it.trim() }
    val bytes =
        try {
            hex.decodeHex().toByteArray()
        } catch (e: IllegalArgumentException) {
            return
        }
    when (name.lowercase()) {
        "exif", "app1" -> {
            if (bytes.startsWith(EXIF_ID)) exif = bytes.copyOfRange(EXIF_ID.size, bytes.size)
        }

        "xmp" -> {
            xmp = bytes
        }

        "iptc", "8bim" -> {
            iptc =
                iptcOfPhotoshop(if (bytes.startsWith(PHOTOSHOP_ID)) bytes.copyOfRange(PHOTOSHOP_ID.size, bytes.size) else bytes) ?: bytes
        }
    }
}

private fun FileHandle.readWebp(): PhotoMetadata {
    val found = Found()
    var at = RIFF_HEADER
    while (true) {
        val header = bytesAt(at, 8) ?: break
        val size = header.le32(4)
        if (size < 0) break
        when (header.decodeToString(0, 4)) {
            // Some writers put JPEG's mark in front
            "EXIF" -> found.exif = bytesAt(at + 8, size)?.let { if (it.startsWith(EXIF_ID)) it.copyOfRange(EXIF_ID.size, it.size) else it }

            "XMP " -> found.xmp = bytesAt(at + 8, size)
        }
        at += 8L + size + size % 2
    }
    return found.metadata()
}

/** HEIC and AVIF keep metadata as items of the file's meta box, which lists their types and where their bytes are. */
private fun FileHandle.readIsoMedia(): PhotoMetadata {
    val found = Found()
    try {
        val meta = Buffer().write(findBox("meta") ?: return PhotoMetadata())
        meta.skip(4)
        val boxes = meta.readBoxes()
        val types = boxes["iinf"]?.let(::readItemTypes) ?: return PhotoMetadata()
        val places = boxes["iloc"]?.let(::readItemPlaces) ?: return PhotoMetadata()
        for ((id, type) in types) {
            val place = places[id] ?: continue
            val bytes = place.read { at, size -> if (place.inMeta) boxes["idat"]?.sliceAt(at, size) else bytesAt(at, size) } ?: continue
            if (type == ItemType.Xmp) {
                found.xmp = bytes
            } else if (bytes.size > 4) {
                // The first four bytes say how far the TIFF block is
                val start = 4L + bytes.be32(0)
                if (start in 4L until bytes.size.toLong()) found.exif = bytes.copyOfRange(start.toInt(), bytes.size)
            }
        }
    } catch (e: EOFException) {
        // A box that ends before its fields do. What was found so far stands.
    }
    return found.metadata()
}

private fun FileHandle.findBox(type: String): ByteArray? {
    var at = 0L
    while (true) {
        val header = bytesAt(at, 8) ?: return null
        var headerSize = 8
        val size =
            when (val short = header.be32(0)) {
                0 -> {
                    size() - at
                }

                1 -> {
                    headerSize = 16
                    Buffer().write(bytesAt(at + 8, 8) ?: return null).readLong()
                }

                else -> {
                    short.toLong() and 0xFFFFFFFFL
                }
            }
        if (size < headerSize) return null
        if (header.decodeToString(4, 8) == type) return bytesAt(at + headerSize, size - headerSize)
        at += size
    }
}

/** The boxes inside a box, the first of each type. */
private fun Buffer.readBoxes(): Map<String, ByteArray> {
    val boxes = mutableMapOf<String, ByteArray>()
    while (size >= 8) {
        val length = readInt()
        val type = readUtf8(4)
        if (length < 8) break
        val content = readByteArray(length - 8L)
        if (type !in boxes) boxes[type] = content
    }
    return boxes
}

private enum class ItemType { Exif, Xmp }

private fun readItemTypes(box: ByteArray): Map<Long, ItemType> =
    buildMap {
        val items = Buffer().write(box)
        val version = items.readByte().toInt()
        items.skip(3)
        items.skip(if (version == 0) 2 else 4)
        while (items.size >= 8) {
            val length = items.readInt()
            val type = items.readUtf8(4)
            if (length < 8) break
            val entry = Buffer().write(items.readByteArray(length - 8L))
            if (type != "infe") continue
            val entryVersion = entry.readByte().toInt()
            entry.skip(3)
            if (entryVersion < 2) continue
            val id = entry.readNumber(if (entryVersion == 2) 2 else 4)
            entry.skip(2)
            when (entry.readUtf8(4)) {
                "Exif" -> put(id, ItemType.Exif)
                "mime" -> if (entry.readLatin1() != null && entry.readLatin1() == XMP_MIME) put(id, ItemType.Xmp)
            }
        }
    }

private class ItemPlace(
    val inMeta: Boolean,
    val extents: List<LongRange>,
) {
    fun read(part: (at: Long, size: Long) -> ByteArray?): ByteArray? =
        extents.fold(ByteArray(0)) { all, extent ->
            if (all.size > MAX_BLOCK) return null
            all + (part(extent.first, extent.last - extent.first + 1) ?: return null)
        }
}

private fun readItemPlaces(box: ByteArray): Map<Long, ItemPlace> =
    buildMap {
        val fields = Buffer().write(box)
        val version = fields.readByte().toInt()
        fields.skip(3)
        val sizes = fields.readByte().toInt() and 0xFF
        val moreSizes = fields.readByte().toInt() and 0xFF
        val idSize = if (version < 2) 2 else 4
        // Without lengths every place is the whole file, and a long list of them would take no bytes to write
        if (sizes and 0xF == 0) return@buildMap
        repeat(fields.readNumber(idSize).toInt()) {
            val id = fields.readNumber(idSize)
            val method = if (version == 0) 0 else fields.readNumber(2).toInt() and 0xF
            // Another file's index, zero for this one
            val elsewhere = fields.readNumber(2) != 0L
            val base = fields.readNumber(moreSizes shr 4)
            val extents =
                List(fields.readNumber(2).toInt()) {
                    if (version > 0) fields.skip((moreSizes and 0xF).toLong())
                    val start = base + fields.readNumber(sizes shr 4)
                    start until start + fields.readNumber(sizes and 0xF)
                }
            if (!elsewhere && method <= 1) put(id, ItemPlace(inMeta = method == 1, extents))
        }
    }

private fun Buffer.readNumber(size: Int): Long =
    when (size) {
        0 -> 0L
        2 -> readShort().toLong() and 0xFFFFL
        4 -> readInt().toLong() and 0xFFFFFFFFL
        8 -> readLong()
        else -> throw EOFException()
    }

/** Reads up to a zero byte and past it. Null when there is none. */
private fun Buffer.readLatin1(): String? {
    val end = indexOf(0)
    if (end < 0) return null
    return readByteArray(end).latin1().also { skip(1) }
}

private fun Buffer.inflate(): ByteArray? =
    try {
        InflaterSource(this, Inflater()).buffer().use { source ->
            // A few bytes can inflate to any size
            if (source.request(MAX_BLOCK + 1L)) null else source.readByteArray()
        }
    } catch (e: IOException) {
        null
    }

private fun ByteArray.sliceAt(
    at: Long,
    size: Long,
): ByteArray? = if (at < 0 || size < 0 || at > this.size - size) null else copyOfRange(at.toInt(), (at + size).toInt())

private fun FileHandle.bytesAt(
    at: Long,
    size: Int,
): ByteArray? = bytesAt(at, size.toLong())

/** Null past the end of the file, and for a size no metadata has, which only a damaged file names. */
private fun FileHandle.bytesAt(
    at: Long,
    size: Long,
): ByteArray? {
    if (at < 0 || size !in 0..MAX_BLOCK || at > size() - size) return null
    val bytes = ByteArray(size.toInt())
    var done = 0
    while (done < bytes.size) {
        val read = read(at + done, bytes, done, bytes.size - done)
        if (read < 0) return null
        done += read
    }
    return bytes
}

private fun ByteArray.latin1(): String = CharArray(size) { (this[it].toInt() and 0xFF).toChar() }.concatToString()

private const val HEAD = 12
private const val RIFF_HEADER = 12L
private const val MAX_BLOCK = 16L * 1024 * 1024
private const val XMP_MIME = "application/rdf+xml"
private val PNG_METADATA = setOf("eXIf", "tEXt", "zTXt", "iTXt")
