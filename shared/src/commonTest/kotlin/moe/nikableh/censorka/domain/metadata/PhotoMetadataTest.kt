package moe.nikableh.censorka.domain.metadata

import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoMetadataTest {
    private val size = ImageSize(640, 480)
    private val makerNote = "Maker note with its own offsets".encodeToByteArray()

    private fun TestExif.photo(
        note: ByteArray = makerNote,
        latitude: Int = 51,
        longitude: Int = 7,
    ) = block(
        main = listOf(text(0x010F, "Camera maker"), short(0x0112, 6), text(0x013B, "The author")),
        exif =
            listOf(
                text(0x9003, "2026:12:25 10:00:00"),
                bytes(0x927C, note),
                long(0xA002, 4000),
                long(0xA003, 3000),
                text(0xA431, "SN 12345"),
            ),
        gps = listOf(text(0x0001, "N"), fractions(0x0002, latitude, 0, 0), text(0x0003, "W"), fractions(0x0004, longitude, 0, 0)),
        thumbnail = TEST_JPEG,
    )

    @Test
    fun exifKeepsEverythingButTheThumbnailWithTheCopysOwnTurnAndSize() {
        for (little in listOf(true, false)) {
            val exif = TestExif(little)
            val source = exif.photo()
            val clean = assertNotNull(PhotoMetadata(exif = source).forCopy(size).exif)
            listOf("Camera maker", "The author", "2026:12:25 10:00:00", "SN 12345").forEach { assertTrue(clean.contains(it), it) }
            assertFalse(clean.contains("the picture itself"))
            assertFalse(clean.holdsJpeg())
            assertEquals(source.indexOf(makerNote), clean.indexOf(makerNote), "A maker note may point at its data by position")
            // The block with the copy's values and no thumbnail, whose directory is cut from the end of the others
            val expected =
                exif.block(
                    main = listOf(exif.text(0x010F, "Camera maker"), exif.short(0x0112, 1), exif.text(0x013B, "The author")),
                    exif =
                        listOf(
                            exif.text(0x9003, "2026:12:25 10:00:00"),
                            exif.bytes(0x927C, makerNote),
                            exif.long(0xA002, 640),
                            exif.long(0xA003, 480),
                            exif.text(0xA431, "SN 12345"),
                        ),
                )
            val directory = 8 until 8 + 2 + 3 * 12
            assertContentEquals(expected.sliceArray(directory).drop(2 + 12).take(12), clean.sliceArray(directory).drop(2 + 12).take(12))
            assertEquals(MetadataKind.entries.toSet(), PhotoMetadata(exif = clean).kinds)
        }
    }

    @Test
    fun exifDropsTheRawFilesName() {
        val exif = TestExif(little = true)
        val source = exif.block(main = listOf(exif.text(0x010F, "Camera maker"), exif.text(0xC68B, "passport-anna.dng")))
        val clean = assertNotNull(PhotoMetadata(exif = source).forCopy(size).exif)
        assertTrue(clean.contains("Camera maker"))
        assertFalse(clean.contains("passport"))
    }

    @Test
    fun aMakerNoteWithAPictureGoesWhole() {
        val altered = TEST_JPEG.copyOf().also { it[0] = 0 }
        for (picture in listOf(TEST_JPEG, altered)) {
            val clean = assertNotNull(PhotoMetadata(exif = TestExif().photo(note = makerNote + picture)).forCopy(size).exif)
            assertFalse(clean.contains("the picture itself"))
            assertFalse(clean.contains("Maker note"))
            assertTrue(clean.contains("SN 12345"), "The tags around it stay")
        }
    }

    @Test
    fun aLocationAndroidClearedIsSaidAndNotKept() {
        val hidden = PhotoMetadata(exif = TestExif().photo(latitude = 0, longitude = 0))
        assertTrue(hidden.locationHidden)
        assertFalse(MetadataKind.Location in hidden.forCopy(size).kinds)
        val shown = PhotoMetadata(exif = TestExif().photo())
        assertFalse(shown.locationHidden)
        assertTrue(MetadataKind.Location in shown.forCopy(size).kinds)
        assertFalse(PhotoMetadata(exif = TestExif().photo(longitude = 0)).locationHidden, "Greenwich is a place")
    }

    @Test
    fun aBlockThatIsNotExifIsDropped() {
        assertNull(PhotoMetadata(exif = "not a block at all".encodeToByteArray()).forCopy(size).exif)
        assertNull(PhotoMetadata(exif = ByteArray(0)).forCopy(size).exif)
        assertNull(PhotoMetadata(exif = TestExif().block(main = listOf(TestExif().long(0x0111, 8)))).forCopy(size).exif)
    }

    private fun xmp(
        description: String,
        attributes: String = "",
    ) = (
        "<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?><x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" +
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description rdf:about=\"\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:exif=\"http://ns.adobe.com/exif/1.0/\" " +
            "xmlns:tiff=\"http://ns.adobe.com/tiff/1.0/\" xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" " +
            "xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" xmlns:C=\"http://ns.google.com/photos/1.0/container/\" " +
            "xmlns:G=\"http://ns.google.com/photos/1.0/image/\" xmlns:cam=\"http://ns.google.com/photos/1.0/camera/\" " +
            "xmlns:note=\"http://ns.adobe.com/xmp/note/\" $attributes>$description</rdf:Description></rdf:RDF></x:xmpmeta>" +
            "\n\n<?xpacket end=\"w\"?>"
    ).encodeToByteArray()

    private fun cleaned(packet: ByteArray) = PhotoMetadata(xmp = packet).forCopy(size).xmp?.decodeToString()

    @Test
    fun xmpKeepsItsTextAndDropsPicturesAndTheirPointers() {
        val clean =
            assertNotNull(
                cleaned(
                    xmp(
                        "<dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">Tea &amp; cake</rdf:li></rdf:Alt></dc:title>" +
                            "<xmp:Thumbnails><rdf:Alt><rdf:li>/9j/THUMB</rdf:li></rdf:Alt></xmp:Thumbnails>" +
                            "<C:Directory><rdf:Seq><rdf:li>GAINMAP</rdf:li></rdf:Seq></C:Directory><G:Data>PORTRAIT</G:Data>" +
                            "<dc:unknown>${"QUJD".repeat(300)}</dc:unknown>",
                        "exif:GPSLatitude=\"51,30.04N\" tiff:Orientation=\"6\" hdrgm:Version=\"1.0\" " +
                            "cam:MotionPhoto=\"1\" note:HasExtendedXMP=\"0123\" dc:source='say \"hi\"'",
                    ),
                ),
            )
        assertTrue("<rdf:li xml:lang=\"x-default\">Tea &amp; cake</rdf:li>" in clean, clean)
        assertTrue("exif:GPSLatitude=\"51,30.04N\"" in clean)
        assertTrue("dc:source='say \"hi\"'" in clean)
        listOf("THUMB", "GAINMAP", "PORTRAIT", "QUJD", "Orientation", "hdrgm", "MotionPhoto", "HasExtendedXMP", "photos/1.0/container")
            .forEach { assertFalse(it in clean, "$it in $clean") }
        assertEquals(
            setOf(MetadataKind.Author, MetadataKind.Location, MetadataKind.Other),
            PhotoMetadata(xmp = clean.encodeToByteArray()).kinds,
        )
        assertEquals(clean, cleaned(clean.encodeToByteArray()), "Cleaning again changes nothing")
    }

    @Test
    fun xmpThatOnlyPointsAtTheGainMapSaysNothing() {
        val packet = xmp("<C:Directory><rdf:Seq/></C:Directory>", "hdrgm:Version=\"1.0\"")
        assertEquals(emptySet(), PhotoMetadata(xmp = packet).forCopy(size).kinds)
    }

    @Test
    fun xmpDropsTheOriginalsFileName() {
        val clean =
            assertNotNull(
                cleaned(
                    xmp(
                        "<mm:PreservedFileName>passport-anna.dng</mm:PreservedFileName>" +
                            "<mm:DerivedFrom ref:documentID=\"id-1\" ref:filePath=\"passport-anna.dng\"/>",
                        "xmlns:mm=\"http://ns.adobe.com/xap/1.0/mm/\" xmlns:ref=\"http://ns.adobe.com/xap/1.0/sType/ResourceRef#\" " +
                            "xmlns:crs=\"http://ns.adobe.com/camera-raw-settings/1.0/\" crs:RawFileName=\"passport-anna.dng\" " +
                            "crs:Exposure2012=\"+0.50\"",
                    ),
                ),
            )
        assertFalse("passport" in clean, clean)
        assertTrue("ref:documentID=\"id-1\"" in clean && "crs:Exposure2012=\"+0.50\"" in clean, clean)
    }

    @Test
    fun xmpThatDoesNotParseIsDropped() {
        assertNull(cleaned("<a><b></a>".encodeToByteArray()))
        assertNull(cleaned("<!DOCTYPE a [<!ENTITY b \"c\">]><a>&b;</a>".encodeToByteArray()))
        assertNull(cleaned("<a>".repeat(5_000).encodeToByteArray()))
        assertNull(cleaned(ByteArray(0)))
    }

    @Test
    fun iptcKeepsItsFieldsWithoutThePreview() {
        fun field(
            id: Int,
            data: ByteArray,
        ) = byteArrayOf(0x1C, 2, id.toByte(), 0, data.size.toByte()) + data
        val caption = field(120, "The caption".encodeToByteArray())
        val city = field(90, "Belgrade".encodeToByteArray())
        val source = PhotoMetadata(iptc = caption + field(202, "preview".encodeToByteArray()) + field(10, TEST_JPEG) + city)
        val clean = source.forCopy(size)
        assertContentEquals(caption + city, clean.iptc)
        assertEquals(setOf(MetadataKind.Author, MetadataKind.Location), clean.kinds)
    }

    @Test
    fun aTextThatEncodesAPictureIsDropped() {
        val comment = MetadataText("Comment", "A long day at the sea. ".repeat(100))
        val picture = MetadataText("Thumb", "ab01".repeat(400))
        val broken = MetadataText("Thumb", ("ab01".repeat(19) + "\n").repeat(40))
        assertEquals(listOf(comment), PhotoMetadata(texts = listOf(comment, picture, broken)).forCopy(size).texts)
    }
}
