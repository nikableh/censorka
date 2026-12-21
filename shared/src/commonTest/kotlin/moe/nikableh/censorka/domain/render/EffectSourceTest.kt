package moe.nikableh.censorka.domain.render

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A blur or pixelate of only the pixels an area reads gives that area as the whole image would. The large image is
 * worked out in several tiles, and some areas sit across the lines between them.
 */
class EffectSourceTest {
    private val small =
        Source(
            240,
            170,
            listOf(PixelRect(90, 60, 40, 30), PixelRect(0, 0, 25, 40), PixelRect(200, 140, 40, 30), PixelRect(-10, 150, 30, 40)),
        )
    private val large = Source(1300, 1100, listOf(PixelRect(500, 500, 30, 30), PixelRect(1010, 20, 30, 40), PixelRect(1280, 1020, 30, 90)))

    @Test
    fun aBlurOfTheReadAreaMatchesTheWholeImage() {
        for ((source, sigmas) in listOf(small to listOf(0.7f, 3f, 9f, 41f), large to listOf(3f, 30f))) {
            for (sigma in sigmas) {
                val whole = source.whole().also { blur(it, covering(it.width, it.height, sigma)) }
                for (area in source.areas) {
                    val read = blurSource(area, sigma, source.width, source.height)
                    val part = source.cut(read).also { blur(it, covering(read.width, read.height, sigma)) }
                    assertSame(whole, part, read, area.intersect(source.rect), tolerance = 1, "sigma $sigma, $area")
                }
            }
        }
    }

    @Test
    fun aPixelateOfTheReadAreaMatchesTheWholeImage() {
        for ((source, blocks) in listOf(small to listOf(2f, 2.6f, 7.3f, 33f, 400f), large to listOf(2.6f, 7.3f))) {
            for (block in blocks) {
                val whole = source.whole().also { pixelate(it, covering(it.width, it.height, block), 0f, 0f) }
                for (area in source.areas) {
                    val read = pixelateSource(area, block, 0f, 0f, source.width, source.height)
                    val part =
                        source
                            .cut(read)
                            .also { pixelate(it, covering(read.width, read.height, block), -read.left.toFloat(), -read.top.toFloat()) }
                    assertSame(whole, part, read, area.intersect(source.rect), tolerance = 0, "block $block, $area")
                }
            }
        }
    }

    @Test
    fun aCoarseBlurStaysCloseToTheFineOne() {
        for (sigma in listOf(8f, 17f, 45f)) {
            val fine = small.whole().also { blur(it, covering(it.width, it.height, sigma)) }
            val coarse = small.whole().also { blur(it, covering(it.width, it.height, sigma), coarse = true) }
            assertTrue(blurCell(sigma) > 1)
            assertSame(fine, coarse, small.rect, small.rect, tolerance = 6, "sigma $sigma")
        }
    }

    private class Source(
        val width: Int,
        val height: Int,
        val areas: List<PixelRect>,
    ) {
        private val image = Random(7).let { random -> IntArray(width * height) { random.nextInt() or OPAQUE } }
        val rect = PixelRect(0, 0, width, height)

        fun whole() = Pixels(width, height, image.copyOf())

        fun cut(read: PixelRect): Pixels =
            Pixels(
                read.width,
                read.height,
                IntArray(read.width * read.height) {
                    image[
                        (read.top + it / read.width) * width + read.left +
                            it % read.width,
                    ]
                },
            )
    }

    private fun covering(
        width: Int,
        height: Int,
        effect: Float,
    ) = Coverage(Mask(0, 0, width, height, ByteArray(width * height) { -1 }), effect)

    private fun assertSame(
        whole: Pixels,
        part: Pixels,
        read: PixelRect,
        area: PixelRect,
        tolerance: Int,
        at: String,
    ) {
        for (y in area.top until area.bottom) {
            for (x in area.left until area.right) {
                val expected = whole[x, y]
                val actual = part[x - read.left, y - read.top]
                for (shift in 0 until 32 step 8) {
                    val difference = abs((expected ushr shift and 0xFF) - (actual ushr shift and 0xFF))
                    assertTrue(
                        difference <= tolerance,
                        "$at at ($x, $y): ${expected.toUInt().toString(16)} against ${actual.toUInt().toString(16)}",
                    )
                }
            }
        }
    }

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
