package moe.nikableh.censorka.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Source files that carry every metadata block export must drop: EXIF with GPS, dates, camera, a maker note and an
 * embedded thumbnail, XMP, IPTC, a Display P3 colour profile and, in JPEG, content credentials and an Ultra HDR gain
 * map: the gain map XMP and container directory, and an MPF secondary image after the end marker. Built by hand, so no
 * fixture file needs a download. Robolectric decodes the JPEG without its gain map, so [MetadataStripTest] hands the
 * decode and encode steps bitmaps with a gain map set as well.
 */
object MetadataFixtures {
    const val WIDTH = 96
    const val HEIGHT = 64

    /** Text planted in the blocks. None of it may reach an exported file. */
    const val SECRET = "Censorka secret 51.5007 N"

    /** Four flat quadrants in Display P3, so a decode that ignores the profile shows. */
    fun pixels(): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        val canvas = Canvas(bitmap)
        val paint = Paint()
        QUADRANTS.forEachIndexed { i, colour ->
            paint.color = colour
            val left = (i % 2) * WIDTH / 2f
            val top = (i / 2) * HEIGHT / 2f
            canvas.drawRect(left, top, left + WIDTH / 2f, top + HEIGHT / 2f, paint)
        }
        return bitmap
    }

    val QUADRANTS = listOf(0xFFE04030.toInt(), 0xFF30C050.toInt(), 0xFF3050E0.toInt(), 0xFFE0D040.toInt())

    fun jpeg(orientation: Int = 1): ByteArray {
        val base = compress(pixels(), Bitmap.CompressFormat.JPEG)
        val gainmap = gainmapJpeg()
        val app0End = 2 + 2 + ((base.u8(4) shl 8) or base.u8(5))
        check(base.u8(3) == 0xE0) { "Expected APP0 first" }
        val inserted =
            segment(0xE1, "Exif\u0000\u0000".latin1() + exif(orientation)) +
                segment(0xE1, XMP_NAMESPACE.latin1() + xmp(ultraHdrDescription(gainmap.size)).toByteArray()) +
                segment(0xED, iptc()) +
                segment(0xEB, jumbf())
        val withoutMpf = base.copyOfRange(0, app0End) + inserted + base.copyOfRange(app0End, base.size)
        // The MPF entry points at the secondary image from the start of its own TIFF header
        val mpfStart = withoutMpf.size - (base.size - app0End)
        val mpfLength = mpf(0, 0, 0).size + 4
        val tiffHeaderAt = mpfStart + 4 + 4
        val primarySize = withoutMpf.size + mpfLength
        val mpfSegment = segment(0xE2, mpf(primarySize, gainmap.size, primarySize - tiffHeaderAt))
        return withoutMpf.copyOfRange(0, mpfStart) + mpfSegment + withoutMpf.copyOfRange(mpfStart, withoutMpf.size) + gainmap
    }

    fun png(): ByteArray {
        val base = compress(pixels(), Bitmap.CompressFormat.PNG)
        val ihdrEnd = 8 + 12 + 13
        val chunks =
            chunk("eXIf", exif(1)) +
                chunk("tEXt", "Comment\u0000$SECRET".latin1()) +
                chunk("iTXt", "XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000".latin1() + xmp().toByteArray()) +
                chunk("zTXt", "Raw profile type iptc\u0000\u0000".latin1() + deflate(iptc()))
        return base.copyOfRange(0, ihdrEnd) + chunks + base.copyOfRange(ihdrEnd, base.size)
    }

    /** The four quadrants as a 16 bit PNG in linear sRGB, which decodes wider than 8 bits, as 10 bit HEIC and AVIF do. */
    fun png16(): ByteArray {
        val wide = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.RGBA_F16, true, ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB))
        Canvas(wide).drawBitmap(pixels(), 0f, 0f, null)
        return compress(wide, Bitmap.CompressFormat.PNG)
    }

    fun webp(): ByteArray {
        val base = webpBlocks(compress(pixels(), Bitmap.CompressFormat.WEBP_LOSSY))
        val vp8x =
            base
                .named("VP8X")
                .single()
                .payload
                .copyOf()
        vp8x[0] = (vp8x[0].toInt() or VP8X_ICC or VP8X_EXIF or VP8X_XMP).toByte()
        val body =
            riffChunk("VP8X", vp8x) +
                base.blocks.filter { it.name != "VP8X" }.fold(ByteArray(0)) { acc, block -> acc + riffChunk(block.name, block.payload) } +
                riffChunk("EXIF", exif(1)) +
                riffChunk("XMP ", xmp().toByteArray())
        return "RIFF".latin1() + le32(4 + body.size) + "WEBP".latin1() + body
    }

    fun compress(
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
    ): ByteArray = ByteArrayOutputStream().also { bitmap.compress(format, 90, it) }.toByteArray()

    private fun xmp(more: String = ""): String =
        "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description xmlns:exif=\"http://ns.adobe.com/exif/1.0/\" exif:GPSLatitude=\"51,30.04N\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" dc:description=\"$SECRET\"/>$more</rdf:RDF></x:xmpmeta>"

    /**
     * The secondary image of Ultra HDR: a grey JPEG a quarter of the size with the gain map's own XMP, as Android
     * writes it.
     */
    private fun gainmapJpeg(): ByteArray {
        val grey = Bitmap.createBitmap(WIDTH / 4, HEIGHT / 4, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF808080.toInt()) }
        val plain = compress(grey, Bitmap.CompressFormat.JPEG)
        val metadata =
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
                "<rdf:Description xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\" " +
                "hdrgm:GainMapMin=\"0\" hdrgm:GainMapMax=\"2\" hdrgm:Gamma=\"1\" hdrgm:OffsetSDR=\"0\" hdrgm:OffsetHDR=\"0\" " +
                "hdrgm:HDRCapacityMin=\"0\" hdrgm:HDRCapacityMax=\"2\" hdrgm:BaseRenditionIsHDR=\"False\"/>" +
                "</rdf:RDF></x:xmpmeta>"
        return plain.copyOfRange(0, 2) + segment(0xE1, XMP_NAMESPACE.latin1() + metadata.toByteArray()) + plain.copyOfRange(2, plain.size)
    }

    /** The primary image's half of Ultra HDR: the gain map version and the container directory that names the gain map. */
    private fun ultraHdrDescription(gainmapSize: Int): String =
        "<rdf:Description xmlns:Container=\"http://ns.google.com/photos/1.0/container/\" " +
            "xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\" " +
            "xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\"><Container:Directory><rdf:Seq>" +
            "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Semantic=\"Primary\" Item:Mime=\"image/jpeg\"/></rdf:li>" +
            "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Semantic=\"GainMap\" Item:Mime=\"image/jpeg\" " +
            "Item:Length=\"$gainmapSize\"/></rdf:li></rdf:Seq></Container:Directory></rdf:Description>"

    /** Photoshop's image resource block with one IPTC record: the caption. */
    private fun iptc(): ByteArray {
        val caption = SECRET.latin1()
        val record = byteArrayOf(0x1C, 0x02, 0x78) + be16(caption.size) + caption
        val padded = if (record.size % 2 == 1) record + 0 else record
        return "Photoshop 3.0\u0000".latin1() + "8BIM".latin1() + be16(0x0404) + byteArrayOf(0, 0) + be32(record.size) + padded
    }

    /** A JUMBF superbox labelled c2pa, as content credentials are stored in APP11. */
    private fun jumbf(): ByteArray {
        val label = "c2pa\u0000".latin1()
        val description = be32(8 + 16 + 1 + label.size) + "jumd".latin1() + ByteArray(16) + byteArrayOf(0x03) + label
        val superbox = be32(8 + description.size) + "jumb".latin1() + description
        return "JP".latin1() + byteArrayOf(0, 1) + be32(1) + superbox
    }

    private fun mpf(
        primarySize: Int,
        secondarySize: Int,
        secondaryOffset: Int,
    ): ByteArray {
        val entries = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        entries
            .putInt(0x030000)
            .putInt(primarySize)
            .putInt(0)
            .putShort(0)
            .putShort(0)
        entries
            .putInt(0)
            .putInt(secondarySize)
            .putInt(secondaryOffset)
            .putShort(0)
            .putShort(0)
        val ifd =
            Tiff.ifd(
                listOf(
                    Tiff.Entry(0xB000, Tiff.UNDEFINED, 4, "0100".latin1()),
                    Tiff.Entry(0xB001, Tiff.LONG, 1, le32(2)),
                    Tiff.Entry(0xB002, Tiff.UNDEFINED, 32, entries.array()),
                ),
            )
        return "MPF\u0000".latin1() + ifd
    }

    /** IFD0 with camera, date and orientation, the Exif IFD with a maker note, the GPS IFD, and IFD1's thumbnail. */
    fun exif(orientation: Int): ByteArray {
        val thumbnail = compress(Bitmap.createBitmap(16, 12, Bitmap.Config.ARGB_8888), Bitmap.CompressFormat.JPEG)
        return Tiff.exif(
            ifd0 =
                listOf(
                    Tiff.ascii(0x010F, "Censorka Camera Co"),
                    Tiff.ascii(0x0110, "Model $SECRET"),
                    Tiff.Entry(0x0112, Tiff.SHORT, 1, le16(orientation)),
                    Tiff.ascii(0x0132, "2026:12:12 10:00:00"),
                ),
            exifIfd =
                listOf(
                    Tiff.ascii(0x9003, "2026:12:12 10:00:00"),
                    Tiff.Entry(0x927C, Tiff.UNDEFINED, 24, "MakerNote $SECRET".latin1().copyOf(24)),
                ),
            gpsIfd =
                listOf(
                    Tiff.ascii(0x0001, "N"),
                    Tiff.Entry(0x0002, Tiff.RATIONAL, 3, le32(51) + le32(1) + le32(30) + le32(1) + le32(2) + le32(1)),
                    Tiff.ascii(0x0003, "W"),
                    Tiff.Entry(0x0004, Tiff.RATIONAL, 3, le32(0) + le32(1) + le32(7) + le32(1) + le32(39) + le32(1)),
                ),
            thumbnail = thumbnail,
        )
    }

    private fun segment(
        marker: Int,
        payload: ByteArray,
    ): ByteArray = byteArrayOf(0xFF.toByte(), marker.toByte()) + be16(payload.size + 2) + payload

    private fun chunk(
        type: String,
        data: ByteArray,
    ): ByteArray {
        val crc = CRC32().apply { update(type.latin1() + data) }.value.toInt()
        return be32(data.size) + type.latin1() + data + be32(crc)
    }

    private fun riffChunk(
        type: String,
        data: ByteArray,
    ): ByteArray = type.latin1() + le32(data.size) + data + (if (data.size % 2 == 1) byteArrayOf(0) else ByteArray(0))

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end()
        return out.toByteArray()
    }

    private const val XMP_NAMESPACE = "http://ns.adobe.com/xap/1.0/\u0000"
    private const val VP8X_ICC = 0x20
    private const val VP8X_EXIF = 0x08
    private const val VP8X_XMP = 0x04
}

