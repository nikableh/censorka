package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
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

    /** This brush [pixels] wide on an image of [imageSize], or as near as the size limits allow. */
    fun withImageWidth(
        pixels: Int,
        imageSize: ImageSize,
    ): Brush = if (imageSize.shorterSide > 0) copy(sizePercent = coerceSize(pixels * 100f / imageSize.shorterSide)) else this

    /** One key press larger or smaller on an image of [imageSize]: a tenth of the width, and at least one pixel. */
    fun stepped(
        larger: Boolean,
        imageSize: ImageSize,
    ): Brush {
        val width = imageWidth(imageSize).roundToInt()
        val step = (width * STEP).roundToInt().coerceAtLeast(1)
        return withImageWidth((if (larger) width + step else width - step).coerceIn(imageWidths(imageSize)), imageSize)
    }

    companion object {
        private const val STEP = 0.1f
        const val DEFAULT_SIZE: Float = 5f
        const val MAX_SIZE: Float = 50f

        /** The whole pixel widths a brush can have on an image of [imageSize]. */
        fun imageWidths(imageSize: ImageSize): IntRange {
            val least = MIN_LAYER_SIZE.toInt()
            return least..(imageSize.shorterSide * MAX_SIZE / 100).toInt().coerceAtLeast(least)
        }

        /** The size slider on an image of [imageSize], in image pixels. */
        fun widthScale(imageSize: ImageSize): LogScale = imageWidths(imageSize).let { LogScale(it.first.toFloat(), it.last.toFloat()) }

        /** The least size is one pixel, which is another percent in each image, so [imageWidth] keeps to that one. */
        fun coerceSize(percent: Float): Float = if (percent.isNaN()) DEFAULT_SIZE else percent.coerceIn(0f, MAX_SIZE)
    }
}
