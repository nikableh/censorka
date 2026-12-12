package moe.nikableh.censorka.export

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import kotlin.math.abs

/** One block of an image file: a JPEG segment, a PNG chunk or a WebP chunk, named the way the format names it. */
data class Block(
    val name: String,
    val payload: ByteArray,
)

/** Every block in a file, plus the bytes after its end marker, where an MPF secondary image or a gain map sits. */
data class ImageBlocks(
    val blocks: List<Block>,
    val trailingBytes: Int,
) {
    val names: List<String> get() = blocks.map { it.name }

    fun named(name: String): List<Block> = blocks.filter { it.name == name }
}

/** JPEG segments. An APPn segment is named after its identifier, as "APP1:Exif" or "APP2:ICC_PROFILE". */
fun jpegBlocks(bytes: ByteArray): ImageBlocks {
    check(bytes.u8(0) == 0xFF && bytes.u8(1) == 0xD8) { "Not a JPEG" }
    val blocks = mutableListOf<Block>()
    var i = 2
    var end = bytes.size
    while (i < bytes.size) {
        check(bytes.u8(i) == 0xFF) { "Lost sync at $i" }
        while (bytes.u8(i) == 0xFF) i++
        val marker = bytes.u8(i)
        i++
        if (marker == 0xD9) {
            end = i
            break
        }
        if (marker in 0xD0..0xD7 || marker == 0x01) continue
        val length = (bytes.u8(i) shl 8) or bytes.u8(i + 1)
        val payload = bytes.copyOfRange(i + 2, i + length)
        blocks += Block(segmentName(marker, payload), payload)
        i += length
        if (marker == 0xDA) {
            while (i + 1 < bytes.size) {
                val next = bytes.u8(i + 1)
                if (bytes.u8(i) == 0xFF && next != 0x00 && next !in 0xD0..0xD7) break
                i++
            }
        }
    }
    return ImageBlocks(blocks, bytes.size - end)
}

private fun segmentName(
    marker: Int,
    payload: ByteArray,
): String =
    when (marker) {
        in 0xE0..0xEF -> {
            val id =
                payload
                    .takeWhile { it != 0.toByte() }
                    .take(MAX_ID)
                    .toByteArray()
                    .toString(Charsets.ISO_8859_1)
            "APP${marker - 0xE0}:$id"
        }

        0xC0, 0xC1, 0xC2 -> {
            "SOF"
        }

        0xC4 -> {
            "DHT"
        }

        0xDB -> {
            "DQT"
        }

        0xDD -> {
            "DRI"
        }

        0xDA -> {
            "SOS"
        }

        0xFE -> {
            "COM"
        }

        else -> {
            "M%02X".format(marker)
        }
    }

/** PNG chunks by type. */
fun pngBlocks(bytes: ByteArray): ImageBlocks {
    check(bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)) { "Not a PNG" }
    val blocks = mutableListOf<Block>()
    var i = 8
    while (i < bytes.size) {
        val length = bytes.u32be(i)
        val type = bytes.copyOfRange(i + 4, i + 8).toString(Charsets.ISO_8859_1)
        blocks += Block(type, bytes.copyOfRange(i + 8, i + 8 + length))
        i += 12 + length
        if (type == "IEND") break
    }
    return ImageBlocks(blocks, bytes.size - i)
}

/** RIFF chunks of a WebP file by FourCC, "VP8X" and "XMP " included. */
fun webpBlocks(bytes: ByteArray): ImageBlocks {
    check(bytes.copyOfRange(0, 4).toString(Charsets.ISO_8859_1) == "RIFF") { "Not RIFF" }
    check(bytes.copyOfRange(8, 12).toString(Charsets.ISO_8859_1) == "WEBP") { "Not WebP" }
    val end = 8 + bytes.u32le(4)
    val blocks = mutableListOf<Block>()
    var i = 12
    while (i + 8 <= end) {
        val type = bytes.copyOfRange(i, i + 4).toString(Charsets.ISO_8859_1)
        val length = bytes.u32le(i + 4)
        blocks += Block(type, bytes.copyOfRange(i + 8, i + 8 + length))
        i += 8 + length + (length and 1)
    }
    return ImageBlocks(blocks, bytes.size - end)
}

/** The ICC profile a JPEG APP2, a PNG iCCP or a WebP ICCP block carries. */
fun iccOf(block: Block): ByteArray =
    when (block.name) {
        // "ICC_PROFILE\0", then the chunk number and count
        "APP2:ICC_PROFILE" -> {
            block.payload.copyOfRange(14, block.payload.size)
        }

        // A name, a NUL, the compression method, then zlib data
        "iCCP" -> {
            val nul = block.payload.indexOf(0)
            inflate(block.payload.copyOfRange(nul + 2, block.payload.size))
        }

        "ICCP" -> {
            block.payload
        }

        else -> {
            error("No ICC profile in ${block.name}")
        }
    }

/**
 * True when the profile's red, green and blue colorants are sRGB's, as an ICC v2 or v4 profile stores them adapted to
 * D50. Reading the primaries catches a Display P3 profile whatever its description says.
 */
fun isSrgb(icc: ByteArray): Boolean {
    val count = icc.u32be(128)
    val tags =
        (0 until count).associate { n ->
            val at = 132 + n * 12
            icc.copyOfRange(at, at + 4).toString(Charsets.ISO_8859_1) to icc.u32be(at + 4)
        }
    val expected =
        mapOf(
            "rXYZ" to listOf(0.4361, 0.2225, 0.0139),
            "gXYZ" to listOf(0.3851, 0.7169, 0.0971),
            "bXYZ" to listOf(0.1431, 0.0606, 0.7141),
        )
    return expected.all { (tag, xyz) ->
        val offset = tags[tag] ?: return false
        xyz.indices.all { k -> abs(icc.s15Fixed16(offset + 8 + k * 4) - xyz[k]) < ICC_TOLERANCE }
    }
}

private fun inflate(data: ByteArray): ByteArray {
    val inflater = Inflater()
    inflater.setInput(data)
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (!inflater.finished()) {
        val n = inflater.inflate(buffer)
        if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
        out.write(buffer, 0, n)
    }
    inflater.end()
    return out.toByteArray()
}

fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF

fun ByteArray.u32be(i: Int): Int = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)

fun ByteArray.u32le(i: Int): Int = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16) or (u8(i + 3) shl 24)

private fun ByteArray.s15Fixed16(i: Int): Double = u32be(i) / 65536.0

val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private const val MAX_ID = 32
private const val ICC_TOLERANCE = 0.01