/** A little endian TIFF writer, enough for EXIF and MPF. */
object Tiff {
    const val ASCII = 2
    const val SHORT = 3
    const val LONG = 4
    const val RATIONAL = 5
    const val UNDEFINED = 7

    class Entry(
        val tag: Int,
        val type: Int,
        val count: Int,
        val value: ByteArray,
    )

    fun ascii(
        tag: Int,
        text: String,
    ): Entry {
        val bytes = text.latin1() + 0
        return Entry(tag, ASCII, bytes.size, bytes)
    }

    /** A TIFF header and one IFD with its values, for MPF. */
    fun ifd(entries: List<Entry>): ByteArray {
        val out = Layout()
        out.header()
        out.ifds(listOf(entries), next = listOf(0))
        return out.bytes()
    }

    fun exif(
        ifd0: List<Entry>,
        exifIfd: List<Entry>,
        gpsIfd: List<Entry>,
        thumbnail: ByteArray,
    ): ByteArray {
        // IFD sizes depend only on entry counts, so every offset is known before any value is written
        val pointer = { tag: Int, at: Int -> Entry(tag, LONG, 1, le32(at)) }
        val sizes = listOf(ifd0.size + 2, exifIfd.size, gpsIfd.size, 3).map { 2 + 12 * it + 4 }
        val starts = sizes.runningFold(8) { at, size -> at + size }
        val ifd1Placeholder = listOf(Entry(0x0103, SHORT, 1, le16(6)), pointer(0x0201, 0), pointer(0x0202, thumbnail.size))
        val dataSize = Layout().run { valuesSize(ifd0) + valuesSize(exifIfd) + valuesSize(gpsIfd) + valuesSize(ifd1Placeholder) }
        val thumbnailAt = starts[4] + dataSize
        val all =
            listOf(
                (ifd0 + pointer(0x8769, starts[1]) + pointer(0x8825, starts[2])).sortedBy { it.tag },
                exifIfd,
                gpsIfd,
                listOf(Entry(0x0103, SHORT, 1, le16(6)), pointer(0x0201, thumbnailAt), pointer(0x0202, thumbnail.size)),
            )
        val out = Layout()
        out.header()
        out.ifds(all, next = listOf(starts[3], 0, 0, 0))
        return out.bytes() + thumbnail
    }

