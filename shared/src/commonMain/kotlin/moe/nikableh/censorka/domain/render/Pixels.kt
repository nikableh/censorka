package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.LayerShape
import kotlin.math.floor
import kotlin.math.roundToInt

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

/** The colour at a point between pixel centres, from the four round it. A pixel counts by its alpha, as it is drawn. */
internal fun Pixels.between(
    x: Double,
    y: Double,
): Int {
    val left = floor(x).toInt()
    val top = floor(y).toInt()
    val x0 = left.coerceIn(0, width - 1)
    val x1 = (left + 1).coerceIn(0, width - 1)
    val y0 = top.coerceIn(0, height - 1)
    val y1 = (top + 1).coerceIn(0, height - 1)
    val u = x - left
    val v = y - top
    val a = this[x0, y0]
    val b = this[x1, y0]
    val c = this[x0, y1]
    val d = this[x1, y1]
    if (a == b && a == c && a == d) return a
    val wa = (1 - u) * (1 - v) * (a ushr 24)
    val wb = u * (1 - v) * (b ushr 24)
    val wc = (1 - u) * v * (c ushr 24)
    val wd = u * v * (d ushr 24)
    val alpha = wa + wb + wc + wd
    if (alpha <= 0.0) return 0

    fun channel(shift: Int): Int {
        val sum = wa * (a shr shift and 0xFF) + wb * (b shr shift and 0xFF) + wc * (c shr shift and 0xFF) + wd * (d shr shift and 0xFF)
        return (sum / alpha).roundToInt().coerceIn(0, 255) shl shift
    }
    return (alpha.roundToInt().coerceIn(0, 255) shl 24) or channel(16) or channel(8) or channel(0)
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
