package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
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
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.platform.AppDispatchers
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A preview with the change from one document to another laid over it shows what a preview of the other would. */
class RenderedChangeTest {
    private val size = ImageSize(256, 256)
    private val noise = Random(7).let { random -> Pixels(256, 256, IntArray(256 * 256) { OPAQUE or random.nextInt(0x1000000) }) }
    private val empty = Document(size)

    /** Bright and dark blocks that a strong blur makes one colour and a weak one does not. */
    private val blocks =
        Random(3).let { random ->
            val cells = IntArray(16 * 16) { if (random.nextBoolean()) 0xF0C0A0 else 0x102030 }
            Pixels(256, 256, IntArray(256 * 256) { i -> OPAQUE or cells[i / 256 / 16 * 16 + i % 256 / 16] })
        }

    /** Smooth, with a clear left edge that fades in. */
    private val colours =
        Pixels(
            120,
            90,
            IntArray(120 * 90) { i ->
                val x = i % 120
                val y = i / 120
                ((x * 6 - 60).coerceIn(0, 255) shl 24) or (x * 2 shl 16) or (y * 2 shl 8) or (255 - x)
            },
        )
    private val picture =
        LayerShape.Image(ImageId("picture"), ImageSize(120, 90), RegionPrimitive.Rectangle(Point(120f, 115f), 120f, 90f))

    @Test
    fun aNewLayerShowsAsThePreviewWill() =
        runTest {
            for (style in styles) assertSame("$style", empty, empty.plus(box(60f, 70f, 170f, 150f, style)))
        }

    @Test
    fun aHigherLayerCoversTheChange() =
        runTest {
            val from = empty.plus(line(50f, blur)).plus(box(100f, 20f, 150f, 230f, RedactionStyle.Solid(0xFF0000)))
            for (style in styles) {
                val to = from.addPath(LayerId(1), StrokePath(listOf(Point(30f, 120f), Point(220f, 140f)), 30f, EndCaps.Round, style))
                val shown = assertSame("$style", from, to)
                assertEquals(OPAQUE or 0xFF0000, shown[125, 130])
            }
        }

    @Test
    fun aChangeUnderABlurChangesTheBlur() =
        runTest {
            val from = empty.plus(line(50f, RedactionStyle.Solid())).plus(box(100f, 20f, 200f, 230f, blur))
            assertSame("under", from, from.addPath(LayerId(1), StrokePath(listOf(Point(30f, 120f), Point(220f, 140f)), 30f, EndCaps.Round)))
        }

    @Test
    fun aMarkBesideABlurChangesItWhereTheyShareAPreviewPixel() {
        // In a preview at 0.25 the box and the mark both lie in the pixel from 100 to 104
        val from = empty.plus(LayerShape.Stroke.single(listOf(Point(103.8f, 60f)), 1f, EndCaps.Round, style = RedactionStyle.Solid()))
        val to = empty.plus(LayerShape.Stroke.single(listOf(Point(103.8f, 90f)), 1f, EndCaps.Round, style = RedactionStyle.Solid()))
        val steps = listOf(from, to).map { DrawSteps(FakeMaskRasterizer()).of(it.plus(box(40f, 20f, 102.1f, 200f, blur)).layers, size) }
        assertTrue(changedPaints(steps[0], steps[1], 0.25f).any { it.isEffect })
        assertFalse(changedPaints(steps[0], steps[1], 2f).any { it.isEffect })
    }

    @Test
    fun aLayerThatTouchesOthersChangesTheirWholeGroup() =
        runTest {
            for (style in listOf(blur, pixelate)) {
                val stronger = if (style == blur) RedactionStyle.Blur(0.6f) else RedactionStyle.Pixelate(0.6f)
                val apart = empty.plus(box(20f, 20f, 90f, 230f, style)).plus(box(170f, 20f, 240f, 230f, style))
                assertSame("join $style", apart, apart.plus(line(120f, stronger)))
            }
        }

