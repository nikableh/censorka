package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
import moe.nikableh.censorka.domain.metadata.be16
import moe.nikableh.censorka.domain.metadata.mergeXmp
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.IOException

/** The part of this metadata a file of [format] can hold. */
internal fun PhotoMetadata.fitting(format: ExportFormat): PhotoMetadata =
    when (format) {
        ExportFormat.Png -> {
            this
        }

        // A segment's size has 16 bits, and what describes a gain map may have to fit in with the XMP
        ExportFormat.Jpeg -> {
            PhotoMetadata(
                exif = exif?.takeIf { it.size + EXIF_ID.size <= MAX_SEGMENT },
                xmp = xmp?.takeIf { it.size + XMP_ID.size <= MAX_SEGMENT - GAIN_MAP_XMP },
                iptc = iptc?.takeIf { photoshop(it).size <= MAX_SEGMENT },
                texts = texts.filter { it.comment().size <= MAX_SEGMENT },
            )
        }

        // WebP has a place for these two and no other
        ExportFormat.Webp -> {
            PhotoMetadata(exif = exif, xmp = xmp)
        }
    }

internal fun PhotoMetadata.fitsWhole(format: ExportFormat): Boolean {
    val fitting = fitting(format)
    return fitting.exif === exif && fitting.xmp === xmp && fitting.iptc === iptc && fitting.texts.size == texts.size
}

/**
 * Copies the image file in [source] to [sink] with [metadata] added. [source] is a file export just encoded, of [size]
 * pixels, with no metadata of its own but what a gain map needs. Throws [IOException] when it does not look like one.
 */
internal fun copyWithMetadata(
    source: BufferedSource,
    sink: BufferedSink,
    metadata: PhotoMetadata,
    format: ExportFormat,
    size: ImageSize,
) {
    val fitting = metadata.fitting(format)
    when (format) {
        ExportFormat.Jpeg -> copyJpeg(source, sink, fitting)
        ExportFormat.Png -> copyPng(source, sink, fitting)
        ExportFormat.Webp -> copyWebp(source, sink, fitting, size)
    }
}

/** A segment before the pixels, with how far into the file it stands. */
private class Segment(
    val at: Int,
    val marker: Int,
    val payload: ByteArray,
) {
    val size: Int get() = 4 + payload.size

    fun isBlock(
        marker: Int,
        id: ByteArray,
    ): Boolean = this.marker == marker && payload.startsWith(id)
}

/**
 * Android writes a gain map as a second picture after the first, with an XMP packet and an index that say so, and an EXIF
 * block that holds only a version. The kept EXIF takes the place of that one, the two packets become one, and the index
 * gets the first picture's new size.
 */
private fun copyJpeg(
    source: BufferedSource,
    sink: BufferedSink,
    metadata: PhotoMetadata,
) {
    source.expect(JPEG_START)
    val written = source.readSegments()

    fun own(id: ByteArray) = written.firstOrNull { it.isBlock(0xE1, id) }?.payload?.let { it.copyOfRange(id.size, it.size) }
    val ownXmp = own(XMP_ID)
    val xmp =
        when {
            metadata.xmp == null -> ownXmp
            ownXmp == null -> metadata.xmp
            else -> mergeXmp(metadata.xmp, ownXmp) ?: throw IOException("Not XMP that Android writes")
        }
    val (jfif, others) = written.partition { it.marker == 0xE0 }
    val rest = others.filterNot { it.isBlock(0xE1, XMP_ID) || it.isBlock(0xE1, EXIF_ID) }
    val added =
        buildList {
            (metadata.exif ?: own(EXIF_ID))?.let { add(0xE1 to EXIF_ID + it) }
            xmp?.let { add(0xE1 to XMP_ID + it) }
            metadata.iptc?.let { add(0xED to photoshop(it)) }
            metadata.texts.forEach { add(0xFE to it.comment()) }
        }.map { (marker, payload) -> Segment(0, marker, payload) }
    // JFIF wants its segment first
    val segments = jfif + added + rest
    val grown = segments.sumOf { it.size } - written.sumOf { it.size }
    sink.write(JPEG_START)
    var at = JPEG_START.size
    for (segment in segments) {
        val payload = if (segment.isBlock(0xE2, MPF_ID)) movedIndex(segment.payload, grown, at - segment.at) else segment.payload
        if (payload.size > MAX_SEGMENT) throw IOException("A segment is too large")
        sink
            .writeByte(0xFF)
            .writeByte(segment.marker)
            .writeShort(payload.size + 2)
            .write(payload)
        at += segment.size
    }
    sink.writeAll(source)
}

/** The segments up to the first scan, which stays unread. */
private fun BufferedSource.readSegments(): List<Segment> =
    buildList {
        var at = JPEG_START.size
        while (true) {
            require(4)
            val header = peek().readByteArray(4)
            if (header[0] != 0xFF.toByte()) throw IOException("Not the format export wrote")
            val marker = header[1].toInt() and 0xFF
            if (marker == 0xDA) return@buildList
            skip(4)
            add(Segment(at, marker, readByteArray(header.be16(2) - 2L)))
            at += last().size
        }
    }

/**
 * The index of the pictures in a JPEG, after its first one has [grown] and the index itself [moved]. It is a TIFF block of
 * one directory. Each picture has 16 bytes, its kind, size, offset from the start of the block and two links, and the
 * first one's offset is always 0.
 */
