package moe.nikableh.censorka.domain.render

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The four redaction styles as pixel operations. Each works only inside a mask, blends by coverage times [opacity]
 * and samples only pixels the mask covers, so nothing outside a layer leaks into it. Blur and pixelate also take
 * opacities, laid out like the mask's coverage, which replace [opacity] pixel by pixel where a group's members differ.
 */

/** Paints opaque [rgb] (0xRRGGBB) over the mask. */
fun fillSolid(
    pixels: Pixels,
    mask: Mask,
    rgb: Int,
    opacity: Float = 1f,
) {
    val colour = OPAQUE or (rgb and RGB)
    forEachCovered(pixels, mask) { index, _, coverage ->
        pixels.argb[index] = blend(pixels.argb[index], colour, coverage * opacity / 255f)
    }
}

/**
 * The per channel median of the pixels the mask covers more than half, or of every covered pixel when none is covered
 * that much. Null when the mask covers nothing.
 */
fun medianColour(
    pixels: Pixels,
    mask: Mask,
): Int? = MedianAccumulator().apply { add(pixels, mask) }.median()

/**
 * [medianColour] over several pieces of one layer, such as tiles read one at a time from a large image. Both
 * thresholds count at once, so the pieces are read once.
 */
class MedianAccumulator {
    private val halfCovered = Array(CHANNELS) { IntArray(LEVELS) }
    private val anyCovered = Array(CHANNELS) { IntArray(LEVELS) }
    private var halfCount = 0
    private var anyCount = 0

    fun add(
        pixels: Pixels,
        mask: Mask,
    ) {
        forEachCovered(pixels, mask) { index, _, coverage ->
            val pixel = pixels.argb[index]
            if (coverage >= HALF_COVERED) {
                for (channel in 0 until CHANNELS) halfCovered[channel][pixel.channel(channel)]++
                halfCount++
            }
            for (channel in 0 until CHANNELS) anyCovered[channel][pixel.channel(channel)]++
            anyCount++
        }
    }

    fun median(): Int? =
        when {
            halfCount > 0 -> median(halfCovered, halfCount)
            anyCount > 0 -> median(anyCovered, anyCount)
            else -> null
        }

    private fun median(
        histograms: Array<IntArray>,
        count: Int,
    ): Int {
        var result = 0
        for (channel in 0 until CHANNELS) {
            val middle = (count + 1) / 2
            var seen = 0
            var level = 0
            while (level < LEVELS) {
                seen += histograms[channel][level]
                if (seen >= middle) break
                level++
            }
            result = result or (level shl (channel * BITS))
        }
        return result
    }
}

/**
 * Averages covered pixels in square blocks of [block] pixels and paints each block its average. The grid starts at
 * ([originX], [originY]), the image's origin, so blocks line up across layers and stay put when another layer moves.
 * A block at the edge of what the mask covers that is half a block wide or less joins the one next to it, so an edge
 * never shows a thin strip of nearly unchanged pixels. [block] may be fractional, which keeps a downsampled preview
 * on the same grid as the full image.
 */
fun pixelate(
    pixels: Pixels,
    mask: Mask,
    block: Float,
    originX: Float,
    originY: Float,
    opacity: Float = 1f,
    opacities: ByteArray? = null,
) {
    val size = max(block, 1f)
    var left = Int.MAX_VALUE
    var top = Int.MAX_VALUE
    var right = Int.MIN_VALUE
    var bottom = Int.MIN_VALUE
    forEachCovered(pixels, mask) { index, _, _ ->
        val x = index % pixels.width
        val y = index / pixels.width
        left = min(left, x)
        right = max(right, x + 1)
        top = min(top, y)
        bottom = max(bottom, y + 1)
    }
    if (left >= right) return
    val columns = GridAxis(left, right, originX, size)
    val rows = GridAxis(top, bottom, originY, size)
    val sums = LongArray(columns.count * rows.count * CHANNELS)
    val counts = IntArray(columns.count * rows.count)
    val cellOf = { index: Int -> rows.of(index / pixels.width) * columns.count + columns.of(index % pixels.width) }
    forEachCovered(pixels, mask) { index, _, _ ->
        val target = cellOf(index)
        val pixel = pixels.argb[index]
        for (channel in 0 until CHANNELS) sums[target * CHANNELS + channel] += pixel.channel(channel).toLong()
        counts[target]++
    }
    forEachCovered(pixels, mask) { index, maskIndex, coverage ->
        val target = cellOf(index)
        val count = counts[target]
        var average = 0
        for (channel in 0 until CHANNELS) {
            val level = ((sums[target * CHANNELS + channel] + count / 2) / count).toInt()
            average = average or (level shl (channel * BITS))
        }
        pixels.argb[index] = blend(pixels.argb[index], average, amount(coverage, maskIndex, opacity, opacities))
    }
}

