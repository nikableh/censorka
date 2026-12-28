package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.add
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.region
import moe.nikableh.censorka.platform.AppDispatchers
import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A blur that may hold only so much memory: which strengths it averages, and how close that stays to the exact blur. */
class AveragedBlurTest {
    private val width = 900
    private val height = 1400

    /** Flat patches with hard edges, which show a wrong blur more than noise does. */
    private val image =
        Random(5).let { random ->
            IntArray(width * height) { OPAQUE or (it % width * 255 / width) }.also { argb ->
                repeat(150) {
                    val colour = OPAQUE or random.nextInt(0x1000000)
                    val left = random.nextInt(width)
                    val top = random.nextInt(height)
                    val right = minOf(width, left + random.nextInt(4, 200))
                    for (y in top until minOf(height, top + random.nextInt(3, 90))) argb.fill(colour, y * width + left, y * width + right)
                }
            }
        }

    private fun mask(
        box: PixelRect,
        covers: (x: Int, y: Int) -> Boolean = { _, _ -> true },
    ) = Mask(
        box.left,
        box.top,
        box.width,
        box.height,
        ByteArray(box.width * box.height) { if (covers(box.left + it % box.width, box.top + it / box.width)) -1 else 0 },
    )

    private val block = PixelRect(10, 10, 880, 1380)
    private val large = mask(block)
    private val oval =
        mask(block) { x, y -> ((x - 450) / 440f).pow(2) + ((y - 700) / 690f).pow(2) <= 1f }

    /** Runs out of the block to the edge of the image. */
    private val strip = mask(PixelRect(700, 600, 200, 24))

    private fun blurred(
        coverage: Coverage,
        budget: Long = Long.MAX_VALUE,
        argb: IntArray = image,
    ) = CountingTarget(Pixels(width, height, argb.copyOf())).also { blur(it, coverage, budget = budget) }

    private fun split(coverage: Coverage) =
        blurSplit(coverage.effects.map { BlurStrength(it, coverage.of(it).boxes(PixelRect(0, 0, width, height))) }, budget = 0).averaged

    @Test
    fun anAveragedBlurIsCloseToTheExactOne() {
        val erased = mask(block) { x, y -> x !in 300..420 && (x + y) % 700 > 90 }
        val cases =
            mapOf(
                "block" to Coverage(large, 90f),
                "strong block" to Coverage(large, 400f),
                "oval" to Coverage(oval, 130f),
                "erased" to Coverage(listOf(Coverage.Member(large, 90f, left = erased))),
                "half shown" to Coverage(large, 90f, opacity = 0.5f),
                "opacities" to Coverage(listOf(Coverage.Member(oval, 90f, opacity = 0.4f), Coverage.Member(strip, 90f))),
                "two strengths" to Coverage(listOf(Coverage.Member(oval, 200f), Coverage.Member(large, 90f))),
                "stroke touching" to Coverage(listOf(Coverage.Member(large, 90f), Coverage.Member(strip, 6f))),
            )
        for ((name, coverage) in cases) {
            assertEquals(if (name == "two strengths") 2 else 1, split(coverage), name)
            val exact = blurred(coverage).pixels
            val averaged = blurred(coverage, budget = 0).pixels
            assertTrue(difference(exact, averaged) <= 3, "$name is off by ${difference(exact, averaged)}")
            val shown = coverage.tile(PixelRect(0, 0, width, height)).shares
            for (i in image.indices) {
                val covered = shown.any { it.amount(i % width, i / width) > 0f }
                if (!covered) assertEquals(image[i], averaged.argb[i], "$name changed ${i % width}, ${i / width}")
            }
        }
    }

    @Test
    fun aLongStrokeOutOfAnAveragedAreaShowsNoLineBetweenItsWindows() {
        val wide = 2600
        val tall = 1300
        val noise = Random(9)
        val argb = IntArray(wide * tall) { OPAQUE or (it % wide * 255 / wide) }
        repeat(400) {
            val colour = OPAQUE or noise.nextInt(0x1000000)
            val left = noise.nextInt(wide)
            val top = noise.nextInt(tall)
            for (y in top until minOf(tall, top + 60)) argb.fill(colour, y * wide + left, y * wide + minOf(wide, left + 300))
        }
        val area = Coverage.Member(mask(PixelRect(1100, 50, 1450, 1200)), 260f)
        val along = Coverage.Member(mask(PixelRect(20, 500, 2500, 160)), 40f)
        val across = Coverage.Member(mask(PixelRect(300, 0, 90, 1300)), 24f)
        for (members in listOf(listOf(area, along), listOf(area, along, across))) {
            val (exact, limited) =
                listOf(Long.MAX_VALUE, 0L).map { budget ->
                    Pixels(wide, tall, argb.copyOf()).also { blur(it, Coverage(members), budget = budget) }
                }
            assertTrue(difference(exact, limited) <= 3, "${members.size} members are off by ${difference(exact, limited)}")
        }
    }

