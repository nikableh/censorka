package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Stretch
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.outputToSource
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.geometry.scaled
import moe.nikableh.censorka.domain.geometry.stretched
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.platform.AppDispatchers
import okio.IOException
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AddedImagesTest {
    private val photo = noise(100, 100, seed = 1)
    private val document = Document(ImageSize(100, 100))
    private val id = ImageId("added")

    @Test
    fun anImageOfThePhotosSizeLiesExactlyOverIt() =
        runTest {
            val added = noise(100, 100, seed = 2)
            assertContentEquals(added.argb, export(document.plus(placed(added)), added).argb)
        }

    @Test
    fun aLargerImageKeepsItsSizeAndIsClipped() =
        runTest {
            val added = noise(500, 500, seed = 2)
            val out = export(document.plus(placed(added)), added)
            assertEquals(100, out.width)
            for (y in 0 until 100) for (x in 0 until 100) assertEquals(added[200 + x, 200 + y], out[x, y])
        }

    @Test
    fun aSmallerImageKeepsItsPixelsInTheMiddle() =
        runTest {
            val added = noise(31, 16, seed = 2)
            val shape = placed(added)
            val out = export(document.plus(shape), added)
            val left = (shape.frame.center.x - 15.5f).toInt()
            val top = (shape.frame.center.y - 8f).toInt()
            assertTrue(left in 34..35 && top == 42, "$left, $top")
            for (y in 0 until 100) {
                for (x in 0 until 100) {
                    val inside = x - left in 0 until 31 && y - top in 0 until 16
                    assertEquals(if (inside) added[x - left, y - top] else photo[x, y], out[x, y])
                }
            }
        }

    @Test
    fun scalingDownAndBackCostsNoQuality() =
        runTest {
            val added = noise(90, 70, seed = 2)
            val shape = placed(added)
            val pivot = shape.frame.center
            val small = shape.scaled(pivot, 0.05f) as LayerShape.Image
            assertEquals(4.5f, small.frame.width, 1e-4f)
            val back = small.scaled(pivot, 20f)
            assertContentEquals(export(document.plus(shape), added).argb, export(document.plus(back), added).argb)
        }

    @Test
    fun anImageReadsTheRightWayRoundHoweverThePhotoIsShown() =
        runTest {
            val added = noise(30, 20, seed = 2)
            for (turns in 0..3) {
                for ((across, down) in listOf(false to false, true to false, false to true, true to true)) {
                    val shown = document.copy(transform = ImageTransform(turns, across, down))
                    val out = export(shown.plus(shown.placedImage(id, ImageSize(30, 20))), added)
                    val size = outputSize(shown.imageSize, shown.transform)
                    assertEquals(ImageSize(100, 100), size)
                    for (y in 0 until 20) {
                        for (x in 0 until 30) {
                            val at = outputToSource(Point(35.5f + x, 40.5f + y), shown.imageSize, shown.transform)
                            assertEquals(added[x, y], out[floor(at.x).toInt(), floor(at.y).toInt()], "$turns $across $down at $x, $y")
                        }
                    }
                }
            }
        }

    @Test
    fun aShrunkImageIsTheAverageOfWhatItCovers() =
        runTest {
            // Alternating black and white columns, which picking single pixels would turn all black or all white
            val added = Pixels(800, 800, IntArray(800 * 800) { if (it % 2 == 0) OPAQUE else WHITE })
            for (factor in listOf(0.1f, 0.0834f, 0.0625f)) {
                val out = export(document.plus(placed(added).scaled(Point(50f, 50f), factor)), added)
                for (y in 40 until 60) {
                    for (x in 40 until 60) assertTrue(abs((out[x, y] and 0xFF) - 128) <= 2, "$factor gives ${out[x, y] and 0xFF}")
                }
            }
        }

    @Test
    fun anImageSqueezedOneWayIsTheAverageOfWhatItCovers() =
        runTest {
            val columns = Pixels(800, 60, IntArray(800 * 60) { if (it % 800 % 2 == 0) OPAQUE else WHITE })
            val rows = Pixels(60, 800, IntArray(60 * 800) { if (it / 60 % 2 == 0) OPAQUE else WHITE })
            for (times in listOf(0.1f, 0.0834f, 0.0625f)) {
                for ((added, degrees) in listOf(columns to 0f, rows to 90f)) {
                    val shape = placed(added).stretched(Point(50f, 50f), Stretch(times, degrees))
                    val out = export(document.plus(shape), added)
                    for (y in 40 until 60) {
                        for (x in 40 until 60) assertTrue(abs((out[x, y] and 0xFF) - 128) <= 6, "$times gives ${out[x, y] and 0xFF}")
                    }
                }
            }
        }

    @Test
    fun anImagesClearPartsShowThePhoto() =
        runTest {
            val half = 0x80 shl 24
            val added = Pixels(3, 1, intArrayOf(0x00FF0000, half or 0xFFFFFF, OPAQUE or 0x123456))
            val shape = placed(added)
            val left = floor(shape.frame.center.x - 1.5f + 0.5f).toInt()
            val top = floor(shape.frame.center.y).toInt()
            val out = export(document.plus(shape), added)
            assertEquals(photo[left, top], out[left, top])
            val red = photo[left + 1, top] shr 16 and 0xFF
            assertTrue(abs((out[left + 1, top] shr 16 and 0xFF) - (red + (255 - red) * 128 / 255)) <= 1)
            assertEquals(0xFF, out[left + 1, top] ushr 24)
            assertEquals(OPAQUE or 0x123456, out[left + 2, top])
        }

    @Test
    fun aClearPhotoTakesTheImagesColour() {
        assertEquals(0x80 shl 24 or 0x102030, drawOver(0, 0x80 shl 24 or 0x102030, 1f))
        assertEquals(0x405060, drawOver(0x405060, 0x00FFFFFF, 1f))
        assertEquals(OPAQUE or 0x102030, drawOver(0x405060, OPAQUE or 0x102030, 1f))
    }

    @Test
    fun opacityIsForThePreviewAlone() =
        runTest {
            val added = solid(100, 100, 0xFFFFFF)
            val faint = document.plus(placed(added)).updateLayer(LayerId(1)) { it.copy(previewOpacity = 0.5f) }
            assertEquals(WHITE, export(faint, added)[10, 10])
            val shown = render(faint, added, RenderMode.Preview)[10, 10] and 0xFF
            assertTrue(abs(shown - (255 + (photo[10, 10] and 0xFF)) / 2) <= 1)
        }

    @Test
    fun smartFillTakesTheColourOfTheImageItLiesOver() =
        runTest {
            val added = solid(40, 40, 0x3366CC)
            val fill = box(40f, 40f, 60f, 60f, RedactionStyle.SmartFill)
            val over = document.plus(placed(added)).plus(fill)
            for (mode in RenderMode.entries) assertEquals(OPAQUE or 0x3366CC, render(over, added, mode)[50, 50], "$mode")

            // Not one above it, a hidden one or one that lies elsewhere
            val alone = export(document.plus(fill), added)[50, 50]
            val away = over.updateLayer(LayerId(1)) { it.copy(shape = it.shape.translated(Point(-45f, 0f))) }
            assertEquals(alone, export(away, added)[50, 50])
            val hidden = over.updateLayer(LayerId(1)) { it.copy(hidden = true) }
            assertEquals(alone, export(hidden, added)[50, 50])
            val small = placed(added).scaled(Point(50f, 50f), 0.1f)
            assertEquals(alone, export(document.plus(fill).plus(small), added)[41, 41])
        }

    @Test
    fun aBlurAboveCoversTheImage() =
        runTest {
            val added = noise(100, 100, seed = 2)
            val blur = box(20f, 20f, 80f, 80f, RedactionStyle.Blur(1f))
            val out = export(document.plus(placed(added)).plus(blur), added)
            val expected = Pixels(100, 100, added.argb.copyOf())
            renderer().render(document.plus(blur), expected, RenderMode.Export, sources(added, added))
            assertContentEquals(expected.argb, out.argb)
        }

    @Test
    fun aFileThatDoesNotReadFailsTheRender() =
        runTest {
            val shown = document.plus(placed(photo))
            val gone = FileImages({ _, _ -> null }, DraftFiles("/draft"), dispatchers())
            val sources = SourceSampler(InMemorySourceRegionReader(photo), FakeMaskRasterizer(), dispatchers(), LayerPictures(gone))
            val other = FileImages({ _, _ -> InMemorySourceRegionReader(noise(10, 10, seed = 3)) }, DraftFiles("/draft"), dispatchers())
            val wrongSize = SourceSampler(InMemorySourceRegionReader(photo), FakeMaskRasterizer(), dispatchers(), LayerPictures(other))
            for (from in listOf(sources, wrongSize)) {
                assertFailsWith<IOException> { renderer().render(shown, photo.copy(), RenderMode.Export, from) }
            }
        }

    @Test
    fun aFileIsOpenedOnceAndClosed() =
        runTest {
            var opens = 0
            var closes = 0
            val paths = mutableListOf<String>()
            val images =
                FileImages(
                    { path, _ ->
                        opens++
                        paths += path
                        object : SourceRegionReader by InMemorySourceRegionReader(photo) {
                            override fun close() {
                                closes++
                            }
                        }
                    },
                    DraftFiles("/draft"),
                    dispatchers(),
                )
            val shape = placed(photo)
            repeat(3) { images.read(shape, PixelRect(0, 0, 10, 10), halvings = it, live = it == 0) }
            assertEquals(1, opens)
            assertEquals(listOf("/draft/images/added"), paths)
            images.close()
            assertEquals(1, closes)
        }

    @Test
    fun aLiveReadOfALargeImageStaysInMemory() =
        runTest {
            val large = solid(3000, 3000, 0x224466)
            val asked = mutableListOf<PixelRect>()
            val reader =
                object : SourceRegionReader by InMemorySourceRegionReader(large) {
                    override suspend fun read(
                        rect: PixelRect,
                        sampleSize: Int,
                    ): Pixels {
                        asked += rect
                        return InMemorySourceRegionReader(large).read(rect, sampleSize)
                    }
                }
            val images = FileImages({ _, _ -> reader }, DraftFiles("/draft"), dispatchers())
            val shape = LayerShape.Image(id, ImageSize(3000, 3000), RegionPrimitive.Rectangle(Point(50f, 50f), 3000f, 3000f))
            val area = PixelRect(100, 200, 64, 64)
            repeat(3) { assertEquals(2.0, images.read(shape, area, halvings = 0, live = true).spanX) }
            assertEquals(listOf(PixelRect(0, 0, 3000, 3000)), asked)
            assertEquals(1.0, images.read(shape, area, halvings = 0, live = false).spanX)
            assertEquals(area, asked.last())
        }

    @Test
    fun aLargeImageIsDrawnAPieceAtATime() =
        runTest {
            val photo = noise(1600, 1200, seed = 1)
            val added = noise(1600, 1200, seed = 2)
            val document = Document(ImageSize(1600, 1200))
            val target = CountingTarget(photo)
            renderer().render(
                document.plus(document.placedImage(id, ImageSize(1600, 1200))),
                target,
                RenderMode.Export,
                sources(photo, added),
            )
            assertContentEquals(added.argb, photo.argb)
            val largest = target.areas.maxOf { it.area }
            assertTrue(largest <= 1024 * 1024, "$largest pixels at once")
        }

    private fun placed(added: Pixels): LayerShape.Image = document.placedImage(id, ImageSize(added.width, added.height))

    private suspend fun TestScope.export(
        document: Document,
        added: Pixels,
    ): Pixels = render(document, added, RenderMode.Export)

    private suspend fun TestScope.render(
        document: Document,
        added: Pixels,
        mode: RenderMode,
    ): Pixels = photo.copy().also { renderer().render(document, it, mode, sources(photo, added)) }

    private fun TestScope.sources(
        photo: Pixels,
        added: Pixels,
    ) = SourceSampler(
        InMemorySourceRegionReader(photo),
        FakeMaskRasterizer(),
        dispatchers(),
        LayerPictures(FileImages({ _, _ -> InMemorySourceRegionReader(added) }, DraftFiles("/draft"), dispatchers())),
    )

    private fun TestScope.renderer() = RedactionRenderer(FakeMaskRasterizer(), dispatchers())

    private fun TestScope.dispatchers() = StandardTestDispatcher(testScheduler).let { AppDispatchers(it, it) }

    private fun Document.plus(shape: LayerShape): Document = addLayer(shape).first

    private fun Pixels.copy() = Pixels(width, height, argb.copyOf())

    private fun solid(
        width: Int,
        height: Int,
        rgb: Int,
    ) = Pixels(width, height, IntArray(width * height) { OPAQUE or rgb })

    private fun noise(
        width: Int,
        height: Int,
        seed: Int,
    ) = Random(seed).let { random -> Pixels(width, height, IntArray(width * height) { OPAQUE or random.nextInt(0x1000000) }) }

    private fun box(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        style: RedactionStyle,
    ) = LayerShape.Region(
        listOf(
            RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point((left + right) / 2, (top + bottom) / 2), right - left, bottom - top)),
        ),
        style,
    )

    private companion object {
        const val OPAQUE = -0x1000000
        const val WHITE = -1
    }
}