    @Test
    fun aLayerThatEndsAGroupChangesBothHalves() =
        runTest {
            val one = empty.plus(box(20f, 20f, 130f, 230f, blur))
            val group = one.plus(box(110f, 20f, 240f, 230f, RedactionStyle.Blur(0.6f)))
            // Drawn above the lower blur, so the upper one no longer joins it
            val split = group.addLayer(line(120f, RedactionStyle.Solid()), above = LayerId(1)).first
            assertSame("split", group, split)
            // Where one blur fades into the other a pixel is the sum of two, each rounded on its own
            assertSame("joined again", split, group, levels = 2)
        }

    @Test
    fun aMovedLayerLeavesNothingBehind() =
        runTest {
            for (style in styles) {
                val from = empty.plus(box(40f, 40f, 120f, 110f, style)).plus(line(170f, pixelate))
                val to = from.updateLayer(LayerId(1)) { it.copy(shape = it.shape.translated(Point(37f, 51f))) }
                assertSame("$style", from, to)
            }
        }

    @Test
    fun widthsAndOpacitiesShowAsThePreviewWill() =
        runTest {
            val faint = empty.plus(line(60f, blur)).updateLayer(LayerId(1)) { it.copy(previewOpacity = 0.4f) }
            val wide = StrokePath(listOf(Point(40f, 90f), Point(200f, 170f)), 60f, EndCaps.Round, blur)
            assertSame("wider", faint, faint.addPath(LayerId(1), wide))
        }

    @Test
    fun anEraseShowsAsThePreviewWill() =
        runTest {
            for (style in styles) {
                val wide = StrokePath(listOf(Point(40f, 90f), Point(200f, 100f)), 50f, EndCaps.Flat, style)
                val from = empty.plus(line(200f, blur)).plus(line(60f, style)).addPath(LayerId(2), wide)
                val erased = from.addPath(LayerId(2), erase)
                val shown = assertSame("erase $style", from, erased)
                assertEquals(noise[130, 90], shown[130, 90])
                assertSame("undo $style", erased, from)
                assertSame("cover again $style", erased, erased.addPath(LayerId(2), wide))
                val above = from.plus(box(100f, 20f, 150f, 230f, pixelate))
                assertSame("under a layer $style", above, above.addPath(LayerId(2), erase))
            }
        }

    @Test
    fun hiddenLayersAndEqualDocumentsChangeNothing() =
        runTest {
            val one = empty.plus(line(60f, blur))
            assertNull(change(one, one.copy()))
            val hidden = one.updateLayer(LayerId(1)) { it.copy(hidden = true) }
            assertNull(change(hidden, hidden.addPath(LayerId(1), StrokePath(listOf(Point(1f, 1f)), 60f, EndCaps.Round, blur))))
            assertNull(change(empty, one, within = PixelRect(0, 200, 256, 56)))
        }

    @Test
    fun onlyWhatIsAskedForComesBack() =
        runTest {
            val within = PixelRect(90, 80, 40, 30)
            for (style in styles) {
                val made = assertNotNull(change(empty, empty.plus(box(60f, 70f, 170f, 150f, style)), within))
                assertEquals(within, made.area)
                assertSame("$style", empty, empty.plus(box(60f, 70f, 170f, 150f, style)), within)
            }
        }

    /** Past the budget the work is done at half size, so it is close rather than equal. */
    @Test
    fun aLargeChangeStaysCloseAtHalfSize() =
        runTest {
            val large = ImageSize(1200, 1200)
            val photo =
                Pixels(
                    1200,
                    1200,
                    IntArray(1200 * 1200) { i ->
                        OPAQUE or
                            (0x010101 * (128 + 100 * sin(i % 1200 / 31f) * sin(i / 1200 / 23f)).toInt())
                    },
                )
            for (style in listOf(RedactionStyle.Blur(0.3f), RedactionStyle.Pixelate(0.3f), RedactionStyle.SmartFill)) {
                val to = Document(large).plus(box(100f, 100f, 1100f, 1100f, style))
                val made = assertNotNull(change(Document(large), to, source = photo))
                assertEquals(600, made.frame.width)
                val whole = preview(to, photo)
                var total = 0L
                for (y in 110 until 1090) {
                    for (x in 110 until 1090) {
                        total += abs((whole[x, y] and 0xFF) - (made.pixels[x / 2 - made.area.left, y / 2 - made.area.top] and 0xFF))
                    }
                }
                assertTrue(total / (980.0 * 980) < 3, "$style is off by ${total / (980.0 * 980)} levels")
            }
        }