    private class Layout {
        private val out = ByteArrayOutputStream()

        fun header() = out.write("II".latin1() + le16(42) + le32(8))

        fun valuesSize(entries: List<Entry>): Int = entries.filter { it.value.size > 4 }.sumOf { it.value.size + it.value.size % 2 }

        /** Writes the IFDs one after another, then every value that does not fit in its entry. */
        fun ifds(
            ifds: List<List<Entry>>,
            next: List<Int>,
        ) {
            var dataAt = 8 + ifds.sumOf { 2 + 12 * it.size + 4 }
            val data = ByteArrayOutputStream()
            ifds.forEachIndexed { n, entries ->
                out.write(le16(entries.size))
                entries.forEach { entry ->
                    out.write(le16(entry.tag) + le16(entry.type) + le32(entry.count))
                    if (entry.value.size <= 4) {
                        out.write(entry.value.copyOf(4))
                    } else {
                        out.write(le32(dataAt))
                        val padded = if (entry.value.size % 2 == 1) entry.value + 0 else entry.value
                        data.write(padded)
                        dataAt += padded.size
                    }
                }
                out.write(le32(next[n]))
            }
            out.write(data.toByteArray())
        }

        fun bytes(): ByteArray = out.toByteArray()
    }
}

fun String.latin1(): ByteArray = toByteArray(Charsets.ISO_8859_1)

fun le16(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte())

fun le32(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

fun be16(v: Int): ByteArray = byteArrayOf((v shr 8).toByte(), v.toByte())

fun be32(v: Int): ByteArray = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

private operator fun ByteArray.plus(b: Int): ByteArray = this + byteArrayOf(b.toByte())
