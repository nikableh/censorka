package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The brush for new strokes, kept in Settings as last used. The eraser is one too, with a size of its own.
 * [sizePercent] is a share of the image's shorter side, so a stroke has the same width in the image at any zoom.
 */
data class Brush(
    val sizePercent: Float = DEFAULT_SIZE,
    val caps: EndCaps = EndCaps.Round,
) {
    /** The width a stroke drawn on an image of [imageSize] gets, in image pixels. */
    fun imageWidth(imageSize: ImageSize): Float {
        val width = imageSize.shorterSide * sizePercent / 100
        return if (width.isFinite()) width.coerceAtLeast(MIN_LAYER_SIZE) else MIN_LAYER_SIZE
    }

    /** This brush at the whole number of image pixels nearest to its width, which is what the size slider stops on. */
    fun inWholePixels(imageSize: ImageSize): Brush = withImageWidth(imageWidth(imageSize).roundToInt(), imageSize)

    /** This brush [pixels] wide on an image of [imageSize], or as near as the size limits allow. */
    fun withImageWidth(
        pixels: Int,
        imageSize: ImageSize,
    ): Brush = if (imageSize.shorterSide > 0) copy(sizePercent = coerceSize(pixels * 100f / imageSize.shorterSide)) else this

    /** One key press larger or smaller: a tenth of the size, and at least 1 percent. */
    fun stepped(larger: Boolean): Brush {
        val step = (sizePercent * STEP).roundToInt().coerceAtLeast(1)
        return copy(sizePercent = coerceSize(sizePercent.roundToInt() + if (larger) step.toFloat() else -step.toFloat()))
    }

    companion object {
        private const val STEP = 0.1f
        const val DEFAULT_SIZE: Float = 5f

        /** The size slider, in percent. */
        val sizeScale = LogScale(min = 1f, max = 50f)

        /** The whole pixel widths the size limits allow on an image of [imageSize]. */
        fun imageWidths(imageSize: ImageSize): IntRange {
            val least = ceil(imageSize.shorterSide * sizeScale.min / 100).toInt().coerceAtLeast(MIN_LAYER_SIZE.toInt())
            return least..(imageSize.shorterSide * sizeScale.max / 100).toInt().coerceAtLeast(least)
        }

        fun coerceSize(percent: Float): Float = if (percent.isNaN()) DEFAULT_SIZE else sizeScale.coerce(percent)
    }
}