    @Test
    fun aHeldLayerAmongOthersPutsTogetherToThePreview() =
        runTest {
            val held = box(60f, 70f, 170f, 150f, blur)
            for (style in styles) {
                val moving = held.withStyle(style)
                assertHeld("alone $style", empty, empty.plus(moving), LayerId(1))
                for (other in styles + listOf(RedactionStyle.Blur(0.6f), RedactionStyle.Pixelate(0.6f), RedactionStyle.Blur(0.1f))) {
                    val beside = box(120f, 30f, 200f, 240f, other)
                    for (opacity in listOf(1f, 0.5f)) {
                        val over = empty.plus(moving).plus(beside)
                        assertHeld(
                            "$style $opacity under $other",
                            empty,
                            over.updateLayer(LayerId(1)) { it.copy(previewOpacity = opacity) },
                            LayerId(1),
                        )
                        assertHeld(
                            "$style under $other $opacity",
                            empty,
                            over.updateLayer(LayerId(2)) { it.copy(previewOpacity = opacity) },
                            LayerId(1),
                        )
                    }
                    assertHeld("$style over $other", empty, empty.plus(beside).plus(moving), LayerId(2))
                }
            }
        }

    @Test
    fun aHeldLayerKeepsTheOthersInTheirGroups() =
        runTest {
            val strong = RedactionStyle.Blur(0.5f)
            val weak = RedactionStyle.Blur(0.1f)
            // A held blur lies between the strengths of these two, and any other layer between them in the stack
            val pairs = listOf(strong to weak, weak to strong, RedactionStyle.Pixelate(0.8f) to pixelate)
            for ((one, other) in pairs) {
                val below = empty.plus(box(20f, 20f, 110f, 130f, one))
                for (style in styles) {
                    val all = below.plus(box(150f, 180f, 230f, 240f, style)).plus(box(60f, 100f, 200f, 124f, other))
                    assertHeld("$style between $one and $other", all, all, LayerId(2))
                    assertHeld("new $style between $one and $other", empty, all, LayerId(2))
                }
                // The held one lies under the upper of the two, which shows it through
                val under = below.plus(box(150f, 90f, 230f, 240f, RedactionStyle.Solid())).plus(box(60f, 100f, 200f, 124f, other))
                assertHeld("under $other beside $one", under, under, LayerId(2))
            }
        }

    /** What a moved blur uncovers of its group looks blurred like the group beside it, not like the weaker layer alone. */
    @Test
    fun aMovedBlurUncoversNoWeakerOneBeforeTheNextRender() =
        runTest {
            val boxes = listOf(box(20f, 20f, 150f, 130f, blur), box(100f, 50f, 235f, 170f, blur), box(40f, 90f, 170f, 230f, blur))
            for (strengths in listOf(listOf(0f, 0.19f, 1f), listOf(1f, 0.19f, 0f), listOf(0.19f, 1f, 0f))) {
                for (opacity in listOf(1f, 0.6f)) {
                    val all =
                        boxes.zip(strengths).fold(empty) { document, (shape, strength) ->
                            val (next, layer) = document.addLayer(shape.withStyle(RedactionStyle.Blur(strength)))
                            next.updateLayer(layer.id) { it.copy(previewOpacity = opacity) }
                        }
                    for (layer in all.layers) {
                        val made = assertNotNull(held(all, all, layer.id, null, blocks))
                        val others = (all.layers - layer).map { covered(it.shape) }
                        val was = covered(layer.shape)
                        for (by in listOf(Point(12f, 9f), Point(-12f, 9f), Point(9f, -12f), Point(-9f, -12f))) {
                            val moved = all.updateLayer(layer.id) { it.copy(shape = it.shape.translated(by)) }
                            val shown = putTogether(made, all, layer, by, blocks)
                            val expected = preview(moved, blocks)
                            val covers = covered(layer.shape.translated(by))
                            var worst = 0
                            for (i in shown.argb.indices) {
                                val beside = others.any { it[i] }
                                val came = i - by.y.toInt() * size.width - by.x.toInt()
                                val left = beside && was[i] && !covers[i]
                                val hidden = !beside && covers[i] && others.any { it.getOrElse(came) { false } }
                                if (left || hidden) worst = maxOf(worst, shown.off(expected, i))
                            }
                            // Without the group's colours up to 139
                            assertTrue(worst <= 45, "$strengths at $opacity, ${layer.id} moved by $by is off by $worst")
                        }
                    }
                }
            }
        }

