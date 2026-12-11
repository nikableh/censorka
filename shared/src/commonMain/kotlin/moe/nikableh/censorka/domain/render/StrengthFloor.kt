package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.math.max
import kotlin.math.min

/**
 * The weakest blur and pixelate any slider position can give, from docs/architecture.md "Blur and pixelate strength
 * floor". Every size here is in image pixels. A preview at a smaller scale multiplies the result by its scale, so the
 * preview and the export cover the same share of the image.
 */
object StrengthFloor {
    /** A region larger than this on its shorter side is not forced into a larger blur or block. */
    const val REGION_REFERENCE_CAP: Float = 64f
    const val MIN_PIXELATE_BLOCK: Float = 8f
    const val MIN_BLUR_SIGMA: Float = 6f

    /** The slider's right end, as a multiple of the floor. */
    const val MAX_MULTIPLIER: Float = 4f

    /** A stroke's width, or the shorter side of a region's bounding box capped at [REGION_REFERENCE_CAP]. */
    fun referenceSize(shape: LayerShape): Float =
        when (shape) {
            is LayerShape.Stroke -> {
                shape.width
            }

            is LayerShape.Region -> {
                val bounds = shape.bounds() ?: return 0f
                min(min(bounds.width, bounds.height), REGION_REFERENCE_CAP)
            }
        }

    fun pixelateFloor(shape: LayerShape): Float = max(referenceSize(shape), MIN_PIXELATE_BLOCK)

    fun blurFloor(shape: LayerShape): Float = max(referenceSize(shape) / 2f, MIN_BLUR_SIGMA)

    /** 1 at slider position 0, [MAX_MULTIPLIER] at 1, linear between. */
    fun multiplier(strength: Float): Float = 1f + (MAX_MULTIPLIER - 1f) * Strength.coerce(strength)

    /** The pixelate block side in image pixels. */
    fun pixelateBlock(
        shape: LayerShape,
        strength: Float,
    ): Float = pixelateFloor(shape) * multiplier(strength)

    /** The blur's Gaussian sigma in image pixels. */
    fun blurSigma(
        shape: LayerShape,
        strength: Float,
    ): Float = blurFloor(shape) * multiplier(strength)
}
