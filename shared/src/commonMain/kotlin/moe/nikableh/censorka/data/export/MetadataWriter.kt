package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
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

        // A segment's size has 16 bits
        ExportFormat.Jpeg -> {
            PhotoMetadata(
                exif = exif?.takeIf { it.size + EXIF_ID.size <= MAX_SEGMENT },
                xmp = xmp?.takeIf { it.size + XMP_ID.size <= MAX_SEGMENT },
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
 * pixels, with no metadata of its own. Throws [IOException] when it does not look like one.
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

private fun copyJpeg(
    source: BufferedSource,
    sink: BufferedSink,
    metadata: PhotoMetadata,
) {
    source.expect(JPEG_START)
    sink.write(JPEG_START)
    // JFIF wants its segment first
    source.require(4)
    if (source.buffer[1] == 0xE0.toByte()) {
        val size = 2L + (source.buffer[2].toInt() and 0xFF shl 8) + (source.buffer[3].toInt() and 0xFF)
        sink.write(source, size)
    }

    fun segment(
        marker: Int,
        payload: ByteArray,
    ) {
        sink
            .writeByte(0xFF)
            .writeByte(marker)
            .writeShort(payload.size + 2)
            .write(payload)
    }
    metadata.exif?.let { segment(0xE1, EXIF_ID + it) }
    metadata.xmp?.let { segment(0xE1, XMP_ID + it) }
    metadata.iptc?.let { segment(0xED, photoshop(it)) }
    metadata.texts.forEach { segment(0xFE, it.comment()) }
    sink.writeAll(source)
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