    private fun covered(shape: LayerShape): BooleanArray {
        val pixels = BooleanArray(size.width * size.height)
        FakeMaskRasterizer().rasterize(shape, 1f, size.width, size.height)?.forEach(size.width, size.height) { i, _ -> pixels[i] = true }
        return pixels
    }

    @Test
    fun aHeldLayerLeavesNothingWhereThePreviewHadIt() =
        runTest {
            for (style in styles) {
                val from = empty.plus(line(60f, blur)).plus(box(40f, 40f, 120f, 110f, style)).plus(line(170f, RedactionStyle.Solid()))
                val to = from.updateLayer(LayerId(2)) { it.copy(shape = it.shape.translated(Point(37f, 51f))) }
                assertHeld("$style", from, to, LayerId(2))
            }
        }

    @Test
    fun aHeldImagePutsTogetherToThePreview() =
        runTest {
            val turned = picture.copy(frame = picture.frame.copy(rotationDegrees = 20f))
            val clipped = picture.translated(Point(90f, 80f))
            for ((what, image) in listOf("upright" to picture, "turned" to turned, "past the edge" to clipped)) {
                assertHeld(what, empty, empty.plus(image), LayerId(1))
                for (style in styles) {
                    val beside = box(120f, 30f, 200f, 240f, style)
                    assertHeld("$what over $style", empty, empty.plus(beside).plus(image), LayerId(2))
                    val under = empty.plus(image).plus(beside)
                    assertHeld("$what under $style", empty, under, LayerId(1))
                    assertHeld("$style over $what", empty, under, LayerId(2))
                    val faint = under.updateLayer(LayerId(1)) { it.copy(previewOpacity = 0.5f) }
                    assertHeld("faint $what under $style", empty, faint, LayerId(1))
                }
                assertHeld("moved $what", empty.plus(image.translated(Point(-30f, -20f))), empty.plus(image), LayerId(1))
            }
        }

    @Test
    fun aMovedImageShowsAsThePreviewWill() =
        runTest {
            for (style in styles) {
                val from = empty.plus(picture).plus(box(100f, 20f, 150f, 230f, style))
                val to = from.updateLayer(LayerId(1)) { it.copy(shape = it.shape.translated(Point(37f, 21f))) }
                assertSame("under $style", from, to)
            }
        }

    @Test
    fun aHeldImagePastThePhotosEdgeHasItsOwnColours() =
        runTest {
            for (aside in listOf(-150f, -185f)) {
                val from = empty.plus(picture.translated(Point(aside, 0f)))
                val fill = assertNotNull(held(from, from, LayerId(1), null)?.fill, "at $aside")
                assertTrue(fill.area.left < 0, "at $aside the fill starts at ${fill.area.left}")
                for (y in listOf(80, 115, 150)) {
                    for (x in listOf(-20, -8)) {
                        val expected = colours[x - (60 + aside.toInt()), y - 70]
                        assertEquals(expected, fill.pixels[x - fill.area.left, y - fill.area.top], "at $aside, $x and $y")
                    }
                }
            }
        }

    @Test
    fun theOthersAreRenderedOnceUnderAMovingImage() =
        runTest {
            val from = empty.plus(picture).plus(box(100f, 20f, 150f, 230f, RedactionStyle.SmartFill))
            val first = assertNotNull(held(from, from, LayerId(1), null))
            val moved = from.updateLayer(LayerId(1)) { it.copy(shape = it.shape.translated(Point(37f, 21f))) }
            assertSame(first.rest, held(from, moved, LayerId(1), first)?.rest)
        }

