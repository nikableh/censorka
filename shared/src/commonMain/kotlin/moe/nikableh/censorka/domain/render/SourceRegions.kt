package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.geometry.ImageSize

/** A rectangle of whole pixels from ([left], [top]), [width] by [height]. */
data class PixelRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
    val isEmpty: Boolean get() = width <= 0 || height <= 0
    val area: Long get() = width.toLong() * height
    val size: ImageSize get() = ImageSize(width, height)

    fun contains(other: PixelRect): Boolean = other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    fun intersect(other: PixelRect): PixelRect {
        val l = maxOf(left, other.left)
        val t = maxOf(top, other.top)
        val r = minOf(right, other.right)
        val b = minOf(bottom, other.bottom)
        return PixelRect(l, t, maxOf(0, r - l), maxOf(0, b - t))
    }

    fun union(other: PixelRect): PixelRect {
        if (isEmpty) return other
        if (other.isEmpty) return this
        val l = minOf(left, other.left)
        val t = minOf(top, other.top)
        return PixelRect(l, t, maxOf(right, other.right) - l, maxOf(bottom, other.bottom) - t)
    }

    companion object {
        fun of(size: ImageSize): PixelRect = PixelRect(0, 0, size.width, size.height)
    }
}

/**
 * Full resolution reads of one image's source pixels, in the source frame: EXIF orientation applied, as
 * `Document.photoSize` measures it, and flat when the document has corners. The editor and export open one per image and close it when done.
 */
interface SourceRegionReader : AutoCloseable {
    /** The source size, orientation applied. */
    val imageSize: ImageSize

    /**
     * The pixels of [rect], which lies inside [imageSize]. [sampleSize] of 2 or more asks for every so many pixels
     * each way, for reads too large to hold at full size. The result may come back smaller than asked when the
     * reader itself cannot hold the full image, so callers scale by the size they got, see [ImageSize.scaleTo].
     * Throws [okio.IOException] when the region does not decode, and [kotlinx.coroutines.CancellationException] once
     * the reader is closed. [close] may come while a read runs, and the memory goes once that read ends.
     */
    suspend fun read(
        rect: PixelRect,
        sampleSize: Int = 1,
    ): Pixels
}

/** Opens a [SourceRegionReader] on an image file. */
fun interface SourceRegionReaders {
    /**
     * [imageSize] is the photo's size the document was measured in. A reader whose own reading of the orientation
     * disagrees falls back to a decoder that agrees, or the open fails. Null when the file does not decode.
     */
    suspend fun open(
        path: String,
        imageSize: ImageSize,
    ): SourceRegionReader?
}

/**
 * The eight EXIF orientations. Each says how the stored pixels turn into the source frame, so a reader that decodes
 * the stored grid, as a region decoder does, maps rectangles in and pixels out through here.
 */
enum class ExifOrientation(
    val exifValue: Int,
) {
    Normal(1),
    FlipHorizontal(2),
    Rotate180(3),
    FlipVertical(4),
    Transpose(5),
    Rotate90(6),
    Transverse(7),
    Rotate270(8),
    ;

    /** Whether the source frame swaps the stored width and height. */
    val swapsSides: Boolean get() = this == Transpose || this == Rotate90 || this == Transverse || this == Rotate270

    fun orientedSize(stored: ImageSize): ImageSize = if (swapsSides) ImageSize(stored.height, stored.width) else stored

    /** The stored rectangle that holds [oriented], a rectangle in the source frame of an image stored as [stored]. */
    fun storedRect(
        oriented: PixelRect,
        stored: ImageSize,
    ): PixelRect {
        if (oriented.isEmpty) return PixelRect(0, 0, 0, 0)
        val (x0, y0) = storedPixel(oriented.left, oriented.top, stored.width, stored.height)
        val (x1, y1) = storedPixel(oriented.right - 1, oriented.bottom - 1, stored.width, stored.height)
        return PixelRect(minOf(x0, x1), minOf(y0, y1), kotlin.math.abs(x1 - x0) + 1, kotlin.math.abs(y1 - y0) + 1)
    }

    /** Turns [stored], a decoded stored region, into the same region in the source frame. */
    fun toOriented(stored: Pixels): Pixels {
        if (this == Normal) return stored
        val width = if (swapsSides) stored.height else stored.width
        val height = if (swapsSides) stored.width else stored.height
        val out = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val (sx, sy) = storedPixel(x, y, stored.width, stored.height)
                out[y * width + x] = stored.argb[sy * stored.width + sx]
            }
        }
        return Pixels(width, height, out)
    }

    /** The stored pixel shown at ([x], [y]) in the source frame of an image stored [storedWidth] by [storedHeight]. */
    private fun storedPixel(
        x: Int,
        y: Int,
        storedWidth: Int,
        storedHeight: Int,
    ): Pair<Int, Int> =
        when (this) {
            Normal -> x to y
            FlipHorizontal -> storedWidth - 1 - x to y
            Rotate180 -> storedWidth - 1 - x to storedHeight - 1 - y
            FlipVertical -> x to storedHeight - 1 - y
            Transpose -> y to x
            Rotate90 -> y to storedHeight - 1 - x
            Transverse -> storedWidth - 1 - y to storedHeight - 1 - x
            Rotate270 -> storedWidth - 1 - y to x
        }

    companion object {
        /** Unknown or missing values read as [Normal], as viewers treat them. */
        fun fromExif(value: Int): ExifOrientation = entries.firstOrNull { it.exifValue == value } ?: Normal
    }
}

/** A reader over pixels already in memory, in the source frame. */
class InMemorySourceRegionReader(
    private val pixels: Pixels,
) : SourceRegionReader {
    override val imageSize: ImageSize = ImageSize(pixels.width, pixels.height)

    override suspend fun read(
        rect: PixelRect,
        sampleSize: Int,
    ): Pixels {
        val step = sampleSize.coerceAtLeast(1)
        val width = (rect.width + step - 1) / step
        val height = (rect.height + step - 1) / step
        return Pixels(width, height, IntArray(width * height) { i -> pixels[rect.left + i % width * step, rect.top + i / width * step] })
    }

    override fun close() = Unit
}
