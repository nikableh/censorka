package moe.nikableh.censorka.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.data.export.EncodeResult
import moe.nikableh.censorka.data.export.FileExportMetadata
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.geometry.scaled
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.platform.AndroidExportFlattener
import moe.nikableh.censorka.platform.AndroidImageResizer
import moe.nikableh.censorka.platform.AndroidPhotoEncoder
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.BitmapImage
import moe.nikableh.censorka.platform.toExportPixels
import moe.nikableh.censorka.render.AndroidMaskRasterizer
import okio.FileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer

/**
 * The spec's metadata fixture test. Each fixture goes through the real export path, the flattener and the encoder,
 * into every format, and each output is parsed block by block against an allow list. A real gain map is never decoded
 * here, see [decodedPixelsEndUpAs8BitSrgbWithNoGainmap].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MetadataStripTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val rasterizer = AndroidMaskRasterizer()

    // ImageDecoder cannot read a file under Robolectric on Windows, so the test hands it the bytes instead
    private val flattener =
        AndroidExportFlattener(
            RedactionRenderer(rasterizer, dispatchers),
            SourceSamplers(AndroidSourceRegionReaders(dispatchers), rasterizer, TextPainter.None, dispatchers),
            dispatchers,
            openSource = { ImageDecoder.createSource(ByteBuffer.wrap(File(it).readBytes())) },
        )
    private val encoder = AndroidPhotoEncoder(dispatchers)
    private val files by lazy { DraftFiles(folder.newFolder("draft").path) }

    @Test
    fun theJpegFixtureCarriesEveryBlockTheTestLooksFor() {
        val blocks = jpegBlocks(MetadataFixtures.jpeg())
        listOf("APP1:Exif", "APP1:http://ns.adobe.com/xap/1.0/", "APP13:Photoshop 3.0", "APP11:JP", "APP2:MPF", "APP2:ICC_PROFILE")
            .forEach { assertTrue("$it missing from ${blocks.names}", it in blocks.names) }
        assertFalse(isSrgb(iccOf(blocks.named("APP2:ICC_PROFILE").single())))
        assertTrue(blocks.trailingBytes > 0)
        assertEquals(2, String(MetadataFixtures.jpeg(), Charsets.ISO_8859_1).split("hdrgm:Version").size - 1)
    }

    @Test
    fun thePngFixtureCarriesEveryBlockTheTestLooksFor() {
        val blocks = pngBlocks(MetadataFixtures.png())
        listOf("eXIf", "tEXt", "iTXt", "zTXt", "iCCP").forEach { assertTrue("$it missing from ${blocks.names}", it in blocks.names) }
        assertFalse(isSrgb(iccOf(blocks.named("iCCP").single())))
    }

    @Test
    fun theWebpFixtureCarriesEveryBlockTheTestLooksFor() {
        val blocks = webpBlocks(MetadataFixtures.webp())
        listOf("VP8X", "ICCP", "EXIF", "XMP ").forEach { assertTrue("$it missing from ${blocks.names}", it in blocks.names) }
        assertFalse(isSrgb(iccOf(blocks.named("ICCP").single())))
        assertEquals(
            0x2C,
            blocks
                .named("VP8X")
                .single()
                .payload[0]
                .toInt() and 0x2C,
        )
    }

    @Test
    fun theAllowListRejectsEveryFixtureAsItCame() {
        val fixtures =
            mapOf(
                ExportFormat.Jpeg to MetadataFixtures.jpeg(),
                ExportFormat.Png to MetadataFixtures.png(),
                ExportFormat.Webp to MetadataFixtures.webp(),
            )
        for ((format, bytes) in fixtures) {
            val rejected =
                try {
                    assertClean("fixture $format", bytes, format)
                    false
                } catch (e: AssertionError) {
                    true
                }
            assertTrue("The $format fixture passed the check", rejected)
        }
    }

    @Test
    fun everyExportOfEveryFixtureHoldsPixelsAndNothingElse() =
        runBlocking {
            val fixtures = mapOf("jpg" to MetadataFixtures.jpeg(), "png" to MetadataFixtures.png(), "webp" to MetadataFixtures.webp())
            for ((extension, bytes) in fixtures) {
                write(bytes, files.sourcePath)
                for (format in ExportFormat.entries) {
                    val output = export(document(ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)), format)
                    assertClean("$extension to $format", output, format)
                    assertFalse(String(output, Charsets.ISO_8859_1).contains(MetadataFixtures.SECRET))
                }
            }
        }

    @Test
    fun aResizedExportHoldsPixelsAndNothingElse() =
        runBlocking {
            write(MetadataFixtures.jpeg(), files.sourcePath)
            for (size in listOf(ImageSize(30, 20), ImageSize(200, 90))) {
                for (format in ExportFormat.entries) {
                    val output = export(document(ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)), format, resize = size)
                    assertClean("$size as $format", output, format)
                    assertEquals(size, decode(output).run { ImageSize(width, height) })
                }
            }
        }

    @Test
    fun keptMetadataIsAllThereWithoutASecondPicture() =
        runBlocking {
            val metadata = FileExportMetadata(FileSystem.SYSTEM, dispatchers)
            val fixtures =
                mapOf("jpg" to MetadataFixtures.jpeg(orientation = 6), "png" to MetadataFixtures.png(), "webp" to MetadataFixtures.webp())
            for ((extension, bytes) in fixtures) {
                write(bytes, files.sourcePath)
                val source = checkNotNull(metadata.read(files))
                // EXIF 6 turns the stored 96 by 64 a quarter clockwise
                val size =
                    if (extension ==
                        "jpg"
                    ) {
                        ImageSize(MetadataFixtures.HEIGHT, MetadataFixtures.WIDTH)
                    } else {
                        ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)
                    }
                for (format in ExportFormat.entries) {
                    val case = "$extension to $format"
                    val plain = export(document(size), format)
                    val out = File(folder.root, "kept.${format.extension}").apply { writeBytes(plain) }
                    assertTrue(case, metadata.write(source, out.path, format, size))
                    val kept = out.readBytes()
                    val names =
                        when (format) {
                            ExportFormat.Jpeg -> jpegBlocks(kept)
                            ExportFormat.Png -> pngBlocks(kept)
                            ExportFormat.Webp -> webpBlocks(kept)
                        }
                    assertEquals("$case: bytes after the end", 0, names.trailingBytes)
                    val exif = ExifInterface(ByteArrayInputStream(kept))
                    assertEquals(case, "Censorka Camera Co", exif.getAttribute(ExifInterface.TAG_MAKE))
                    assertEquals(case, "2026:12:12 10:00:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                    val place = FloatArray(2)
                    assertTrue(case, exif.getLatLong(place))
                    assertEquals(case, 51.5005f, place[0], 0.001f)
                    assertEquals(case, 1, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
                    assertFalse(case, exif.hasThumbnail())
                    val text = String(kept, Charsets.ISO_8859_1)
                    assertTrue(case, "MakerNote ${MetadataFixtures.SECRET}".take(24) in text)
                    assertTrue(case, "dc:description=\"${MetadataFixtures.SECRET}\"" in text)
                    listOf("hdrgm", "Container:", "c2pa", "MPF").forEach { assertFalse("$case: $it", it in text) }
                    val before = decode(plain)
                    val after = decode(kept)
                    assertTrue("$case: pixels changed", before.sameAs(after))
                }
            }
        }

    @Test
    fun anAddedImageBringsItsPixelsAndNothingElse() =
        runBlocking {
            val size = ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)
            write(MetadataFixtures.png(), files.sourcePath)
            val added =
                mapOf(
                    "added.jpg" to MetadataFixtures.jpeg(),
                    "added.png" to MetadataFixtures.png(),
                    "added.webp" to MetadataFixtures.webp(),
                )
            for ((name, bytes) in added) {
                write(bytes, files.imagePath(ImageId(name)))
                val document = Document(size).let { it.addLayer(it.placedImage(ImageId(name), size)).first }
                for (format in ExportFormat.entries) {
                    val output = export(document, format)
                    assertClean("$name to $format", output, format)
                    assertFalse(String(output, Charsets.ISO_8859_1).contains(MetadataFixtures.SECRET))
                }
            }
            val small = Document(size).let { it.addLayer(it.placedImage(ImageId("added.png"), size).scaled(Point(0f, 0f), 0.5f)).first }
            val plain = decode(export(Document(size), ExportFormat.Png))
            val covered = decode(export(small, ExportFormat.Png))
            // The copy at half size puts the bottom right quadrant's colour where the photo has another
            assertEquals(plain.getPixel(72, 48), covered.getPixel(36, 24))
            assertTrue(plain.getPixel(36, 24) != covered.getPixel(36, 24))
        }

    @Test
    fun aSourceWiderThan8BitsExportsSrgbPixelsAndNothingElse() =
        runBlocking {
            val bytes = MetadataFixtures.png16()
            val wide =
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
                    decoder.allocator =
                        ImageDecoder.ALLOCATOR_SOFTWARE
                }
            assertEquals("The fixture has to take the wide decode branch", Bitmap.Config.RGBA_F16, wide.config)
            write(bytes, files.sourcePath)
            for (format in ExportFormat.entries) {
                val output = export(document(ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)), format)
                assertClean("16 bit PNG to $format", output, format)
            }
            // The bottom right quadrant is untouched, so it keeps the fixture's colour in sRGB
            val untouched = decode(export(document(ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)), ExportFormat.Png))
            assertEquals(ColorSpace.get(ColorSpace.Named.SRGB), untouched.colorSpace)
            val pixel = untouched.getPixel(72, 48)
            assertTrue("Colour lost: %08x".format(pixel), (pixel shr 16 and 0xFF) > 0xC0 && (pixel and 0xFF) < 0x80)
        }

    /**
     * Robolectric decodes no gain map from the Ultra HDR fixture and writes none, so the decode branch is fed bitmaps
     * built here, a gain map set by hand and wide formats among them, and each result must encode clean.
     */
    @Test
    fun decodedPixelsEndUpAs8BitSrgbWithNoGainmap() =
        runBlocking {
            val cases =
                mapOf(
                    "sRGB with a gain map" to { withGainmap(bitmap(Bitmap.Config.ARGB_8888, ColorSpace.Named.SRGB)) },
                    "Display P3" to { bitmap(Bitmap.Config.ARGB_8888, ColorSpace.Named.DISPLAY_P3) },
                    "F16 in BT.2020 with a gain map" to { withGainmap(bitmap(Bitmap.Config.RGBA_F16, ColorSpace.Named.BT2020)) },
                    "F16 in linear extended sRGB" to { bitmap(Bitmap.Config.RGBA_F16, ColorSpace.Named.LINEAR_EXTENDED_SRGB) },
                )
            for ((case, decoded) in cases) {
                for (format in ExportFormat.entries) {
                    val pixels = toExportPixels(decoded())
                    assertEquals(case, Bitmap.Config.ARGB_8888, pixels.config)
                    assertEquals(case, ColorSpace.get(ColorSpace.Named.SRGB), pixels.colorSpace)
                    assertFalse("$case kept its gain map", pixels.hasGainmap())
                    assertClean("$case to $format", encode(pixels, format), format)
                }
            }
        }

    @Test
    fun theEncoderDropsAGainmapItIsHanded() =
        runBlocking {
            val flattened = withGainmap(bitmap(Bitmap.Config.ARGB_8888, ColorSpace.Named.SRGB))
            assertTrue(flattened.hasGainmap())
            val output = encode(flattened, ExportFormat.Jpeg)
            assertFalse(flattened.hasGainmap())
            assertClean("a flattened image with a gain map", output, ExportFormat.Jpeg)
        }

    @Test
    fun theExportDrawsVisibleLayersOpaqueAndLeavesHiddenOnesOut() =
        runBlocking {
            write(MetadataFixtures.png(), files.sourcePath)
            val output = decode(export(document(ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)), ExportFormat.Png))
            // The solid layer covers the top left quadrant's middle at preview opacity 0.3, and export ignores that
            assertEquals(0xFF000000.toInt(), output.getPixel(24, 16))
            // The hidden layer sits on the bottom right quadrant, which keeps its colour converted to sRGB
            val untouched = output.getPixel(72, 48)
            assertTrue("Hidden layer drawn: %08x".format(untouched), untouched != 0xFF000000.toInt() && (untouched shr 16 and 0xFF) > 0xC0)
        }

    @Test
    fun orientationIsBakedIntoThePixelsAndTheTransformApplied() =
        runBlocking {
            write(MetadataFixtures.jpeg(orientation = 6), files.sourcePath)
            // EXIF 6 turns the stored 96 by 64 a quarter clockwise
            val oriented = ImageSize(MetadataFixtures.HEIGHT, MetadataFixtures.WIDTH)
            val plain = decode(export(document(oriented), ExportFormat.Png))
            assertEquals(oriented.width, plain.width)
            assertEquals(oriented.height, plain.height)
            val turned = decode(export(document(oriented).copy(transform = ImageTransform(quarterTurns = 1)), ExportFormat.Jpeg))
            assertEquals(oriented.height, turned.width)
            assertEquals(oriented.width, turned.height)
        }

    @Test
    fun theExportHoldsTheFlatPageAndNothingElseOfThePhoto() =
        runBlocking {
            write(MetadataFixtures.png(), files.sourcePath)
            val size = ImageSize(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT)
            // The bottom right quadrant of the fixture, which has one colour of its own
            val quadrant = PageCorners(Point(52f, 36f), Point(92f, 36f), Point(92f, 60f), Point(52f, 60f))
            for (format in ExportFormat.entries) {
                assertClean("a flat page to $format", export(Document(size).withCorners(quadrant), format), format)
            }
            val whole = decode(export(Document(size), ExportFormat.Png))
            val page = decode(export(Document(size).withCorners(quadrant), ExportFormat.Png))
            assertEquals(quadrant.flatSize(size), ImageSize(page.width, page.height))
            for (y in 0 until page.height) for (x in 0 until page.width) assertEquals(whole.getPixel(x + 52, y + 36), page.getPixel(x, y))
        }

    private fun write(
        bytes: ByteArray,
        path: String,
    ) = File(path).apply { parentFile!!.mkdirs() }.writeBytes(bytes)

    private suspend fun export(
        document: Document,
        format: ExportFormat,
        resize: ImageSize? = null,
    ): ByteArray {
        val flattened = flattener.flatten(document, files, keepHdr = format.holdsHdr)
        check(flattened is FlattenResult.Flattened) { "Flatten failed: $flattened" }
        val out = File(folder.root, "out-${System.nanoTime()}.${format.extension}")
        val encoded =
            flattened.image.use { image ->
                val resized = resize?.let { AndroidImageResizer(dispatchers).resize(image, it) as FlattenResult.Flattened }
                encoder.encode(resized?.image ?: image, format, 90, out.path)
            }
        assertEquals(EncodeResult.Encoded, encoded)
        return out.readBytes()
    }

    private fun assertClean(
        case: String,
        bytes: ByteArray,
        format: ExportFormat,
    ) {
        when (format) {
            ExportFormat.Jpeg -> {
                val blocks = jpegBlocks(bytes)
                for (block in blocks.blocks) {
                    val allowed =
                        when (block.name) {
                            "APP0:JFIF", "DQT", "DHT", "SOF", "DRI", "SOS" -> true
                            "APP2:ICC_PROFILE" -> isSrgb(iccOf(block))
                            else -> false
                        }
                    assertTrue("$case: ${block.name} in ${blocks.names}", allowed)
                }
                assertEquals("$case: bytes after the end marker", 0, blocks.trailingBytes)
            }

            ExportFormat.Png -> {
                val blocks = pngBlocks(bytes)
                for (block in blocks.blocks) {
                    val allowed =
                        when (block.name) {
                            "IHDR", "PLTE", "tRNS", "IDAT", "IEND", "sRGB", "gAMA", "cHRM", "sBIT" -> true
                            "iCCP" -> isSrgb(iccOf(block))
                            else -> false
                        }
                    assertTrue("$case: ${block.name} in ${blocks.names}", allowed)
                }
                assertEquals("$case: bytes after IEND", 0, blocks.trailingBytes)
            }

            ExportFormat.Webp -> {
                val blocks = webpBlocks(bytes)
                for (block in blocks.blocks) {
                    val allowed =
                        when (block.name) {
                            "VP8 ", "VP8L", "ALPH" -> true

                            // Flags: ICC 0x20, EXIF 0x08, XMP 0x04, animation 0x02
                            "VP8X" -> block.payload[0].toInt() and 0x0E == 0

                            "ICCP" -> isSrgb(iccOf(block))

                            else -> false
                        }
                    assertTrue("$case: ${block.name} in ${blocks.names}", allowed)
                }
                assertEquals("$case: bytes after the RIFF", 0, blocks.trailingBytes)
            }
        }
    }

    private suspend fun encode(
        bitmap: Bitmap,
        format: ExportFormat,
    ): ByteArray {
        val out = File(folder.root, "out-${System.nanoTime()}.${format.extension}")
        assertEquals(EncodeResult.Encoded, encoder.encode(BitmapImage(bitmap), format, 90, out.path))
        return out.readBytes()
    }

    private fun decode(bytes: ByteArray): Bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    private fun bitmap(
        config: Bitmap.Config,
        colorSpace: ColorSpace.Named,
    ): Bitmap =
        Bitmap.createBitmap(MetadataFixtures.WIDTH, MetadataFixtures.HEIGHT, config, true, ColorSpace.get(colorSpace)).apply {
            Canvas(this).drawBitmap(MetadataFixtures.pixels(), 0f, 0f, null)
        }

    private fun withGainmap(bitmap: Bitmap): Bitmap =
        bitmap.apply {
            gainmap = Gainmap(Bitmap.createBitmap(MetadataFixtures.WIDTH / 4, MetadataFixtures.HEIGHT / 4, Bitmap.Config.ARGB_8888))
            check(hasGainmap()) { "This runtime cannot attach a gain map" }
        }

    /** A solid layer at preview opacity 0.3, a blur and a smart fill layer, and a hidden solid layer. */
    private fun document(size: ImageSize): Document {
        var document = Document(size)
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        document = document.addLayer(rect(w * 0.25f, h * 0.25f, w * 0.2f, h * 0.2f).withStyle(RedactionStyle.Solid())).first
        document = document.addLayer(rect(w * 0.75f, h * 0.25f, w * 0.2f, h * 0.2f).withStyle(RedactionStyle.Blur())).first
        document = document.addLayer(rect(w * 0.25f, h * 0.75f, w * 0.2f, h * 0.2f).withStyle(RedactionStyle.SmartFill)).first
        val (withHidden, hidden) = document.addLayer(rect(w * 0.75f, h * 0.75f, w * 0.3f, h * 0.3f).withStyle(RedactionStyle.Solid()))
        return withHidden.copy(
            layers =
                withHidden.layers.map {
                    when (it.id) {
                        hidden.id -> it.copy(hidden = true)
                        withHidden.layers.first().id -> it.copy(previewOpacity = 0.3f)
                        else -> it
                    }
                },
        )
    }

    private fun rect(
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
    ) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(cx, cy), width, height, 0f))))
}