    @Test
    fun theOtherLayersAreRenderedOnce() =
        runTest {
            val from = empty.plus(box(40f, 40f, 120f, 110f, blur)).plus(line(170f, RedactionStyle.Solid()))
            val first = assertNotNull(held(from, from, LayerId(1), null))
            val moved = from.updateLayer(LayerId(1)) { it.copy(shape = it.shape.translated(Point(37f, 51f))) }
            assertSame(first.rest, held(from, moved, LayerId(1), first)?.rest)
            val changed = moved.updateLayer(LayerId(2)) { it.copy(previewOpacity = 0.5f) }
            assertNotSame(first.rest, held(from, changed, LayerId(1), first)?.rest)
            assertNull(held(from, from.updateLayer(LayerId(1)) { it.copy(hidden = true) }, LayerId(1), null))
        }

    private suspend fun TestScope.held(
        from: Document,
        to: Document,
        layer: LayerId,
        kept: HeldRender?,
        source: Pixels = noise,
    ) = renderer().renderHeld(from, to, layer, Halves(source), PixelRect.of(size), sampler(source), kept)

    /** Checks that the parts of [layer]'s render, drawn as [HeldRender] says over the preview of [from], give that of [to]. */
    private suspend fun TestScope.assertHeld(
        what: String,
        from: Document,
        to: Document,
        layer: LayerId,
    ) {
        val made = assertNotNull(held(from, to, layer, null), what)
        val shown = putTogether(made, from, to.layer(layer)!!)
        val expected = preview(to, noise)
        for (i in shown.argb.indices) {
            val off = shown.off(expected, i)
            assertTrue(off <= 3, "$what is off by $off at ${i % size.width}, ${i / size.width}")
        }
    }

    /** What the canvas shows of [made] over the preview of [from] with the finger having moved the layer by [by] since. */
    private suspend fun TestScope.putTogether(
        made: HeldRender,
        from: Document,
        layer: Layer,
        by: Point = Point(0f, 0f),
        source: Pixels = noise,
    ): Pixels {
        val shown = preview(from, source)
        val fill = assertNotNull(made.fill)
        val mask = FakeMaskRasterizer().rasterize(made.shape.translated(by), 1f, size.width, size.height)!!
        made.rest.under?.let { shown.lay(it) }
        val under = shown.copy()
        made.near?.let { shown.lay(it) }
        mask.forEach(size.width, size.height) { index, _ -> shown.argb[index] = under.argb[index] }
        val aside = if (made.fillStays) Point(0f, 0f) else by
        shown.drawFill(fill.pixels, fill.area.left + aside.x.toInt(), fill.area.top + aside.y.toInt(), mask, layer.previewOpacity)
        made.rest.over?.let { shown.lay(it, except = made.over?.area) }
        made.over?.let { shown.lay(it) }
        return shown
    }

    private fun Pixels.off(
        other: Pixels,
        index: Int,
    ): Int = (0..16 step 8).maxOf { abs((argb[index] shr it and 0xFF) - (other.argb[index] shr it and 0xFF)) }

    private fun Pixels.lay(
        change: RenderedChange,
        except: PixelRect? = null,
    ) {
        for (i in change.pixels.argb.indices) {
            val pixel = change.pixels.argb[i]
            val x = change.area.left + i % change.area.width
            val y = change.area.top + i / change.area.width
            if (pixel == 0 || (except != null && x in except.left until except.right && y in except.top until except.bottom)) continue
            argb[y * width + x] = blend(this[x, y], pixel, (pixel ushr 24) / 255f)
        }
    }

    /** Checks that the change laid over the preview of [from] is the preview of [to] inside [within], and returns it. */
    private suspend fun TestScope.assertSame(
        what: String,
        from: Document,
        to: Document,
        within: PixelRect = PixelRect.of(size),
        levels: Int = 1,
    ): Pixels {
        val shown = preview(from, noise)
        val made = assertNotNull(change(from, to, within), what)
        for (y in 0 until made.area.height) {
            for (x in 0 until made.area.width) {
                val pixel = made.pixels[x, y]
                if (pixel != 0) shown.argb[(made.area.top + y) * size.width + made.area.left + x] = pixel
            }
        }
        val expected = preview(to, noise)
        for (y in within.top until within.bottom) {
            for (x in within.left until within.right) {
                val off = (0..16 step 8).maxOf { abs((shown[x, y] shr it and 0xFF) - (expected[x, y] shr it and 0xFF)) }
                assertTrue(off <= levels, "$what is off by $off at $x, $y")
            }
        }
        return shown
    }

