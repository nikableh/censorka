package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Blur and pixelate strength in image pixels, from docs/architecture.md "Blur and pixelate strength". The slider runs
 * from barely softened at 0 to nothing left at 1, measured against a reference size R. A preview at a smaller scale
 * multiplies the result by its scale, so the preview and the export cover the same share of the image.
 */
object RedactionStrength {
    /** Blur sigma at slider position 0, as a share of R. Position 1 is R itself. */
    const val BLUR_START: Float = 1f / 50f

    /** Pixelate block at slider position 0, as a share of R. Position 1 is R itself. */
    const val PIXELATE_START: Float = 1f / 16f

    const val MIN_BLUR_SIGMA: Float = 0.5f
    const val MIN_PIXELATE_BLOCK: Float = 2f

    /** A stroke's widest path, or the shorter side of a region's bounding box. */
    fun referenceSize(shape: LayerShape): Float =
        when (shape) {
            is LayerShape.Stroke -> {
                shape.widest
            }

            is LayerShape.Region, is LayerShape.Framed -> {
                val bounds = shape.bounds() ?: return 0f
                min(bounds.width, bounds.height)
            }
        }

    /** The blur's Gaussian sigma in image pixels. */
    fun blurSigma(
        shape: LayerShape,
        strength: Float,
    ): Float = max(along(referenceSize(shape), BLUR_START, strength), MIN_BLUR_SIGMA)

    /** The pixelate block side in image pixels. */
    fun pixelateBlock(
        shape: LayerShape,
        strength: Float,
    ): Float = max(along(referenceSize(shape), PIXELATE_START, strength), MIN_PIXELATE_BLOCK)

    // Geometric, so each step of the slider changes the look by the same ratio
    private fun along(
        reference: Float,
        start: Float,
        strength: Float,
    ): Float = reference * start * (1f / start).pow(Strength.coerce(strength))
}
