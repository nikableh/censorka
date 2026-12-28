package moe.nikableh.censorka.domain.export

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.geometry.nearestPixel
import moe.nikableh.censorka.domain.geometry.side
import moe.nikableh.censorka.domain.geometry.sizeOfRatio
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The size of the copy as the user typed it last. A later crop changes the image it applies to, so the pixels are worked
 * out by [sizeFor] each time and never kept.
 */
sealed interface Resize {
    data class Percent(
        val percent: Int,
    ) : Resize

    /** One side in pixels. The other one follows the image's ratio. */
    data class Side(
        val side: SizeSide,
        val pixels: Int,
    ) : Resize

    /** Both sides, which may stretch the image. */
    data class Exact(
        val size: ImageSize,
    ) : Resize
}

/** The size of a copy of [image] in [format], inside [ResizeLimits]. Null keeps the image's own. */
fun Resize?.sizeFor(
    image: ImageSize,
    format: ExportFormat,
): ImageSize {
    if (this == null) return image
    val limits = ResizeLimits(image, format)
    return when (this) {
        is Resize.Percent -> limits.scaled(percent)
        is Resize.Side -> sizeOfRatio(side, pixels.coerceIn(limits.range(side)), image.ratio)
        is Resize.Exact -> limits.held(size)
    }
}

/** How far [image] may be resized in [format]. The image's own size always passes, however large it is. */
class ResizeLimits(
    val image: ImageSize,
    format: ExportFormat,
) {
    private val most = SizeSide.entries.associateWith { maxOf(image.side(it), minOf(image.side(it) * MAX_TIMES, format.longestSide)) }
    private val mostPixels = maxOf(MAX_PIXELS, image.pixels)

    /** The largest scale with the ratio kept, 1 at least. */
    private val largest: Double =
        SizeSide.entries.minOf { most.getValue(it).toDouble() / image.side(it) }.let { min(it, sqrt(mostPixels.toDouble() / image.pixels)) }

    val percents: IntRange = 1..floor(largest * PERCENT).toInt()

    /** What [side] takes while the other one follows it. */
    fun range(side: SizeSide): IntRange = 1..floor(image.side(side) * largest).toInt().coerceAtLeast(1)

    /** What [side] takes beside [other] on the other one. */
    fun range(
        side: SizeSide,
        other: Int,
    ): IntRange = 1..minOf(most.getValue(side).toLong(), mostPixels / other.coerceIn(1, most.getValue(side.other))).toInt().coerceAtLeast(1)

    /** The size at [percent], or at the nearest one of [percents]. */
    fun scaled(percent: Int): ImageSize {
        val size = image.scaledBy(percent.coerceIn(percents) / PERCENT)
        // Rounded up, a side can end one pixel past its range
        return ImageSize(min(size.width, range(SizeSide.Width).last), min(size.height, range(SizeSide.Height).last))
    }

    /** [size] itself, or the nearest one of its shape that fits. */
    fun held(size: ImageSize): ImageSize {
        val width = size.width.coerceIn(1, most.getValue(SizeSide.Width))
        val height = size.height.coerceIn(1, most.getValue(SizeSide.Height))
        val over = mostPixels.toDouble() / ImageSize(width, height).pixels
        if (over >= 1) return ImageSize(width, height)
        return ImageSize(floorOf(width * sqrt(over)), floorOf(height * sqrt(over)))
    }

    companion object {
        /** Past this an enlarged copy no longer fits in the memory of many phones. */
        const val MAX_PIXELS: Long = 50_000_000
        const val MAX_TIMES: Int = 4
        private const val PERCENT = 100.0
    }
}

/** What Limit file size takes, in kilobytes of 1000 bytes, as file sizes are shown. */
object FileLimit {
    const val MIN_KILOBYTES: Int = 1
    const val MAX_KILOBYTES: Int = 99_999

    /** What the field holds until the user types another number. */
    const val DEFAULT_KILOBYTES: Int = 500

    fun coerce(kilobytes: Int): Int = kilobytes.coerceIn(MIN_KILOBYTES, MAX_KILOBYTES)

    fun bytes(kilobytes: Int): Long = kilobytes * 1000L
}

/** Width over height. */
val ImageSize.ratio: Float get() = width.toFloat() / height

val ImageSize.pixels: Long get() = width.toLong() * height

fun ImageSize.scaledBy(scale: Double): ImageSize =
    ImageSize(nearestPixel(width * scale).coerceAtLeast(1), nearestPixel(height * scale).coerceAtLeast(1))

/** How large this copy of [image] is, or null when it is stretched, which no one number says. */
fun ImageSize.percentOf(image: ImageSize): Int? {
    // Each side may be half a pixel off, since both were rounded
    val stretched = abs(width.toLong() * image.height - height.toLong() * image.width) * 2 > image.width.toLong() + image.height
    if (stretched) return null
    val longer = if (image.width > image.height) SizeSide.Width else SizeSide.Height
    return (side(longer) * 100.0 / image.side(longer)).roundToInt().coerceAtLeast(1)
}

private fun floorOf(value: Double): Int = floor(value).toInt().coerceAtLeast(1)