private fun movedIndex(
    payload: ByteArray,
    grown: Int,
    moved: Int,
): ByteArray {
    val start = MPF_ID.size
    val little = payload[start] == 'I'.code.toByte()

    fun read(
        at: Int,
        bytes: Int,
    ): Int = (0 until bytes).fold(0) { sum, i -> (sum shl 8) or (payload[at + if (little) bytes - 1 - i else i].toInt() and 0xFF) }
    val out = payload.copyOf()

    fun add(
        at: Int,
        change: Int,
    ) {
        val value = read(at, 4) + change
        for (i in 0 until 4) out[at + i] = (value ushr if (little) 8 * i else 24 - 8 * i).toByte()
    }
    try {
        val directory = start + read(start + 4, 4)
        val pictures = (0 until read(directory, 2)).map { directory + 2 + it * 12 }.first { read(it, 2) == MPF_PICTURES }
        val first = start + read(pictures + 8, 4)
        add(first + 4, grown)
        for (picture in 1 until read(pictures + 4, 4) / 16) add(first + picture * 16 + 8, grown - moved)
    } catch (e: IndexOutOfBoundsException) {
        throw IOException("Not the index Android writes")
    } catch (e: NoSuchElementException) {
        throw IOException("Not the index Android writes")
    }
    return out
}

private fun copyPng(
    source: BufferedSource,
    sink: BufferedSink,
    metadata: PhotoMetadata,
) {
    source.expect(PNG_SIGNATURE)
    sink.write(PNG_SIGNATURE)
    // The header chunk is always first and always this long
    sink.write(source, PNG_HEADER_CHUNK)
    metadata.exif?.let { sink.writeChunk("eXIf", it) }
    metadata.xmp?.let { sink.writeText(XMP_KEYWORD, it) }
    metadata.iptc?.let { sink.writeText(RAW_PROFILE + "iptc", rawProfile("iptc", photoshopResource(it)).encodeToByteArray()) }
    metadata.texts.forEach { sink.writeText(it.keyword, it.text.encodeToByteArray()) }
    sink.writeAll(source)
}

/** An iTXt chunk, uncompressed, with no language. */
private fun BufferedSink.writeText(
    keyword: String,
    text: ByteArray,
) {
    val data = Buffer()
    // The keyword is Latin-1 of at most 79 characters
    keyword.take(MAX_KEYWORD).forEach { data.writeByte(if (it.code in 1..0xFF) it.code else '?'.code) }
    data.write(ByteArray(5)).write(text)
    writeChunk("iTXt", data.readByteArray())
}

private fun BufferedSink.writeChunk(
    type: String,
    data: ByteArray,
) {
    val name = type.encodeToByteArray()
    writeInt(data.size).write(name).write(data).writeInt(crc32(name, data))
}

private fun copyWebp(
    source: BufferedSource,
    sink: BufferedSink,
    metadata: PhotoMetadata,
    size: ImageSize,
) {
    source.expect("RIFF".encodeToByteArray())
    var riffSize = source.readIntLe().toLong() and 0xFFFFFFFFL
    source.expect("WEBPVP8".encodeToByteArray())
    val kind = source.readByte().toInt().toChar()
    val flags = (if (metadata.exif != null) WEBP_EXIF else 0) or (if (metadata.xmp != null) WEBP_XMP else 0)
    val extended = Buffer()
    if (kind == 'X') {
        source.require(5)
        val length = source.readIntLe()
        extended.writeUtf8("VP8X").writeIntLe(length).writeByte(source.readByte().toInt() or flags)
        riffSize -= 9
    } else {
        // A plain file has one chunk and no flags. The lossless one says in its header whether it has transparency.
        source.require(4 + 5)
        val alpha = kind == 'L' && source.buffer[4 + 4].toInt() and 0x10 != 0
        extended.writeUtf8("VP8X").writeIntLe(10).writeIntLe(flags or if (alpha) WEBP_ALPHA else 0)
        extended.writeInt24Le(size.width - 1).writeInt24Le(size.height - 1)
        extended.writeUtf8("VP8").writeByte(kind.code)
        riffSize -= 4
    }
    val added = Buffer()
    metadata.exif?.let { added.writeRiff("EXIF", it) }
    metadata.xmp?.let { added.writeRiff("XMP ", it) }
    // What is left of the file's chunks, after "WEBP" and what was read above
    val rest = riffSize - 4
    sink.writeUtf8("RIFF").writeIntLe((4 + extended.size + rest + added.size).toInt()).writeUtf8("WEBP")
    sink.writeAll(extended)
    sink.write(source, rest)
    sink.writeAll(added)
}

private fun Buffer.writeRiff(
    type: String,
    data: ByteArray,
) {
    writeUtf8(type).writeIntLe(data.size).write(data)
    if (data.size % 2 == 1) writeByte(0)
}

private fun Buffer.writeInt24Le(value: Int): Buffer = writeByte(value).writeByte(value shr 8).writeByte(value shr 16)

private fun BufferedSource.expect(bytes: ByteArray) {
    if (!readByteArray(bytes.size.toLong()).contentEquals(bytes)) throw IOException("Not the format export wrote")
}
