package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.LayerShape

/**
 * An image to draw on, read and written a piece at a time, so one the platform holds, such as a bitmap, never has to fit
 * in the heap whole.
 */
interface PixelTarget {
    val width: Int
    val height: Int

    /** A copy of the pixels of [area], which lies inside the image. */
    fun read(area: PixelRect): Pixels

    /** Puts [pixels], the size of [area], where [area] lies. */
    fun write(
        area: PixelRect,
        pixels: Pixels,
    )
}

/** An image as non-premultiplied 0xAARRGGBB, row by row from the top left. */
class Pixels(
    override val width: Int,
    override val height: Int,
    val argb: IntArray = IntArray(width * height),
) : PixelTarget {
    init {
        require(width >= 0 && height >= 0 && argb.size == width * height) { "Expected ${width}x$height pixels, got ${argb.size}" }
    }

    operator fun get(
        x: Int,
        y: Int,
    ): Int = argb[y * width + x]

    override fun read(area: PixelRect): Pixels = cut(area, 0, 0)

    override fun write(
        area: PixelRect,
        pixels: Pixels,
    ) {
        for (y in 0 until area.height) {
            val start = y * area.width
            pixels.argb.copyInto(argb, (area.top + y) * width + area.left, start, start + area.width)
        }
    }
}

/**
 * How much of each pixel a layer covers, from 0 to 255, inside the box from ([left], [top]) of [width] by [height]
 * pixels. Pixels outside the box are not covered. Rows are [width] bytes long.
 */
class Mask(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val coverage: ByteArray,
) {
    init {
        require(width >= 0 && height >= 0 && coverage.size == width * height) { "Expected ${width}x$height coverage, got ${coverage.size}" }
    }

    /** Coverage at a pixel inside the box, from 0 to 255. */
    fun at(
        x: Int,
        y: Int,
    ): Int = coverage[(y - top) * width + (x - left)].toInt() and 0xFF
}

/** Turns layer geometry into coverage, each pixel whole or not at all. Lasso and polygon parts fill by nonzero winding, as the doc's fill rule says. */
fun interface MaskRasterizer {
    /**
     * Rasterises [shape] onto [width] by [height] pixels, where one image pixel spans [scale] pixels. Null when the
     * shape covers nothing there.
     */
    fun rasterize(
        shape: LayerShape,
        scale: Float,
        width: Int,
        height: Int,
    ): Mask?
}
