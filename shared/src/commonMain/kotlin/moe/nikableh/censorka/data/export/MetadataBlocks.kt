package moe.nikableh.censorka.data.export

import moe.nikableh.censorka.domain.metadata.MetadataText
import okio.Buffer

// The marks and wrappings [readMetadata] looks for and [copyWithMetadata] writes

internal val JPEG_START = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
internal val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
internal const val PNG_HEADER_CHUNK = 25L
internal val EXIF_ID = "Exif\u0000\u0000".encodeToByteArray()
internal val XMP_ID = "http://ns.adobe.com/xap/1.0/\u0000".encodeToByteArray()
internal val PHOTOSHOP_ID = "Photoshop 3.0\u0000".encodeToByteArray()
internal val MPF_ID = "MPF\u0000".encodeToByteArray()
internal const val MPF_PICTURES = 0xB002
internal const val XMP_KEYWORD = "XML:com.adobe.xmp"
internal const val RAW_PROFILE = "Raw profile type "
internal const val COMMENT = "Comment"
internal const val MAX_KEYWORD = 79
internal const val MAX_SEGMENT = 0xFFFF - 2

/** Twice what Android 17 writes. */
internal const val GAIN_MAP_XMP = 2048
internal const val WEBP_ALPHA = 0x10
internal const val WEBP_EXIF = 0x08
internal const val WEBP_XMP = 0x04

/** The text as a JPEG comment, which has no keyword of its own. */
internal fun MetadataText.comment(): ByteArray = (if (keyword == COMMENT) text else "$keyword: $text").encodeToByteArray()

internal fun photoshop(iptc: ByteArray): ByteArray = PHOTOSHOP_ID + photoshopResource(iptc)

/** The image resource with id 0x0404 and an empty name. */
internal fun photoshopResource(iptc: ByteArray): ByteArray {
    val resource =
        Buffer()
            .writeUtf8("8BIM")
            .writeShort(0x0404)
            .writeShort(0)
            .writeInt(iptc.size)
            .write(iptc)
    if (iptc.size % 2 == 1) resource.writeByte(0)
    return resource.readByteArray()
}

internal fun rawProfile(
    name: String,
    data: ByteArray,
): String =
    "\n$name\n${data.size.toString().padStart(8)}\n" +
        Buffer()
            .write(data)
            .readByteString()
            .hex()
            .chunked(72)
            .joinToString("\n") + "\n"

internal fun ByteArray.startsWith(prefix: ByteArray): Boolean = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

internal fun ByteArray.le32(at: Int): Int =
    (this[at].toInt() and 0xFF) or (this[at + 1].toInt() and 0xFF shl 8) or
        (this[at + 2].toInt() and 0xFF shl 16) or (this[at + 3].toInt() and 0xFF shl 24)

internal fun crc32(vararg parts: ByteArray): Int {
    var crc = -1
    for (part in parts) for (byte in part) crc = CRC_TABLE[(crc xor byte.toInt()) and 0xFF] xor (crc ushr 8)
    return crc.inv()
}

private val CRC_TABLE =
    IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
        c
    }