    @Test
    fun clearPixelsAveragedStayAsClear() {
        val coverage = Coverage(large, 90f)
        val clear = IntArray(image.size) { if (it % width > 450) image[it] and 0x40FFFFFF else image[it] }
        val exact = blurred(coverage, argb = clear).pixels
        assertTrue(difference(exact, blurred(coverage, budget = 0, argb = clear).pixels) <= 3)
    }

    @Test
    fun aBlurWithinItsBudgetKeepsEveryPixel() {
        val coverage = Coverage(listOf(Coverage.Member(large, 90f), Coverage.Member(strip, 6f)))
        assertTrue(blurred(coverage).pixels.argb contentEquals blurred(coverage, TIGHT_BLUR_MEMORY).pixels.argb)
    }

    @Test
    fun anAveragedBlurReadsABandAtATime() {
        val largest = blurred(Coverage(large, 90f), budget = 0).areas.maxOf { it.area }
        assertTrue(largest <= 1024 * 1024, "It read $largest pixels at once")
        assertTrue(blurred(Coverage(large, 90f)).areas.maxOf { it.area } > largest)
    }

    @Test
    fun aRenderPassesItsLimitOnToTheBlur() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val size = ImageSize(width, height)
            val shape = region(add(rectangle(10f, 10f, 890f, 1390f))).withStyle(RedactionStyle.Blur(0.6f))
            val document = Document(size).addLayer(shape).first
            val target = CountingTarget(Pixels(width, height, image.copyOf()))
            RedactionRenderer(FakeMaskRasterizer(), AppDispatchers(dispatcher, dispatcher))
                .render(document, target, RenderMode.Export, LayerSources { null }, blurMemory = 0)
            assertTrue(target.areas.maxOf { it.area } <= 1024 * 1024)
        }

    @Test
    fun aBlurOfMostOfA50MpPhotoFitsTheTightBudget() {
        val whole = PixelRect(0, 0, 8000, 6250)
        val most = PixelRect(800, 625, 6400, 5000)
        for (strength in listOf(0.2f, 0.6f, 1f)) {
            for (box in listOf(most, whole)) {
                val strengths = listOf(BlurStrength(sigma(box.height, strength), listOf(box)))
                assertTrue(blurSplit(strengths, Long.MAX_VALUE).bytes > 150 * MEGABYTE)
                val split = blurSplit(strengths, TIGHT_BLUR_MEMORY)
                assertEquals(1, split.averaged)
                assertTrue(split.bytes <= TIGHT_BLUR_MEMORY, "$box at $strength holds ${split.bytes / MEGABYTE} MB")
            }
        }
        // The weakest blur needs the most cells. It goes a little over, which a 192 MB heap still has room for
        val weakest = blurSplit(listOf(BlurStrength(sigma(whole.height, 0f), listOf(whole))), TIGHT_BLUR_MEMORY)
        assertEquals(1, weakest.averaged)
        assertTrue(weakest.bytes < 72 * MEGABYTE, "It holds ${weakest.bytes / MEGABYTE} MB")
    }

    @Test
    fun aThinStrokeKeepsItsWindowsBesideAnAveragedArea() {
        val area = BlurStrength(sigma(5000, 0.6f), listOf(PixelRect(800, 625, 6400, 5000)))
        val stroke = BlurStrength(sigma(40, 0.6f), listOf(PixelRect(0, 3000, 8000, 40)))
        val split = blurSplit(listOf(area, stroke), TIGHT_BLUR_MEMORY)
        assertEquals(1, split.averaged)
        assertTrue(split.bytes <= TIGHT_BLUR_MEMORY)
        // Two strokes across the photo fit their windows, where cells over the box round both would be more
        val crossing = listOf(BlurStrength(sigma(100, 1f), listOf(PixelRect(0, 3000, 8000, 100), PixelRect(4000, 0, 100, 6250))))
        assertEquals(0, blurSplit(crossing, TIGHT_BLUR_MEMORY).averaged)
    }

    private fun sigma(
        shorter: Int,
        strength: Float,
    ) = shorter / 50f * 50f.pow(strength)

    private fun difference(
        a: Pixels,
        b: Pixels,
    ): Int = a.argb.indices.maxOf { i -> (0..24 step 8).maxOf { abs((a.argb[i] ushr it and 0xFF) - (b.argb[i] ushr it and 0xFF)) } }

    private companion object {
        const val OPAQUE = -0x1000000
        const val MEGABYTE = 1024L * 1024
    }
}
