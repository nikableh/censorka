package moe.nikableh.censorka.domain.render

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/** A blur or pixelate of only the pixels an area reads gives that area as the whole image would. */
class EffectSourceTest {
    private val width = 240
    private val height = 170
    private val image = Random(7).let { random -> IntArray(width * height) { random.nextInt() or OPAQUE } }
    private val areas = listOf(PixelRect(90, 60, 40, 30), PixelRect(0, 0, 25, 40), PixelRect(200, 140, 40, 30), PixelRect(-10, 150, 30, 40))

    @Test
    fun aBlurOfTheReadAreaMatchesTheWholeImage() {
        for (sigma in listOf(0.7f, 3f, 9f, 41f)) {
            val whole = Pixels(width, height, image.copyOf()).also { blur(it, covering(width, height), sigma) }
            for (area in areas) {
                val read = blurSource(area, sigma, width, height)
                val part = cut(read).also { blur(it, covering(read.width, read.height), sigma) }
                assertSame(whole, part, read, area.intersect(PixelRect(0, 0, width, height)), tolerance = 1, "sigma $sigma, $area")
            }
        }
    }

    @Test
    fun aPixelateOfTheReadAreaMatchesTheWholeImage() {
        for (block in listOf(2f, 2.6f, 7.3f, 33f, 400f)) {
            val whole = Pixels(width, height, image.copyOf()).also { pixelate(it, covering(width, height), block, 0f, 0f) }
            for (area in areas) {
                val read = pixelateSource(area, block, 0f, 0f, width, height)
                val part =
                    cut(
                        read,
                    ).also { pixelate(it, covering(read.width, read.height), block, -read.left.toFloat(), -read.top.toFloat()) }
                assertSame(whole, part, read, area.intersect(PixelRect(0, 0, width, height)), tolerance = 0, "block $block, $area")
            }
        }
    }

    private fun cut(read: PixelRect): Pixels =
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

    private fun covering(
        width: Int,
        height: Int,
    ) = Mask(0, 0, width, height, ByteArray(width * height) { -1 })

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