/**
 * The cells of a block grid of [size] from [origin] along one axis, over pixels [start] until [end]. A first or last
 * cell half a block wide or less counts as part of its neighbour.
 */
private class GridAxis(
    start: Int,
    end: Int,
    private val origin: Float,
    private val size: Float,
) {
    private val first: Int
    private val last: Int

    init {
        var low = cell(start, origin, size)
        var high = cell(end - 1, origin, size)
        var firstWidth = 0
        while (start + firstWidth < end && cell(start + firstWidth, origin, size) == low) firstWidth++
        if (high > low && firstWidth * 2 <= size) low++
        var lastWidth = 0
        while (end - 1 - lastWidth >= start && cell(end - 1 - lastWidth, origin, size) == high) lastWidth++
        if (high > low && lastWidth * 2 <= size) high--
        first = low
        last = high
    }

    val count: Int get() = last - first + 1

    fun of(position: Int): Int = cell(position, origin, size).coerceIn(first, last) - first
}

/**
 * The pixels [pixelate] with a grid of [block] from ([originX], [originY]) reads to paint [area] of an image [width] by
 * [height] wholly covered: [area] grown to whole blocks. Pixelating only those gives [area] as the whole image would.
 */
fun pixelateSource(
    area: PixelRect,
    block: Float,
    originX: Float,
    originY: Float,
    width: Int,
    height: Int,
): PixelRect {
    val size = max(block, 1f)

    fun grow(
        start: Int,
        end: Int,
        origin: Float,
        limit: Int,
    ): Pair<Int, Int> {
        var from = start
        while (from > 0 && cell(from - 1, origin, size) == cell(start, origin, size)) from--
        var to = end
        while (to < limit && cell(to, origin, size) == cell(end - 1, origin, size)) to++
        return from to to
    }
    val clipped = area.intersect(PixelRect(0, 0, width, height))
    if (clipped.isEmpty) return clipped
    val (left, right) = grow(clipped.left, clipped.right, originX, width)
    val (top, bottom) = grow(clipped.top, clipped.bottom, originY, height)
    return PixelRect(left, top, right - left, bottom - top)
}

/**
 * The pixels [blur] of [sigma] reads to set [area] of an image [width] by [height] wholly covered: [area] grown by the
 * blur's reach. Blurring only those gives [area] as the whole image would, give or take one level from rounding.
 */
fun blurSource(
    area: PixelRect,
    sigma: Float,
    width: Int,
    height: Int,
): PixelRect {
    val reach = if (sigma < EXACT_GAUSS_BELOW) gaussKernel(sigma).size / 2 else boxesForGauss(sigma).sumOf { it / 2 }
    return PixelRect(area.left - reach, area.top - reach, area.width + reach * 2, area.height + reach * 2)
        .intersect(PixelRect(0, 0, width, height))
}

/**
 * A Gaussian blur of [sigma] pixels that samples only covered pixels: the blur of the masked image divided by the
 * blur of the mask. Three box passes each way stand in for the Gaussian, so the cost does not grow with [sigma]. A
 * small [sigma] takes an exact kernel, since a preview scales sigma down and boxes would show it blurrier than the
 * export. Results are rounded to 8 bits per channel.
 */
