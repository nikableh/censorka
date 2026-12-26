package moe.nikableh.censorka.data.export

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.domain.metadata.MetadataText
import moe.nikableh.censorka.domain.metadata.PhotoMetadata
import moe.nikableh.censorka.domain.metadata.TestExif
import moe.nikableh.censorka.domain.metadata.be32
import moe.nikableh.censorka.domain.metadata.contains
import moe.nikableh.censorka.platform.AppDispatchers
import okio.Buffer
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reads and writes tiny files with real structure and made up pixels. The app's MetadataStripTest has real ones. */
class FileExportMetadataTest {
    private val fileSystem = FakeFileSystem()
    private val metadata = FileExportMetadata(fileSystem, AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined))
    private val files = DraftFiles("/draft")
    private val size = ImageSize(40, 30)

    private val exif =
        TestExif().run {
            block(
                main = listOf(text(0x010F, "Camera maker"), short(0x0112, 6)),
                gps = listOf(fractions(0x0002, 51, 30, 2), fractions(0x0004, 7, 7, 39)),
            )
        }
    private val xmp =
        (
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
                "<rdf:Description xmlns:dc=\"http://purl.org/dc/elements/1.1/\" dc:description=\"In XMP\"/></rdf:RDF></x:xmpmeta>"
        ).encodeToByteArray()
    private val iptc = byteArrayOf(0x1C, 2, 120, 0, 7) + "In IPTC".encodeToByteArray()
    private val all = PhotoMetadata(exif, xmp, iptc, listOf(MetadataText("Comment", "A comment"), MetadataText("Author", "Someone")))

    private val jpeg =
        Buffer()
            .write(JPEG_START)
            .writeShort(0xFFE0)
            .writeShort(16)
            .writeUtf8("JFIF\u0000")
            .write(ByteArray(9))
            .writeShort(0xFFDA)
            .writeShort(2)
            .writeUtf8("pixels")
            .writeShort(0xFFD9)
            .readByteArray()
    private val png =
        Buffer()
            .write(PNG_SIGNATURE)
            .chunk("IHDR", ByteArray(13))
            .chunk("IDAT", "pixels".encodeToByteArray())
            .chunk("IEND", ByteArray(0))
            .readByteArray()
    private val webp = webp(Buffer().riff("VP8X", ByteArray(10).also { it[0] = 0x20 }).riff("VP8 ", "pixels".encodeToByteArray()))

    private fun Buffer.chunk(
        type: String,
        data: ByteArray,
    ) = writeInt(data.size).writeUtf8(type).write(data).writeInt(crc32(type.encodeToByteArray(), data))

    private fun Buffer.riff(
        type: String,
        data: ByteArray,
    ) = writeUtf8(type).writeIntLe(data.size).write(data).write(ByteArray(data.size % 2))

    private fun webp(chunks: Buffer) =
        Buffer()
            .writeUtf8("RIFF")
            .writeIntLe(4 + chunks.size.toInt())
            .writeUtf8("WEBP")
            .apply { writeAll(chunks) }
            .readByteArray()

    private suspend fun read(bytes: ByteArray): PhotoMetadata {
        fileSystem.createDirectories("/draft".toPath())
        fileSystem.write(files.sourcePath.toPath()) { write(bytes) }
        return assertNotNull(metadata.read(files))
    }

    private suspend fun add(
        encoded: ByteArray,
        format: ExportFormat,
        kept: PhotoMetadata = all,
    ): ByteArray {
        val path = "/cache/image".toPath()
        fileSystem.createDirectories("/cache".toPath())
        fileSystem.write(path) { write(encoded) }
        assertTrue(metadata.write(kept, path.toString(), format, size))
        assertEquals(listOf(path), fileSystem.list("/cache".toPath()), "No half written file stays")
        return fileSystem.read(path) { readByteArray() }
    }

    @Test
    fun whatIsWrittenReadsBackFromEveryFormat() =
        runTest {
            val clean = all.forCopy(size)
            for ((format, encoded) in listOf(ExportFormat.Jpeg to jpeg, ExportFormat.Png to png, ExportFormat.Webp to webp)) {
                val back = read(add(encoded, format))
                assertContentEquals(clean.exif, back.exif, "$format")
                assertContentEquals(clean.xmp, back.xmp, "$format")
                if (format == ExportFormat.Webp) continue
                assertContentEquals(clean.iptc, back.iptc, "$format")
                assertTrue(MetadataText("Comment", "A comment") in back.texts, "$format")
                assertTrue(back.texts.any { "Someone" in it.text }, "$format")
            }
            assertFalse(clean.fitsWhole(ExportFormat.Webp), "WebP has no place for IPTC and comments")
            assertTrue(clean.fitsWhole(ExportFormat.Jpeg) && clean.fitsWhole(ExportFormat.Png))
        }

    @Test
    fun theImageItselfIsNotChanged() =
        runTest {
            val none = PhotoMetadata()
            assertContentEquals(jpeg, add(jpeg, ExportFormat.Jpeg, none))
            assertContentEquals(png, add(png, ExportFormat.Png, none))
            assertContentEquals(webp, add(webp, ExportFormat.Webp, none))
            val written = add(webp, ExportFormat.Webp)
            assertEquals(written.size - 8, written.le32(4))
            assertEquals(0x20 or WEBP_EXIF or WEBP_XMP, written[20].toInt(), "The colour profile's flag stays")
        }

    @Test
    fun aPlainWebpGetsTheHeaderThatMetadataNeeds() =
        runTest {
            val lossless = webp(Buffer().riff("VP8L", byteArrayOf(0x2F, 0, 0, 0, 0x10, 1)))
            val written = add(lossless, ExportFormat.Webp)
            assertEquals("VP8X", written.decodeToString(12, 16))
            assertEquals(WEBP_ALPHA or WEBP_EXIF or WEBP_XMP, written.le32(20))
            assertEquals(listOf(39, 0, 0, 29, 0, 0), written.slice(24 until 30).map { it.toInt() })
            assertEquals("VP8L", written.decodeToString(30, 34))
            assertEquals(written.size - 8, written.le32(4))
            assertTrue(MetadataKind.Location in read(written).kinds)
        }

    @Test
    fun aBlockTooLongForJpegStaysOutAndIsSaid() =
        runTest {
            val long = PhotoMetadata(exif = exif, texts = listOf(MetadataText("Comment", "word ".repeat(20_000))))
            assertFalse(long.fitsWhole(ExportFormat.Jpeg))
            assertTrue(long.fitsWhole(ExportFormat.Png))
            val back = read(add(jpeg, ExportFormat.Jpeg, long))
            assertNotNull(back.exif)
            assertTrue(back.texts.isEmpty())
        }

    /** [jpeg] as Android writes one with a gain map, laid out as a file from Android 17 is. */
    private fun hdrJpeg(little: Boolean): ByteArray {
        fun Buffer.int(value: Int) = if (little) writeIntLe(value) else writeInt(value)

        fun Buffer.short(value: Int) = if (little) writeShortLe(value) else writeShort(value)

        fun Buffer.segment(
            marker: Int,
            payload: ByteArray,
        ) = writeShort(marker).writeShort(payload.size + 2).write(payload)
        val head =
            Buffer()
                .write(jpeg, 0, 20)
                .segment(0xFFE1, EXIF_ID + "only a version".encodeToByteArray())
                .segment(0xFFE1, XMP_ID + ownXmp.encodeToByteArray())
                .segment(0xFFE2, "ICC_PROFILE".encodeToByteArray())
                .readByteArray()
        val indexSize = 4 + MPF_ID.size + 50 + 32
        val firstSize = head.size + indexSize + jpeg.size - 20
        val index =
            Buffer().write(MPF_ID).writeUtf8(if (little) "II" else "MM").apply {
                short(42).int(8).short(3)
                short(0xB000).short(7).int(4).writeUtf8("0100")
                short(0xB001).short(4).int(1).int(2)
                short(MPF_PICTURES).short(7).int(32).int(50)
                int(0)
                int(0x030000).int(firstSize).int(0).int(0)
                int(0).int(GAIN_MAP.size).int(firstSize - (head.size + 4 + MPF_ID.size)).int(0)
            }
        return Buffer()
            .write(head)
            .segment(0xFFE2, index.readByteArray())
            .write(jpeg, 20, jpeg.size - 20)
            .write(GAIN_MAP)
            .readByteArray()
    }

    private val ownXmp =
        "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n  <r:RDF xmlns:r=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n    <r:Description " +
            "xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\"/>\n  </r:RDF>\n</x:xmpmeta>"

    private fun ByteArray.count(text: String): Int = decodeToString().split(text).size - 1

    /** Where the index says the second picture is, and the size it gives the first. */
    private fun ByteArray.indexed(little: Boolean): Pair<Int, Int> {
        val block = indexOf(MPF_ID) + MPF_ID.size

        fun int(at: Int) = if (little) le32(at) else be32(at)
        return block + int(block + 50 + 16 + 8) to int(block + 50 + 4)
    }

    private fun ByteArray.indexOf(part: ByteArray): Int = indices.first { at -> part.indices.all { getOrNull(at + it) == part[it] } }

    @Test
    fun metadataJoinsWhatAGainMapNeedsAndTheGainMapIsStillFound() =
        runTest {
            for (little in listOf(false, true)) {
                val hdr = hdrJpeg(little)
                assertEquals(hdr.size - GAIN_MAP.size to hdr.size - GAIN_MAP.size, hdr.indexed(little), "The fixture is right")
                assertContentEquals(hdr, add(hdr, ExportFormat.Jpeg, PhotoMetadata()), "Nothing to add changes nothing")

                val written = add(hdr, ExportFormat.Jpeg)
                val gainMapAt = written.size - GAIN_MAP.size
                assertContentEquals(GAIN_MAP, written.copyOfRange(gainMapAt, written.size))
                assertEquals(gainMapAt to gainMapAt, written.indexed(little))
                assertEquals(1, written.count("http://ns.adobe.com/xap/1.0/\u0000"), "One packet")
                assertEquals(1, written.count("Exif\u0000"), "One EXIF block")
                assertFalse(written.contains("only a version"))
                val packet = assertNotNull(read(written).xmp).decodeToString()
                assertTrue("hdrgm:Version=\"1.0\"" in packet && "dc:description=\"In XMP\"" in packet, packet)
                assertTrue(
                    "<r:Description xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\" " +
                        "xmlns:r=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"" in packet,
                    "It keeps a prefix the kept packet does not know: $packet",
                )
                assertTrue(MetadataKind.Location in read(written).kinds)
            }
        }

    @Test
    fun aGainMapStaysWithMetadataThatHasNoXmp() =
        runTest {
            val written = add(hdrJpeg(little = false), ExportFormat.Jpeg, PhotoMetadata(exif = exif))
            assertEquals(ownXmp, assertNotNull(read(written).xmp).decodeToString())
            assertEquals(written.size - GAIN_MAP.size, written.indexed(little = false).first)
        }

    private fun heic(): ByteArray {
        fun box(
            type: String,
            content: Buffer,
        ) = Buffer().writeInt(8 + content.size.toInt()).writeUtf8(type).apply { writeAll(content) }

        fun item(
            id: Int,
            type: String,
        ) = box(
            "infe",
            Buffer()
                .writeInt(0x02000000)
                .writeShort(id)
                .writeShort(0)
                .writeUtf8(type),
        )
        val exifItem =
            Buffer()
                .writeInt(6)
                .write(EXIF_ID)
                .write(exif)
                .readByteArray()
        val start = box("ftyp", Buffer().writeUtf8("heic").writeInt(0))
        val types =
            Buffer().writeInt(0).writeShort(2).apply {
                writeAll(item(1, "Exif\u0000"))
                writeAll(item(2, "mime\u0000application/rdf+xml\u0000"))
            }

        // The Exif item lies in the file and the XMP one inside the meta box
        fun places(fileOffset: Int) =
            Buffer()
                .writeInt(0x01000000)
                .writeShort(0x4400)
                .writeShort(2)
                .writeShort(1)
                .writeShort(0)
                .writeShort(0)
                .writeShort(1)
                .writeInt(fileOffset)
                .writeInt(exifItem.size)
                .writeShort(2)
                .writeShort(1)
                .writeShort(0)
                .writeShort(1)
                .writeInt(0)
                .writeInt(xmp.size)

        fun meta(fileOffset: Int) =
            box(
                "meta",
                Buffer().writeInt(0).apply {
                    writeAll(box("iinf", types.copy()))
                    writeAll(box("iloc", places(fileOffset)))
                    writeAll(box("idat", Buffer().write(xmp)))
                },
            )
        val dataAt = start.size.toInt() + meta(0).size.toInt() + 8
        return Buffer()
            .apply {
                writeAll(start)
                writeAll(meta(dataAt))
                writeAll(box("mdat", Buffer().write(exifItem)))
            }.readByteArray()
    }

    @Test
    fun heicItemsAreFound() =
        runTest {
            val found = read(heic())
            assertContentEquals(exif, found.exif)
            assertContentEquals(xmp, found.xmp)
        }

    @Test
    fun aSecondImageInTheFileIsNeverRead() =
        runTest {
            val second = add(jpeg, ExportFormat.Jpeg, PhotoMetadata(texts = listOf(MetadataText("Comment", "Of the gain map"))))
            assertEquals(emptySet(), read(jpeg + second).kinds)
        }

    @Test
    fun damagedFilesGiveNothingWorseThanLess() =
        runTest {
            val random = Random(7)
            val sources = listOf(add(jpeg, ExportFormat.Jpeg), add(png, ExportFormat.Png), add(webp, ExportFormat.Webp), heic())
            for (source in sources) {
                for (end in source.indices step 7) read(source.copyOf(end)).forCopy(size).kinds
                repeat(3_000) {
                    val damaged = source.copyOf()
                    repeat(1 + random.nextInt(4)) { damaged[random.nextInt(damaged.size)] = random.nextInt().toByte() }
                    val found = read(damaged)
                    found.locationHidden
                    found.forCopy(size).kinds
                }
            }
            repeat(20_000) {
                val damaged = exif.copyOf()
                repeat(1 + random.nextInt(4)) { damaged[random.nextInt(damaged.size)] = random.nextInt().toByte() }
                PhotoMetadata(exif = damaged).forCopy(size).kinds
            }
        }

    @Test
    fun aSourceThatIsGoneIsNotAnEmptyOne() =
        runTest {
            assertNull(metadata.read(DraftFiles("/nowhere")))
            assertTrue(read("GIF89a and more bytes".encodeToByteArray()).kinds.isEmpty())
        }

    @Test
    fun aFileThatIsNotWhatExportWroteFails() =
        runTest {
            fileSystem.createDirectories("/cache".toPath())
            fileSystem.write("/cache/image".toPath()) { write(png) }
            assertFalse(metadata.write(all, "/cache/image", ExportFormat.Jpeg, size))
            assertFalse(png.contains("Camera maker"))
        }

    private companion object {
        val GAIN_MAP = JPEG_START + "gain".encodeToByteArray()
    }
}
