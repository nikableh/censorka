package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.LayerShape

/** An image as non-premultiplied 0xAARRGGBB, row by row from the top left. */
class Pixels(
    val width: Int,
    val height: Int,
    val argb: IntArray = IntArray(width * height),
) {
    init {
        require(width >= 0 && height >= 0 && argb.size == width * height) { "Expected ${width}x$height pixels, got ${argb.size}" }
    }

    operator fun get(
        x: Int,
        y: Int,
    ): Int = argb[y * width + x]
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