fun blur(
    pixels: Pixels,
    mask: Mask,
    sigma: Float,
    opacity: Float = 1f,
    opacities: ByteArray? = null,
) {
    val area = mask.clippedTo(pixels) ?: return
    val width = area.right - area.left
    val height = area.bottom - area.top
    val kernel = if (sigma < EXACT_GAUSS_BELOW) gaussKernel(sigma) else null
    val boxes = boxesForGauss(sigma)
    val smooth = { data: FloatArray ->
        if (kernel != null) blurKernel(data, width, height, kernel) else blurBoxes(data, width, height, boxes)
    }
    val weight = FloatArray(width * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (mask.at(area.left + x, area.top + y) > 0) weight[y * width + x] = 1f
        }
    }
    smooth(weight)
    val values = FloatArray(width * height)
    for (channel in 0 until CHANNELS) {
        for (y in 0 until height) {
            for (x in 0 until width) {
                val covered = mask.at(area.left + x, area.top + y) > 0
                values[y * width + x] = if (covered) pixels[area.left + x, area.top + y].channel(channel).toFloat() else 0f
            }
        }
        smooth(values)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val maskIndex = (area.top + y - mask.top) * mask.width + area.left + x - mask.left
                val coverage = mask.coverage[maskIndex].toInt() and 0xFF
                val total = weight[y * width + x]
                if (coverage == 0 || total <= 0f) continue
                val index = (area.top + y) * pixels.width + area.left + x
                val source = pixels.argb[index].channel(channel)
                val blurred = (values[y * width + x] / total).roundToInt().coerceIn(0, LEVELS - 1)
                val level =
                    (source + (blurred - source) * amount(coverage, maskIndex, opacity, opacities)).roundToInt().coerceIn(
                        0,
                        LEVELS - 1,
                    )
                pixels.argb[index] = pixels.argb[index].withChannel(channel, level)
            }
        }
    }
}

/** Odd box widths whose three passes approximate a Gaussian of [sigma], after Kovesi's "Fast almost-Gaussian filtering". */
internal fun boxesForGauss(sigma: Float): IntArray {
    if (sigma <= 0f) return intArrayOf(1, 1, 1)
    val passes = BOX_PASSES
    val variance = 12.0 * sigma * sigma
    var lower = floor(sqrt(variance / passes + 1)).toInt()
    if (lower % 2 == 0) lower--
    lower = max(lower, 1)
    val upper = lower + 2
    val lowerCount = ((variance - passes * lower * lower - 4.0 * passes * lower - 3.0 * passes) / (-4.0 * lower - 4.0)).roundToInt()
    val boxes = IntArray(passes) { if (it < lowerCount) lower else upper }
    // Rounding can leave the passes a little short of the asked variance, which would blur less than asked
    var index = 0
    while (boxes.sumOf { (it * it - 1) / 12.0 } < sigma.toDouble() * sigma && index < passes) boxes[index++] = upper
    return boxes
}

private fun blurBoxes(
    data: FloatArray,
    width: Int,
    height: Int,
    boxes: IntArray,
) {
    val line = FloatArray(max(width, height))
    for (box in boxes) {
        val radius = box / 2
        for (y in 0 until height) boxLine(data, y * width, 1, width, radius, line)
        for (x in 0 until width) boxLine(data, x, width, height, radius, line)
    }
}

/** A sampled, normalised Gaussian of [sigma] reaching 3 sigma each way. */
internal fun gaussKernel(sigma: Float): FloatArray {
    if (sigma <= 0f) return floatArrayOf(1f)
    val radius = ceil(GAUSS_REACH * sigma).toInt()
    val weights = FloatArray(2 * radius + 1) { exp(-((it - radius) * (it - radius)) / (2.0 * sigma * sigma)).toFloat() }
    val total = weights.sum()
    return FloatArray(weights.size) { weights[it] / total }
}

private fun blurKernel(
    data: FloatArray,
    width: Int,
    height: Int,
    kernel: FloatArray,
) {
    val line = FloatArray(max(width, height))
    for (y in 0 until height) kernelLine(data, y * width, 1, width, kernel, line)
    for (x in 0 until width) kernelLine(data, x, width, height, kernel, line)
}

