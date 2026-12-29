package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.addPath
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.eraser
import moe.nikableh.censorka.domain.geometry.isHit
import moe.nikableh.censorka.domain.geometry.stroke
import moe.nikableh.censorka.platform.AppDispatchers
import okio.IOException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RedactionRendererTest {
    private val size = ImageSize(256, 256)

    private fun TestScope.dispatchers(): AppDispatchers {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return AppDispatchers(dispatcher, dispatcher)
    }

    private fun TestScope.renderer(): RedactionRenderer = RedactionRenderer(FakeMaskRasterizer(), dispatchers())

    private fun TestScope.sampler(source: Pixels): SourceSampler =
        SourceSampler(InMemorySourceRegionReader(source), FakeMaskRasterizer(), dispatchers())

    private fun TestScope.noImages() = FileImages({ _, _ -> null }, DraftFiles("/draft"), dispatchers())

    private fun Pixels.copy() = Pixels(width, height, argb.copyOf())

    /** Renders with smart fill read from [source] at full size, the source as it was before any layer. */
    private suspend fun TestScope.render(
        document: Document,
        pixels: Pixels,
        mode: RenderMode,
        source: Pixels = pixels.copy(),
    ) = renderer().render(document, pixels, mode, sampler(source))

    private suspend fun TestScope.render(
        document: Document,
        pixels: PixelTarget,
        mode: RenderMode,
        sources: LayerSources,
    ) = renderer().render(document, pixels, mode, sources)

    private fun rectangle(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = LayerShape.Region(
        listOf(
            RegionPart(
                CombineOp.Add,
                RegionPrimitive.Rectangle(
                    Point((left + right) / 2f, (top + bottom) / 2f),
                    right - left,
                    bottom - top,
                ),
            ),
        ),
    )

    private fun noise(
        width: Int = size.width,
        height: Int = size.height,
        seed: Int = 7,
    ): Pixels {
        val random = Random(seed)
        return Pixels(width, height, IntArray(width * height) { OPAQUE or random.nextInt(0x1000000) })
    }

    private fun filled(
        colour: Int,
        size: ImageSize = this.size,
    ) = Pixels(size.width, size.height, IntArray(size.width * size.height) { colour })

    private fun document(vararg layers: Pair<LayerShape, RedactionStyle>): Document =
        layers.fold(Document(size)) { document, (shape, style) -> document.addLayer(shape.withStyle(style)).first }

    /** Box averages [pixels] down by [factor], the way a sampled decode shrinks an image. */
    private fun shrink(
        pixels: Pixels,
        factor: Int,
    ): Pixels {
        val width = pixels.width / factor
        val height = pixels.height / factor
        return Pixels(
            width,
            height,
            IntArray(width * height) { i ->
                val x0 = i % width * factor
                val y0 = i / width * factor
                var result = OPAQUE
                for (shift in listOf(0, 8, 16)) {
                    var sum = 0
                    for (y in y0 until y0 + factor) for (x in x0 until x0 + factor) sum += (pixels[x, y] shr shift) and 0xFF
                    result = result or ((sum + factor * factor / 2) / (factor * factor) shl shift)
                }
                result
            },
        )
    }

    private fun meanDifference(
        a: Pixels,
        b: Pixels,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Double {
        var total = 0L
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                for (shift in listOf(0, 8, 16)) total += abs(((a[x, y] shr shift) and 0xFF) - ((b[x, y] shr shift) and 0xFF))
                count += 3
            }
        }
        return total.toDouble() / count
    }

    /** Only the erased spot changes, back to the image, so what is left of a blur keeps its look. */
    @Test
    fun anEraseUncoversTheImageAndChangesNothingElse() =
        runTest {
            val source = noise()
            val styles = listOf(RedactionStyle.Solid(), RedactionStyle.Blur(0.4f), RedactionStyle.Pixelate(0.4f), RedactionStyle.SmartFill)
            for (style in styles) {
                val line = StrokePath(listOf(Point(30f, 100f), Point(220f, 110f)), 40f, EndCaps.Round, style)
                val shape = LayerShape.Stroke(listOf(line, line.copy(points = listOf(Point(60f, 80f), Point(60f, 200f)), width = 20f)))
                val erase = eraser(Point(150f, 40f), Point(150f, 180f), width = 30f)
                // A second layer that touches, so the first is one of a group
                val beside = LayerShape.Stroke(listOf(line.copy(points = listOf(Point(40f, 200f), Point(220f, 200f)))))
                val whole = document(shape to style, beside to style)
                val erased = whole.addPath(whole.layers.first().id, erase)
                val gone = LayerShape.Stroke(listOf(erase.copy(style = style)))
                for (mode in RenderMode.entries) {
                    val before = source.copy().also { render(whole, it, mode, source) }
                    val after = source.copy().also { render(erased, it, mode, source) }
                    for (y in 0 until size.height) {
                        for (x in 0 until size.width) {
                            val point = Point(x + 0.5f, y + 0.5f)
                            val uncovered = gone.isHit(point, 0f) && !beside.isHit(point, 0f)
                            assertEquals(if (uncovered) source[x, y] else before[x, y], after[x, y], "$style $mode at $x, $y")
                        }
                    }
                }
            }
        }

    @Test
    fun anEraseShowsTheRedactionOfTheLayerBelow() =
        runTest {
            val source = noise()
            val line = stroke(Point(30f, 100f), Point(220f, 100f), width = 40f)
            val below = document(line to RedactionStyle.Solid(0x336699))
            val (both, top) = below.addLayer(line.withStyle(RedactionStyle.Solid(0xFF0000)))
            val pixels = source.copy()
            render(both.addPath(top.id, eraser(Point(130f, 100f), width = 30f)), pixels, RenderMode.Export)
            assertEquals(OPAQUE or 0x336699, pixels[130, 100])
            assertEquals(OPAQUE or 0xFF0000, pixels[60, 100])
        }

    @Test
    fun blurSamplesOnlyPixelsInsideTheLayer() =
        runTest {
            val pixels = filled(RED)
            val inside = rectangle(64f, 64f, 192f, 192f)
            for (y in 64 until 192) for (x in 64 until 192) pixels.argb[y * size.width + x] = GREY

            render(document(inside to RedactionStyle.Blur(1f)), pixels, RenderMode.Export)

            for (y in 64 until 192) for (x in 64 until 192) assertEquals(GREY, pixels[x, y], "Pixel $x, $y")
            assertEquals(RED, pixels[63, 100])
        }

    @Test
    fun pixelateBlocksFollowTheImageGridAndThinEdgeBlocksJoinTheirNeighbour() =
        runTest {
            val pixels = noise()
            val shape = rectangle(37f, 21f, 237f, 141f)
            render(document(shape to RedactionStyle.Pixelate(0.75f)), pixels, RenderMode.Export)

            assertEquals(60f, RedactionStrength.pixelateBlock(shape, 0.75f), 1e-3f)
            // The grid lines at 60, 120 and 180 cut 23 and 39 pixels at the left and top, and 57 and 21 at the right
            // and bottom, so the 23 and 21 pixel strips join the blocks next to them
            assertBlocks(pixels, listOf(37, 120, 180, 237), listOf(21, 60, 141))
        }

    @Test
    fun pixelateBlocksLineUpAcrossLayers() =
        runTest {
            val pixels = noise()
            val left = rectangle(10f, 20f, 110f, 120f)
            val right = rectangle(150f, 40f, 250f, 140f)
            render(document(left to RedactionStyle.Pixelate(0.5f), right to RedactionStyle.Pixelate(0.5f)), pixels, RenderMode.Export)

            assertEquals(25f, RedactionStrength.pixelateBlock(left, 0.5f), 1e-3f)
            assertBlocks(pixels, listOf(10, 25, 50, 75, 110), listOf(20, 50, 75, 100, 120))
            assertBlocks(pixels, listOf(150, 175, 200, 225, 250), listOf(40, 75, 100, 125, 140))
        }

    /** Every block between the given column and row edges is one colour, and each differs from the one beside it. */
    private fun assertBlocks(
        pixels: Pixels,
        columns: List<Int>,
        rows: List<Int>,
    ) {
        for ((top, bottom) in rows.zipWithNext()) {
            for ((left, right) in columns.zipWithNext()) {
                val colours = (top until bottom).flatMap { y -> (left until right).map { x -> pixels[x, y] } }.toSet()
                assertEquals(1, colours.size, "Block $left, $top")
                if (right != columns.last()) assertTrue(pixels[right, top] != pixels[left, top], "Block $left, $top ends at $right")
            }
        }
    }

    @Test
    fun twoStrokesThatMeetOrOverlapRenderLikeOneStroke() =
        runTest {
            val source = noise()
            val one = LayerShape.Stroke.single(listOf(Point(32f, 128f), Point(224f, 128f)), 40f, EndCaps.Round)
            val meeting =
                listOf(
                    LayerShape.Stroke.single(listOf(Point(32f, 128f), Point(128f, 128f)), 40f, EndCaps.Round),
                    LayerShape.Stroke.single(listOf(Point(128f, 128f), Point(224f, 128f)), 40f, EndCaps.Round),
                )
            val overlapping =
                listOf(
                    LayerShape.Stroke.single(listOf(Point(32f, 128f), Point(170f, 128f)), 40f, EndCaps.Round),
                    LayerShape.Stroke.single(listOf(Point(90f, 128f), Point(224f, 128f)), 40f, EndCaps.Round),
                )
            for (style in listOf(RedactionStyle.Blur(0.6f), RedactionStyle.Pixelate(0.6f))) {
                val alone = source.copy()
                render(document(one to style), alone, RenderMode.Export, source)
                for (pair in listOf(meeting, overlapping)) {
                    val two = source.copy()
                    render(document(pair[0] to style, pair[1] to style), two, RenderMode.Export, source)
                    // A blur over a mask box of another size rounds differently, by one level at most
                    val levels = (0 until alone.argb.size).maxOf { i -> channelDifference(alone.argb[i], two.argb[i]) }
                    assertTrue(levels <= if (style is RedactionStyle.Blur) 1 else 0, "$style on $pair differs by $levels levels")
                }
            }
        }

    private fun channelDifference(
        a: Int,
        b: Int,
    ): Int = listOf(0, 8, 16, 24).maxOf { abs(((a shr it) and 0xFF) - ((b shr it) and 0xFF)) }

    @Test
    fun aWeakerLayerBesideAStrongerOneIsNeverLessCoveredThanAlone() =
        runTest {
            val source = noise()
            val weak = rectangle(32f, 64f, 128f, 192f)
            val strong = rectangle(128f, 64f, 224f, 192f)
            val styles = listOf<(Float) -> RedactionStyle>({ RedactionStyle.Blur(it) }, { RedactionStyle.Pixelate(it) })
            for (style in styles) {
                val alone = source.copy()
                render(document(weak to style(0.1f)), alone, RenderMode.Export, source)
                val merged = source.copy()
                render(document(weak to style(0.1f), strong to style(1f)), merged, RenderMode.Export, source)
                val shown = detail(alone, 40, 72, 120, 184)
                val left = detail(merged, 40, 72, 120, 184)
                assertTrue(left <= shown * 1.01, "${style(0.1f)} keeps $left levels of detail beside a stronger layer, $shown alone")
            }
        }

    @Test
    fun aTouchingLayerLeavesTheRestOfAnotherAsItWas() =
        runTest {
            val source = noise()
            val stroke = LayerShape.Stroke.single(listOf(Point(20f, 128f), Point(200f, 128f)), 20f, EndCaps.Flat)
            val area = rectangle(120f, 40f, 250f, 220f)
            for (style in listOf(RedactionStyle.Blur(0.6f), RedactionStyle.Pixelate(0.6f))) {
                val strokeAlone = source.copy().also { render(document(stroke to style), it, RenderMode.Export, source) }
                val areaAlone = source.copy().also { render(document(area to style), it, RenderMode.Export, source) }
                val both = source.copy().also { render(document(stroke to style, area to style), it, RenderMode.Export, source) }

                // A blur samples what it touches, so it may differ as far from the area as the stroke's own blur reaches, and
                // the area's blur fades out over two of its sigmas. Its box passes are cut at the edge of a buffer of another size, which moves edge pixels by up to 4 levels on noise
                val reach =
                    if (style is RedactionStyle.Blur) {
                        val fade = ceil(RedactionStrength.blurSigma(area, 0.6f) * 2).toInt()
                        max(blurReach(RedactionStrength.blurSigma(stroke, 0.6f)), fade)
                    } else {
                        0
                    }
                for (y in 118 until 138) {
                    for (x in 20 until 120 - reach) {
                        assertTrue(
                            channelDifference(strokeAlone[x, y], both[x, y]) <=
                                if (reach >
                                    0
                                ) {
                                    5
                                } else {
                                    0
                                },
                            "$style changed the stroke at $x, $y",
                        )
                    }
                }
                val kept = detail(areaAlone, 121, 41, 249, 219)
                assertTrue(detail(both, 121, 41, 249, 219) <= kept + 0.1, "$style is weaker where the area covers the stroke")

                val swapped = source.copy().also { render(document(area to style, stroke to style), it, RenderMode.Export, source) }
                assertContentEquals(both.argb, swapped.argb, "$style depends on the order")
            }
        }

    @Test
    fun aWiderStrokeInTheSameLayerLeavesTheRestOfANarrowOneAsItWas() =
        runTest {
            val source = noise()
            for (style in listOf(RedactionStyle.Blur(0.6f), RedactionStyle.Pixelate(0.6f))) {
                val narrow = StrokePath(listOf(Point(20f, 128f), Point(200f, 128f)), 20f, EndCaps.Flat, style)
                val wide = StrokePath(listOf(Point(190f, 40f), Point(190f, 220f)), 80f, EndCaps.Flat, style)
                val alone =
                    source.copy().also {
                        render(
                            Document(size).addLayer(LayerShape.Stroke(listOf(narrow))).first,
                            it,
                            RenderMode.Export,
                            source,
                        )
                    }
                val both =
                    source.copy().also {
                        render(Document(size).addLayer(LayerShape.Stroke(listOf(narrow, wide))).first, it, RenderMode.Export, source)
                    }
                for (y in 118 until 138) {
                    for (x in 20 until 100) {
                        assertTrue(
                            channelDifference(alone[x, y], both[x, y]) <= 5,
                            "$style at $x, $y",
                        )
                    }
                }
            }
        }

    @Test
    fun aSolidBetweenTwoBlursKeepsThemApart() =
        runTest {
            val source = noise()
            val below = rectangle(32f, 32f, 128f, 224f)
            val solid = rectangle(64f, 96f, 112f, 160f)
            val above = rectangle(128f, 32f, 224f, 224f)
            val layers =
                listOf(
                    below to RedactionStyle.Blur(0.8f),
                    solid to RedactionStyle.Solid(0x123456),
                    above to RedactionStyle.Blur(0.2f),
                )

            val together = source.copy()
            render(document(*layers.toTypedArray()), together, RenderMode.Export, source)
            val oneByOne = source.copy()
            for (layer in layers) render(document(layer), oneByOne, RenderMode.Export, source)

            assertEquals(OPAQUE or 0x123456, together[88, 128])
            assertContentEquals(oneByOne.argb, together.argb)
        }

    @Test
    fun aGroupInThePreviewTakesTheHighestOpacityOfItsMembersAtEachPixel() =
        runTest {
            val pixels = filled(WHITE)
            for (y in 0 until size.height) {
                for (x in 0 until size.width) {
                    if ((x / 8 + y / 8) % 2 ==
                        0
                    ) {
                        pixels.argb[y * size.width + x] = OPAQUE
                    }
                }
            }
            var document =
                document(
                    rectangle(0f, 0f, 128f, 128f) to RedactionStyle.Blur(1f),
                    rectangle(64f, 0f, 192f, 128f) to RedactionStyle.Blur(1f),
                )
            val (first, second) = document.layers.map { it.id }
            document = document.updateLayer(first) { it.copy(previewOpacity = 0f) }.updateLayer(second) { it.copy(previewOpacity = 1f) }
            val source = pixels.copy()

            render(document, pixels, RenderMode.Preview, source)

            // Only the first layer covers x below 64, where it shows nothing, and the overlap takes the second's full strength
            assertEquals(source[20, 60], pixels[20, 60])
            for (x in listOf(100, 150)) assertTrue(pixels[x, 60] != OPAQUE && pixels[x, 60] != WHITE, "Pixel $x is blurred")
        }

    @Test
    fun aGroupIsTheSameAtEveryScale() =
        runTest {
            // A gap of two image pixels is half a pixel at a quarter of the size, so the grouping must not come from it
            val source = noise()
            val weak = rectangle(64f, 64f, 126f, 192f)
            val strong = rectangle(128f, 64f, 192f, 192f)
            val document = document(weak to RedactionStyle.Blur(0f), strong to RedactionStyle.Blur(1f))
            val full = source.copy()
            val preview = shrink(source, 4)
            render(document, full, RenderMode.Export, source)
            render(document, preview, RenderMode.Preview, source)

            val exported = detail(shrink(full, 4), 17, 18, 31, 46)
            val shown = detail(preview, 17, 18, 31, 46)
            assertTrue(exported <= shown + 0.5, "The export keeps $exported levels where the preview shows $shown")
        }

    @Test
    fun aPreviewCoversLikeTheFullImage() =
        runTest {
            val source = noise()
            val shape = rectangle(64f, 64f, 192f, 192f)
            for (style in listOf(RedactionStyle.Pixelate(0f), RedactionStyle.Blur(0f), RedactionStyle.Blur(1f), RedactionStyle.SmartFill)) {
                val full = Pixels(source.width, source.height, source.argb.copyOf())
                val preview = shrink(source, 4)
                render(document(shape to style), full, RenderMode.Export)
                render(document(shape to style), preview, RenderMode.Export, source)

                // Edge pixels mix in and out of the layer when shrunk, so only the inside is compared
                val difference = meanDifference(shrink(full, 4), preview, 17, 17, 47, 47)
                assertTrue(difference < 3.0, "$style differs by $difference levels")
            }
        }

    @Test
    fun aRenderReadsAndWritesAPieceAtATimeAndOnlyNearItsLayers() =
        runTest {
            val image = ImageSize(1600, 1200)
            // Strokes in opposite corners make one layer whose box is nearly the whole image
            val lines = listOf(Point(40f, 60f) to Point(400f, 80f), Point(1200f, 1120f) to Point(1560f, 1140f))
            val strokes = LayerShape.Stroke(lines.map { (from, to) -> StrokePath(listOf(from, to), 40f, EndCaps.Round) })
            val styles =
                listOf(RedactionStyle.Solid(0x336699), RedactionStyle.SmartFill, RedactionStyle.Blur(1f), RedactionStyle.Pixelate(1f))
            for (style in styles) {
                val document = Document(image).addLayer(strokes.withStyle(style)).first
                val target = CountingTarget(noise(image.width, image.height))
                render(document, target, RenderMode.Export) { OPAQUE }
                assertTrue(target.areas.isNotEmpty(), "$style drew nothing")
                val largest = target.areas.maxOf { it.area }
                // A blur reads its reach round a tile, here 117 pixels each way
                assertTrue(largest <= image.width * image.height / 3, "$style took $largest pixels at once")
                val middle = PixelRect(700, 500, 200, 200)
                assertTrue(target.areas.all { it.intersect(middle).isEmpty }, "$style touched the empty middle")
            }
        }

    @Test
    fun hiddenLayersDoNotDrawAndPreviewOpacityAppliesOnlyToThePreview() =
        runTest {
            val shape = rectangle(0f, 0f, 16f, 16f)
            var document = document(shape to RedactionStyle.Solid(0x000000))
            val id = document.layers.single().id
            document = document.updateLayer(id) { it.copy(previewOpacity = 0.5f) }

            val preview = filled(WHITE)
            render(document, preview, RenderMode.Preview)
            assertEquals(OPAQUE or 0x808080, preview[4, 4])

            val export = filled(WHITE)
            render(document, export, RenderMode.Export)
            assertEquals(OPAQUE, export[4, 4])

            val hidden = filled(WHITE)
            render(document.updateLayer(id) { it.copy(hidden = true) }, hidden, RenderMode.Export)
            assertEquals(WHITE, hidden[4, 4])
        }

    @Test
    fun smartFillTakesTheMedianOfTheSourceNotOfLayersUnderIt() =
        runTest {
            val pixels = filled(GREY)
            for (x in 0 until 10) pixels.argb[x] = RED
            val shape = rectangle(0f, 0f, 32f, 32f)

            render(
                document(shape to RedactionStyle.Solid(0x000000), shape to RedactionStyle.SmartFill),
                pixels,
                RenderMode.Export,
            )

            assertEquals(GREY, pixels[0, 0])
            assertEquals(GREY, pixels[20, 20])
        }

    @Test
    fun blurOverASolidLayerKeepsItSolid() =
        runTest {
            val pixels = noise()
            val shape = rectangle(32f, 32f, 96f, 96f)
            val stroke = LayerShape.Stroke.single(listOf(Point(40f, 64f), Point(88f, 64f)), 12f, EndCaps.Round)

            render(document(shape to RedactionStyle.Solid(0x123456), stroke to RedactionStyle.Blur()), pixels, RenderMode.Export)

            assertEquals(OPAQUE or 0x123456, pixels[64, 64])
        }

    @Test
    fun smartFillInThePreviewTakesTheFullResolutionMedian() =
        runTest {
            // Two black columns to one white: the full image's median is black, a 4x shrink of it is grey
            val source = Pixels(size.width, size.height, IntArray(size.width * size.height) { i -> if (i % 3 == 2) WHITE else OPAQUE })
            val shape = rectangle(64f, 64f, 192f, 192f)
            val full = source.copy()
            val preview = shrink(source, 4)
            assertTrue(preview[20, 20] != OPAQUE, "The shrunk texture is no longer black")

            render(document(shape to RedactionStyle.SmartFill), full, RenderMode.Export)
            render(document(shape to RedactionStyle.SmartFill), preview, RenderMode.Preview, source)

            assertEquals(OPAQUE, full[100, 100])
            assertEquals(OPAQUE, preview[25, 25])
        }

    @Test
    fun aMedianReadInTilesMatchesOneReadOfTheWholeLayer() =
        runTest {
            val source = noise(width = 2300, height = 40, seed = 3)
            val shape = LayerShape.Stroke.single(listOf(Point(5f, 20f), Point(2290f, 18f)), 30f, EndCaps.Round)
            val mask = FakeMaskRasterizer().rasterize(shape, 1f, source.width, source.height)!!

            assertEquals(medianColour(source, mask), sampler(source).colourOf(FillSample(shape)))
        }

    @Test
    fun mediansAreReadOncePerShape() =
        runTest {
            val reader = CountingReader(InMemorySourceRegionReader(noise()))
            val sampler = SourceSampler(reader, FakeMaskRasterizer(), dispatchers())
            val shape = rectangle(10f, 10f, 50f, 50f)

            val first = sampler.colourOf(FillSample(shape))
            val reads = reader.reads
            assertEquals(first, sampler.colourOf(FillSample(shape)))
            assertEquals(reads, reader.reads)
            sampler.colourOf(FillSample(rectangle(10f, 10f, 60f, 50f)))
            assertTrue(reader.reads > reads)
            assertEquals(null, sampler.colourOf(FillSample(rectangle(300f, 300f, 320f, 320f))))
        }

    @Test
    fun aRegionRendersAsTheSameRectangleOfTheFullImage() =
        runTest {
            val source = noise()
            val document =
                document(
                    rectangle(20f, 20f, 120f, 90f) to RedactionStyle.Solid(0x123456),
                    rectangle(60f, 50f, 200f, 160f) to RedactionStyle.Blur(0.5f),
                    rectangle(150f, 140f, 250f, 230f) to RedactionStyle.Pixelate(0.2f),
                    rectangle(0f, 200f, 60f, 256f) to RedactionStyle.SmartFill,
                )
            val full = source.copy()
            render(document, full, RenderMode.Preview, source)

            val rect = PixelRect(140, 130, 15, 15)
            val region = renderer().renderRegion(document, sampler(source), rect)!!
            for (y in 0 until rect.height) {
                for (x in 0 until rect.width) assertEquals(full[rect.left + x, rect.top + y], region[x, y], "Pixel $x, $y")
            }
            val corner = renderer().renderRegion(document, sampler(source), PixelRect(250, 250, 20, 20))!!
            assertEquals(6, corner.width)
            assertEquals(full[255, 255], corner[5, 5])
        }

    @Test
    fun aRegionOfABlurThatFadesIntoAnotherIsThatOfTheFullImage() =
        runTest {
            val source = noise()
            // The group starts at odd places, so a read of it cuts the image elsewhere than the full render does
            for ((left, top) in listOf(61f to 53f, 66f to 58f)) {
                val area = rectangle(left, top, left + 90f, top + 100f)
                val stroke = LayerShape.Stroke.single(listOf(Point(left + 40f, 100f), Point(250f, 118f)), 22f, EndCaps.Round)
                val document = document(area to RedactionStyle.Blur(0.7f), stroke to RedactionStyle.Blur(0.4f))
                val full = source.copy().also { render(document, it, RenderMode.Preview, source) }
                val rect = PixelRect(left.toInt() + 80, 95, 60, 30)
                val region = renderer().renderRegion(document, sampler(source), rect)!!
                for (y in 0 until rect.height) {
                    for (x in 0 until rect.width) assertEquals(full[rect.left + x, rect.top + y], region[x, y], "$left, $top at $x, $y")
                }
            }
        }

    @Test
    fun anAimMovingInsideOneBlurRendersItOnce() =
        runTest {
            val source = noise()
            val document = document(rectangle(60f, 50f, 200f, 160f) to RedactionStyle.Blur(0.5f))
            val reader = CountingReader(InMemorySourceRegionReader(source))
            val sampler = SourceSampler(reader, FakeMaskRasterizer(), dispatchers())
            val first = renderer().renderArea(document, sampler, PixelRect(100, 100, 24, 24))!!
            assertTrue(first.grown)
            val reads = reader.reads

            val next = PixelRect(150, 120, 24, 24)
            val second = renderer().renderArea(document, sampler, next, first)!!
            assertSame(first, second)
            assertEquals(reads, reader.reads)
            val fresh = renderer().renderRegion(document, sampler(source), next)!!
            assertContentEquals(fresh.argb, second.cut(next).argb)

            // A patch poking past the blur's right edge still cuts from the kept area
            val edge = PixelRect(190, 120, 24, 24)
            val third = renderer().renderArea(document, sampler, edge, first)!!
            assertSame(first, third)
            assertContentEquals(renderer().renderRegion(document, sampler(source), edge)!!.argb, third.cut(edge).argb)
            assertEquals(reads, reader.reads)

            // An edited document renders again, even over the same blur
            val edited = document.addLayer(rectangle(0f, 0f, 10f, 10f)).first
            assertNotSame(first, renderer().renderArea(edited, sampler, next, first))
            assertTrue(reader.reads > reads)
        }

    @Test
    fun aLazySamplerOpensOnlyForSmartFill() =
        runTest {
            val source = noise()
            var opens = 0
            val lazy =
                LazySourceSampler(noImages(), LayerPictures()) {
                    opens++
                    sampler(source)
                }
            render(document(rectangle(20f, 20f, 60f, 60f) to RedactionStyle.Solid()), source.copy(), RenderMode.Preview, lazy)
            assertEquals(0, opens)
            render(document(rectangle(20f, 20f, 60f, 60f) to RedactionStyle.SmartFill), source.copy(), RenderMode.Preview, lazy)
            render(document(rectangle(30f, 30f, 60f, 60f) to RedactionStyle.SmartFill), source.copy(), RenderMode.Preview, lazy)
            assertEquals(1, opens)
        }

    @Test
    fun aLazySamplerThatFailsToOpenFailsTheSmartFillRender() =
        runTest {
            val lazy = LazySourceSampler(noImages(), LayerPictures()) { null }
            val document = document(rectangle(20f, 20f, 60f, 60f) to RedactionStyle.SmartFill)
            assertFailsWith<IOException> { render(document, noise(), RenderMode.Preview, lazy) }
        }

    @Test
    fun aLazySamplerKeepsAnOpenItsCallerCancelled() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var opens = 0
            val lazy =
                LazySourceSampler(noImages(), LayerPictures()) {
                    opens++
                    gate.await()
                    sampler(noise())
                }
            val first = launch { lazy.get() }
            testScheduler.runCurrent()
            first.cancel()
            gate.complete(Unit)
            first.join()
            lazy.get()
            assertEquals(1, opens)
        }

    private class CountingReader(
        private val reader: SourceRegionReader,
    ) : SourceRegionReader by reader {
        var reads = 0

        override suspend fun read(
            rect: PixelRect,
            sampleSize: Int,
        ): Pixels {
            reads++
            return reader.read(rect, sampleSize)
        }
    }

    /** Mean step between neighbouring pixels inside the box, the fine detail that keeps text readable. */
    private fun detail(
        pixels: Pixels,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Double {
        var total = 0L
        var count = 0
        for (y in top until bottom - 1) {
            for (x in left until right - 1) {
                for (shift in listOf(0, 8, 16)) {
                    val here = (pixels[x, y] shr shift) and 0xFF
                    total += abs(here - ((pixels[x + 1, y] shr shift) and 0xFF)) + abs(here - ((pixels[x, y + 1] shr shift) and 0xFF))
                    count += 2
                }
            }
        }
        return total.toDouble() / count
    }

    @Test
    fun eachStepUpTheSliderLeavesLessDetail() =
        runTest {
            val source = noise()
            val region = rectangle(64f, 64f, 192f, 192f)
            val stroke = LayerShape.Stroke.single(listOf(Point(32f, 128f), Point(224f, 128f)), 96f, EndCaps.Flat)
            val steps = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
            for ((shape, rows) in listOf(region to (64 until 192), stroke to (80 until 176))) {
                for (style in listOf<(Float) -> RedactionStyle>({ RedactionStyle.Blur(it) }, { RedactionStyle.Pixelate(it) })) {
                    val left =
                        steps.map { step ->
                            val pixels = source.copy()
                            render(document(shape to style(step)), pixels, RenderMode.Export)
                            detail(pixels, 64, rows.first, 192, rows.last)
                        }
                    assertTrue(left.first() < detail(source, 64, rows.first, 192, rows.last), "${style(0f)} on $shape")
                    assertTrue(left.zipWithNext().all { (below, above) -> above < below }, "${style(0f)} on $shape: $left")
                }
            }
        }

    @Test
    fun theExportCoversEveryStyleAtLeastAsMuchAsThePreviewShows() =
        runTest {
            val source = noise()
            val region = rectangle(64f, 64f, 192f, 192f)
            val stroke = LayerShape.Stroke.single(listOf(Point(32f, 128f), Point(224f, 128f)), 96f, EndCaps.Flat)
            val styles =
                listOf(
                    RedactionStyle.Solid(0x202020),
                    RedactionStyle.Blur(0f),
                    RedactionStyle.Blur(1f),
                    RedactionStyle.Pixelate(0f),
                    RedactionStyle.Pixelate(1f),
                    RedactionStyle.SmartFill,
                )
            val sourceDetail = detail(shrink(source, 4), 18, 18, 46, 46)
            // Preview pixels well inside each layer: the region spans 16 to 48 and the stroke 20 to 44 down
            for ((shape, rows) in listOf(region to 18..46, stroke to 22..42)) {
                for (style in styles) {
                    for (opacity in listOf(1f, 0.6f)) {
                        var document = document(shape to style)
                        val id = document.layers.single().id
                        document = document.updateLayer(id) { it.copy(previewOpacity = opacity) }
                        val full = source.copy()
                        val preview = shrink(source, 4)
                        render(document, full, RenderMode.Export, source)
                        render(document, preview, RenderMode.Preview, source)

                        // Inside the layer at preview scale, away from edges that mix in and out of it when shrunk
                        val exported = detail(shrink(full, 4), 18, rows.first, 46, rows.last)
                        val shown = detail(preview, 18, rows.first, 46, rows.last)
                        assertTrue(
                            exported <= shown + 0.5,
                            "$style on ${shape::class.simpleName} at $opacity keeps $exported levels of detail where the preview shows $shown",
                        )
                        if (style.covers()) {
                            assertTrue(
                                exported < sourceDetail / 4,
                                "$style on ${shape::class.simpleName} leaves $exported of $sourceDetail",
                            )
                        }
                    }
                }
            }
        }

    @Test
    fun aLongPreviewShowsALayerWhereTheFileHasIt() =
        runTest {
            // Neither side divides by the sample size, so a decoder rounds both down
            for (long in listOf(ImageSize(144, 2399), ImageSize(2399, 144))) {
                val tall = long.height > long.width
                val shape = if (tall) rectangle(20f, 2300f, 120f, 2350f) else rectangle(2300f, 20f, 2350f, 120f)
                val document = Document(long).addLayer(shape.withStyle(RedactionStyle.Solid())).first
                for (sample in listOf(5, 7, 11)) {
                    val preview = filled(OPAQUE or 0xFFFFFF, ImageSize(long.width / sample, long.height / sample))
                    renderer().render(document, preview, RenderMode.Preview, LayerSources { null })
                    val covered = preview.argb.indices.filter { preview.argb[it] != OPAQUE or 0xFFFFFF }
                    val along = covered.map { if (tall) it / preview.width else it % preview.width }
                    val across = covered.map { if (tall) it % preview.width else it / preview.width }
                    val longest = maxOf(preview.width, preview.height) / 2399f
                    val shortest = minOf(preview.width, preview.height) / 144f
                    val case = "$long at $sample"
                    assertEquals(2300 * longest, along.min().toFloat(), 1f, case)
                    assertEquals(2350 * longest, along.max() + 1f, 1f, case)
                    assertEquals(20 * shortest, across.min().toFloat(), 1f, case)
                    assertEquals(120 * shortest, across.max() + 1f, 1f, case)
                }
            }
        }

    // At 0 blur and pixelate barely soften, so only full strength has to leave nothing of the content
    private fun RedactionStyle.covers(): Boolean =
        when (this) {
            is RedactionStyle.Blur -> strength == 1f
            is RedactionStyle.Pixelate -> strength == 1f
            else -> true
        }

    @Test
    fun smallSigmasTakeAnExactKernel() {
        for (sigma in (5..34).map { it * 0.1f }) {
            val kernel = gaussKernel(sigma)
            val radius = kernel.size / 2
            val variance = kernel.indices.sumOf { (it - radius) * (it - radius) * kernel[it].toDouble() }
            assertEquals(1.0, kernel.sum().toDouble(), 1e-4, "Sum at $sigma")
            assertTrue(variance > 0.85 * sigma * sigma && variance <= 1.0001 * sigma * sigma, "Variance $variance at $sigma")
        }
    }

    @Test
    fun boxesReachTheGaussiansVarianceAndStayClose() {
        for (sigma in (6..400).map { it * 0.75f }) {
            val variance = boxesForGauss(sigma).sumOf { (it * it - 1) / 12.0 }
            val asked = sigma.toDouble() * sigma
            assertTrue(variance >= asked && variance < asked * 1.2, "Sigma $sigma gives variance $variance")
        }
    }

    private companion object {
        const val OPAQUE = -0x1000000
        const val RED = OPAQUE or 0xFF0000
        const val GREY = OPAQUE or 0x808080
        const val WHITE = -1
    }
}
