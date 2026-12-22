package moe.nikableh.censorka.domain.geometry

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The crop's sides are whole pixels of the oriented image, so an export never holds a part of a pixel the user cut away.
// The largest image side is far below 2^24, so a Float holds each side exactly.

internal fun wholeRect(
    left: Int,
    top: Int,
    width: Int,
    height: Int,
): Rect = Rect(left.toFloat(), top.toFloat(), (left + width).toFloat(), (top + height).toFloat())

/** The whole pixels inside this rect, or null when it holds none. */
internal fun Rect.pixelsInside(): Rect? {
    val left = ceil(left - WHOLE_SLACK).toInt()
    val top = ceil(top - WHOLE_SLACK).toInt()
    val right = floor(right + WHOLE_SLACK).toInt()
    val bottom = floor(bottom + WHOLE_SLACK).toInt()
    return if (right > left && bottom > top) wholeRect(left, top, right - left, bottom - top) else null
}

/** A size of whole pixels as near to [ratio] as it gets, with the longer side [longer]. The shorter one is half a pixel off at most. */
internal fun wholeSize(
    longer: Int,
    ratio: Float,
): Pair<Int, Int> {
    val shorter = nearestPixel(if (ratio >= 1f) longer.toDouble() / ratio else longer.toDouble() * ratio).coerceAtLeast(1)
    return if (ratio >= 1f) longer to shorter else shorter to longer
}

/** Whether this whole pixel rect already has [ratio], as near as [wholeSize] gets. */
internal fun Rect.hasRatio(ratio: Float): Boolean {
    val size = width.roundToInt() to height.roundToInt()
    return size == wholeSize(max(size.first, size.second), ratio)
}

/**
 * The largest rect of [ratio] in the middle of this whole pixel one. An odd pixel left over goes to the right and bottom,
 * or to the left and top where the flags say the axis runs against the source, so a turn or a flip keeps the same pixels.
 */
internal fun Rect.centredWithRatio(
    ratio: Float,
    againstX: Boolean,
    againstY: Boolean,
): Rect {
    if (hasRatio(ratio)) return this
    val within = width.roundToInt() to height.roundToInt()
    val (w, h) = largestOfRatio(within.first, within.second, ratio)
    val x = within.first - w
    val y = within.second - h
    return wholeRect(
        left.roundToInt() + (if (againstX) x + 1 else x) / 2,
        top.roundToInt() + (if (againstY) y + 1 else y) / 2,
        w,
        h,
    )
}

/** The largest whole pixel size of [ratio] within [width] by [height]. */
internal fun largestOfRatio(
    width: Int,
    height: Int,
    ratio: Float,
): Pair<Int, Int> {
    val longest =
        if (ratio >=
            1f
        ) {
            min(width, nearestPixel(height.toDouble() * ratio))
        } else {
            min(height, nearestPixel(width.toDouble() / ratio))
        }
    // Rounding the longer side up can round the shorter one past the space
    var longer = longest.coerceAtLeast(1)
    var size = wholeSize(longer, ratio)
    while (longer > 1 && (size.first > width || size.second > height)) size = wholeSize(--longer, ratio)
    return min(size.first, width) to min(size.second, height)
}

/**
 * Where [size] pixels start so that they lie about [middle]. The middle of an odd size is half a pixel off that of an even
 * one, and going to one and back returns to the same pixel, so resizing about the middle never walks.
 */
internal fun startAbout(
    middle: Double,
    size: Int,
): Int = floor(middle + WHOLE_SLACK).toInt() - size / 2

/** Half a pixel goes up whichever way the ratio lies, where 4:3 and 3:4 as floats would round it apart. */
internal fun nearestPixel(size: Double): Int = floor(size + 0.5 + TIE_SLACK).toInt()

private const val TIE_SLACK = 1e-3

/** Pixels. Float noise in a side that is whole already. */
private const val WHOLE_SLACK = 1e-4f