/** One row or column through [kernel]. Outside the area counts as zero, as in [boxLine]. */
private fun kernelLine(
    data: FloatArray,
    start: Int,
    step: Int,
    length: Int,
    kernel: FloatArray,
    line: FloatArray,
) {
    for (i in 0 until length) line[i] = data[start + i * step]
    val radius = kernel.size / 2
    for (i in 0 until length) {
        var sum = 0f
        for (k in max(0, radius - i) until min(kernel.size, length - i + radius)) sum += kernel[k] * line[i + k - radius]
        data[start + i * step] = sum
    }
}

/** A running sum box filter over one row or column. Outside the area counts as zero, which matches an uncovered pixel. */
private fun boxLine(
    data: FloatArray,
    start: Int,
    step: Int,
    length: Int,
    radius: Int,
    line: FloatArray,
) {
    for (i in 0 until length) line[i] = data[start + i * step]
    val scale = 1.0 / (2 * radius + 1)
    var sum = 0.0
    for (i in 0..min(radius, length - 1)) sum += line[i]
    for (i in 0 until length) {
        data[start + i * step] = (sum * scale).toFloat()
        val entering = i + radius + 1
        val leaving = i - radius
        if (entering < length) sum += line[entering]
        if (leaving >= 0) sum -= line[leaving]
    }
}

private class Area(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

private fun Mask.clippedTo(pixels: Pixels): Area? {
    val area = Area(max(left, 0), max(top, 0), min(left + width, pixels.width), min(top + height, pixels.height))
    return if (area.left < area.right && area.top < area.bottom) area else null
}

/** Calls [action] with the index in [pixels], the index in [mask] and the coverage of each covered pixel. */
private inline fun forEachCovered(
    pixels: Pixels,
    mask: Mask,
    action: (index: Int, maskIndex: Int, coverage: Int) -> Unit,
) {
    val area = mask.clippedTo(pixels) ?: return
    for (y in area.top until area.bottom) {
        for (x in area.left until area.right) {
            val maskIndex = (y - mask.top) * mask.width + x - mask.left
            val coverage = mask.coverage[maskIndex].toInt() and 0xFF
            if (coverage > 0) action(y * pixels.width + x, maskIndex, coverage)
        }
    }
}

/** How much of the effect a pixel takes, from 0 to 1. */
private fun amount(
    coverage: Int,
    maskIndex: Int,
    opacity: Float,
    opacities: ByteArray?,
): Float = coverage / 255f * if (opacities == null) opacity else (opacities[maskIndex].toInt() and 0xFF) / 255f

/** The cell index of pixel [position] in a grid from [origin], measured at the pixel's centre. */
private fun cell(
    position: Int,
    origin: Float,
    size: Float,
): Int = floor((position + 0.5f - origin) / size).toInt()

private fun blend(
    under: Int,
    over: Int,
    amount: Float,
): Int {
    if (amount >= 1f) return over
    var result = 0
    for (channel in 0 until CHANNELS) {
        val a = under.channel(channel)
        val b = over.channel(channel)
        result = result or ((a + (b - a) * amount).roundToInt().coerceIn(0, LEVELS - 1) shl (channel * BITS))
    }
    return result
}

/** Channel 0 is blue and 3 is alpha, in 0xAARRGGBB. */
private fun Int.channel(channel: Int): Int = (this ushr (channel * BITS)) and 0xFF

private fun Int.withChannel(
    channel: Int,
    level: Int,
): Int = (this and (0xFF shl (channel * BITS)).inv()) or (level shl (channel * BITS))

private const val CHANNELS = 4
private const val BITS = 8
private const val LEVELS = 256
private const val HALF_COVERED = 128
private const val BOX_PASSES = 3

/**
 * Below this sigma whole pixel boxes overshoot the variance by more than 1.2 times, up to 2.7 times at 0.5 px, so an
 * exact kernel blurs instead. Its radius stays at 11 pixels, so the cost stays small.
 */
internal const val EXACT_GAUSS_BELOW = 3.5f
private const val GAUSS_REACH = 3f
private const val OPAQUE = -0x1000000
private const val RGB = 0xFFFFFF
