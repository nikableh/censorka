package moe.nikableh.censorka.domain.metadata

import moe.nikableh.censorka.domain.geometry.ImageSize

/** What a photo's metadata says, as Export lists it. */
enum class MetadataKind {
    Location,
    Dates,
    Camera,

    /** Names, captions, keywords and comments. */
    Author,
    Other,
}

/** A named text, as PNG stores them. */
data class MetadataText(
    val keyword: String,
    val text: String,
)

/**
 * A photo's metadata as plain blocks, whatever file it came from. [exif] is the TIFF block without the "Exif" mark in
 * front, [xmp] the packet and [iptc] the IPTC records without Photoshop's wrapping.
 */
class PhotoMetadata(
    val exif: ByteArray? = null,
    val xmp: ByteArray? = null,
    val iptc: ByteArray? = null,
    val texts: List<MetadataText> = emptyList(),
) {
    val kinds: Set<MetadataKind>
        get() =
            buildSet {
                exif?.let { addAll(exifKinds(it)) }
                xmp?.let { addAll(xmpKinds(it)) }
                iptc?.let { addAll(iptcKinds(it)) }
                texts.forEach { add(it.kind()) }
            }

    /** Android cleared the location before it handed the photo over. */
    val locationHidden: Boolean get() = exif?.let(::hidesLocation) == true && MetadataKind.Location !in kinds

    /**
     * The metadata a redacted copy of [size] may carry: all of it, except whatever holds the picture a second time, since
     * that copy has no redactions, and whatever describes such a part. The turn and the size are the copy's own, as export
     * bakes both into the pixels.
     */
    fun forCopy(size: ImageSize): PhotoMetadata =
        PhotoMetadata(
            exif = exif?.let { cleanExif(it, size) },
            xmp = xmp?.let(::cleanXmp),
            iptc = iptc?.let(::cleanIptc),
            texts = texts.filter { it.text.isNotBlank() && !holdsEncodedData(it.text) },
        )
}

private fun MetadataText.kind(): MetadataKind =
    when (keyword.lowercase()) {
        "creation time" -> MetadataKind.Dates
        "source" -> MetadataKind.Camera
        "title", "author", "description", "copyright", "comment", "disclaimer", "warning" -> MetadataKind.Author
        else -> MetadataKind.Other
    }

/**
 * Whether a JPEG starts anywhere in these bytes, which is how cameras store previews inside metadata. Some change its
 * first byte, so the three after it are enough.
 */
internal fun ByteArray.holdsJpeg(
    start: Int = 0,
    end: Int = size,
): Boolean =
    (start..end - 3).any {
        (this[it] == JPEG_0 && this[it + 1] == JPEG_1 && this[it + 2] == JPEG_0) ||
            (this[it] == JPEG_1 && this[it + 1] == JPEG_0 && this[it + 2] in JPEG_FIRST_SEGMENTS)
    }

/**
 * Whether [text] carries binary data as base64 or hex, which is how text blocks store images. It counts the long unbroken
 * words, so a caption never matches.
 */
internal fun holdsEncodedData(text: String): Boolean {
    var encoded = 0
    var word = 0
    var plain = true

    fun endWord() {
        if (plain && word >= ENCODED_WORD) encoded += word
        word = 0
        plain = true
    }
    // XMP writers break base64 lines with a character reference
    for (char in text.replace("&#xA;", "\n").replace("&#10;", "\n")) {
        if (char.isWhitespace()) {
            endWord()
        } else {
            word++
            if (char !in 'a'..'z' && char !in 'A'..'Z' && char !in '0'..'9' && char !in "+/=_-") plain = false
        }
    }
    endWord()
    return encoded >= ENCODED_DATA
}

private const val JPEG_0 = 0xFF.toByte()
private const val JPEG_1 = 0xD8.toByte()

/** A quantization table, JFIF or Exif. */
private val JPEG_FIRST_SEGMENTS = setOf(0xDB.toByte(), 0xE0.toByte(), 0xE1.toByte())
private const val ENCODED_WORD = 60
private const val ENCODED_DATA = 512

internal fun ByteArray.be16(at: Int): Int = ((this[at].toInt() and 0xFF) shl 8) or (this[at + 1].toInt() and 0xFF)

internal fun ByteArray.be32(at: Int): Int = (be16(at) shl 16) or be16(at + 2)
