package moe.nikableh.censorka.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Gainmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.nikableh.censorka.data.export.EncodeResult
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.render.LayerSources
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.platform.AndroidImageResizer
import moe.nikableh.censorka.platform.AndroidPhotoEncoder
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.BitmapImage
import moe.nikableh.censorka.render.AndroidMaskRasterizer
import moe.nikableh.censorka.render.edit
import moe.nikableh.censorka.render.takeGainmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer

/**
 * What an export leaves in the gain map. Robolectric neither decodes nor writes one, so the tests make it by hand: a photo
 * of 400 by 200 under a gain map of 100 by 50, dark but for a bright [secret] that a layer covers.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class GainMapExportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, compute = Dispatchers.Unconfined)
    private val renderer = RedactionRenderer(AndroidMaskRasterizer(), dispatchers)
    private val size = ImageSize(400, 200)

    /** In photo pixels. Its edges cut through cells. */
    private val secret = Rect(121f, 61f, 199f, 118f)

    private val covered =
        listOf(RedactionStyle.Solid(), RedactionStyle.Blur(), RedactionStyle.Pixelate(), RedactionStyle.SmartFill).map { style ->
            val frame = RegionPrimitive.Rectangle(Point(160f, 89.5f), 78f, 57f, 0f)
            Document(size).addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, frame)), style)).first
        }

    private fun gainMap(config: Bitmap.Config = Bitmap.Config.ALPHA_8): Gainmap {
        val contents = Bitmap.createBitmap(100, 50, config)
        val bytes = if (config == Bitmap.Config.ALPHA_8) 1 else 4
        val values = ByteArray(contents.rowBytes * 50)
        for (y in 0 until 50) {
            for (x in 0 until 100) {
                val inside = (x + 1) * 4 > secret.left && x * 4 < secret.right && (y + 1) * 4 > secret.top && y * 4 < secret.bottom
                val value = if (inside) SECRET else REST
                for (i in 0 until bytes) values[y * contents.rowBytes + x * bytes + i] = if (i == 3) -1 else (value + i).toByte()
            }
        }
        contents.copyPixelsFromBuffer(ByteBuffer.wrap(values))
        return Gainmap(contents).apply { setRatioMax(4f, 4f, 4f) }
    }

    private fun Gainmap.edited(document: Document): Bitmap {
        runBlocking { edit(document, renderer, LayerSources { Color.RED }) }
        return gainmapContents
    }

    private fun Bitmap.reds(): Set<Int> = buildSet { for (y in 0 until height) for (x in 0 until width) add(Color.red(getPixel(x, y))) }

    @Test
    fun nothingOfTheGainMapIsLeftUnderALayerOfAnyStyle() {
        for (document in covered) {
            val left = gainMap().edited(document)
            assertEquals(100 to 50, left.width to left.height)
            assertEquals(setOf(0, REST), left.reds())
            assertEquals("Under the middle", 0, Color.red(left.getPixel(40, 22)))
            assertEquals("Two cells past the edge", 0, Color.red(left.getPixel(28, 22)))
            assertEquals("Three cells past the edge", REST, Color.red(left.getPixel(27, 22)))
        }
    }

    @Test
    fun theLayersFollowCornersCropTurnsAndStraighten() {
        val corners = PageCorners(Point(20f, 10f), Point(390f, 0f), Point(400f, 200f), Point(0f, 180f))
        val transforms =
            listOf(
                ImageTransform(quarterTurns = 1),
                ImageTransform(flipHorizontal = true, quarterTurns = 2),
                ImageTransform(straightenDegrees = 7f),
                ImageTransform(crop = Rect(60f, 40f, 340f, 160f), straightenDegrees = 7f),
                ImageTransform(crop = Rect(150f, 80f, 333f, 171f)),
                ImageTransform(crop = Rect(150f, 80f, 333f, 171f), straightenDegrees = -3f, quarterTurns = 3),
            )
        for (transform in transforms) {
            val left = gainMap().edited(covered.first().copy(transform = transform))
            assertTrue("$transform: ${left.reds()}", left.reds().all { it <= REST })
            assertTrue("$transform: the cleared cells show", 0 in left.reds())
        }
        // The layer is where the page has the secret, which the corners move and stretch
        val flat = Document(size).withCorners(corners)
        val page = gainMap().edited(flat)
        val cells = (0 until page.width * page.height).filter { Color.red(page.getPixel(it % page.width, it / page.width)) > REST }
        val across = cells.map { it % page.width }
        val down = cells.map { it / page.width }
        val frame =
            RegionPrimitive.Rectangle(
                Point((across.min() + across.max() + 1) * 2f, (down.min() + down.max() + 1) * 2f),
                (across.max() - across.min() + 1) * 4f,
                (down.max() - down.min() + 1) * 4f,
                0f,
            )
        val redacted = flat.addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, frame)))).first
        assertEquals(setOf(0, REST), gainMap().edited(redacted).reds())
    }

    @Test
    fun aCropLeavesNothingOfWhatLiesOutside() {
        // One photo pixel past the secret, inside the cell that holds its edge
        val left = gainMap().edited(Document(size).copy(transform = ImageTransform(crop = Rect(200f, 0f, 400f, 200f))))
        assertEquals(50 to 50, left.width to left.height)
        assertEquals(setOf(REST), left.reds())
    }

    @Test
    fun valuesAreNeverConvertedAsColours() {
        val coloured = gainMap(Bitmap.Config.ARGB_8888)
        val value = coloured.gainmapContents.getPixel(5, 5)
        coloured.gainmapContents.setColorSpace(ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        val left = coloured.edited(covered.first())
        assertEquals(value, left.getPixel(5, 5))
        assertEquals(Color.BLACK, left.getPixel(40, 22))
    }

    @Test
    fun takingTheGainMapLeavesThePhotoWithout() {
        val photo = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        assertNull(photo.takeGainmap())
        photo.gainmap = gainMap()
        assertNotNull(photo.takeGainmap())
        assertFalse(photo.hasGainmap())
    }

    @Test
    fun onlyAJpegGetsTheGainMapAndNeverOneThatWasNotEdited() =
        runBlocking {
            for (format in ExportFormat.entries) {
                val photo = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
                val edited = gainMap()
                photo.gainmap = gainMap()
                val out = folder.newFile().path
                assertEquals(EncodeResult.Encoded, AndroidPhotoEncoder(dispatchers).encode(BitmapImage(photo, edited), format, 90, out))
                assertEquals("$format", format == ExportFormat.Jpeg, photo.hasGainmap())
                if (photo.hasGainmap()) assertEquals(edited.gainmapContents.generationId, photo.gainmap!!.gainmapContents.generationId)
            }
        }

    /** A gain map is laid over the whole picture whatever its size, so a resize takes it along as it is. */
    @Test
    fun aResizedJpegKeepsTheEditedGainMap() =
        runBlocking {
            val photo = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
            val edited = gainMap().also { it.edited(covered.first()) }
            for (to in listOf(ImageSize(200, 100), ImageSize(150, 300))) {
                val resized = AndroidImageResizer(dispatchers).resize(BitmapImage(photo, edited), to) as FlattenResult.Flattened
                val image = resized.image as BitmapImage
                assertEquals(to, ImageSize(image.width, image.height))
                assertEquals(
                    EncodeResult.Encoded,
                    AndroidPhotoEncoder(dispatchers).encode(image, ExportFormat.Jpeg, 90, folder.newFile().path),
                )
                val written = image.bitmap.gainmap!!
                assertEquals(setOf(0, REST), written.gainmapContents.reds())
                assertEquals(4f, written.ratioMax[0], 0f)
                image.close()
                assertFalse("The next try still needs it", edited.gainmapContents.isRecycled)
            }
        }

    private companion object {
        const val SECRET = 200
        const val REST = 40
    }
}