    private suspend fun TestScope.preview(
        document: Document,
        source: Pixels,
    ): Pixels =
        Pixels(source.width, source.height, source.argb.copyOf()).also {
            renderer().render(document, it, RenderMode.Preview, sampler(source))
        }

    @Test
    fun aChangeOnALongPreviewLiesWhereTheLayerIs() =
        runTest {
            val long = Document(ImageSize(144, 2399))
            val preview = Pixels(144 / 7, 2399 / 7, IntArray(144 / 7 * (2399 / 7)) { OPAQUE or 0xFFFFFF })
            val solid = assertNotNull(change(long, long.plus(box(20f, 2300f, 120f, 2350f, RedactionStyle.Solid())), source = preview))
            val step = 2399f / preview.height
            assertEquals(2300f, solid.area.top * step, 2 * step)
            assertEquals(2350f, solid.area.bottom * step, 2 * step)
        }

    private suspend fun TestScope.change(
        from: Document,
        to: Document,
        within: PixelRect? = null,
        source: Pixels = noise,
    ): RenderedChange? =
        renderer().renderChange(from, to, Halves(source), within ?: PixelRect(0, 0, source.width, source.height), sampler(source))

    private fun TestScope.renderer() = RedactionRenderer(FakeMaskRasterizer(), dispatchers())

    private fun TestScope.sampler(source: Pixels) =
        SourceSampler(InMemorySourceRegionReader(source), FakeMaskRasterizer(), dispatchers(), LayerPictures(images()))

    private fun TestScope.images() = FileImages({ _, _ -> InMemorySourceRegionReader(colours) }, DraftFiles("/draft"), dispatchers())

    private fun TestScope.dispatchers() = StandardTestDispatcher(testScheduler).let { AppDispatchers(it, it) }

    private fun Document.plus(shape: LayerShape): Document = addLayer(shape).first

    private fun line(
        y: Float,
        style: RedactionStyle,
    ) = LayerShape.Stroke.single(listOf(Point(30f, y), Point(220f, y + 20f)), 24f, EndCaps.Round, style = style)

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

    /** [full] and its halves, each pixel the average of the four it covers. */
    private class Halves(
        full: Pixels,
    ) : ScaledSource {
        private val levels = generateSequence(full) { half(it) }.take(3).toList()

        override fun size(halvings: Int) = levels[halvings].let { ImageSize(it.width, it.height) }

        override fun read(
            rect: PixelRect,
            halvings: Int,
        ): Pixels =
            Pixels(
                rect.width,
                rect.height,
                IntArray(rect.width * rect.height) {
                    levels[halvings][
                        rect.left + it % rect.width, rect.top +
                            it / rect.width,
                    ]
                },
            )

        private fun half(from: Pixels): Pixels {
            val width = from.width / 2
            return Pixels(
                width,
                from.height / 2,
                IntArray(width * (from.height / 2)) { i ->
                    val x = i % width * 2
                    val y = i / width * 2
                    val four = listOf(from[x, y], from[x + 1, y], from[x, y + 1], from[x + 1, y + 1])
                    (0..16 step 8).fold(OPAQUE) { pixel, shift -> pixel or (four.sumOf { it shr shift and 0xFF } / 4 shl shift) }
                },
            )
        }
    }

    private companion object {
        const val OPAQUE = -0x1000000
        val erase = StrokePath(listOf(Point(130f, 20f), Point(130f, 150f)), 30f, EndCaps.Round, style = null)
        val blur = RedactionStyle.Blur(0.3f)
        val pixelate = RedactionStyle.Pixelate(0.3f)
        val styles = listOf(blur, pixelate, RedactionStyle.Solid(0x203040), RedactionStyle.SmartFill)
    }
}
