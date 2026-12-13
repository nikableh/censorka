package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The brush for new strokes, set in frame 4 and kept in Settings as the default brush. [width] is in image pixels,
 * or in screen dp while [fixedSizeOnScreen] is on.
 */
data class Brush(
    val width: Float = DEFAULT_WIDTH,
    val caps: EndCaps = EndCaps.Round,
    /** Keeps the brush the same size on screen, so zooming in gives a finer stroke. */
    val fixedSizeOnScreen: Boolean = false,
) {
    /**
     * The width a stroke drawn now gets, in image pixels. [viewScale] is how many dp one image pixel spans on screen,
     * so it only matters while [fixedSizeOnScreen] is on.
     */
    fun imageWidth(viewScale: Float): Float {
        if (!fixedSizeOnScreen || !viewScale.isFinite() || viewScale <= 0f) return width
        val scaled = width / viewScale
        return if (scaled.isFinite()) scaled.coerceAtLeast(MIN_LAYER_SIZE) else width
    }

    /** One key press wider or narrower: a tenth of the width, and at least 1. */
    fun stepped(larger: Boolean): Brush {
        val step = (width * STEP).roundToInt().coerceAtLeast(1)
        return copy(width = coerceWidth(width.roundToInt() + if (larger) step.toFloat() else -step.toFloat()))
    }

    companion object {
        private const val STEP = 0.1f
        const val DEFAULT_WIDTH: Float = 24f
        const val MIN_WIDTH: Float = MIN_LAYER_SIZE
        const val MAX_WIDTH: Float = 400f

        fun coerceWidth(width: Float): Float = if (width.isNaN()) DEFAULT_WIDTH else width.coerceIn(MIN_WIDTH, MAX_WIDTH)

        /**
         * The width slider of frames 4 and 35, from 0 to 1. It is logarithmic, so fine widths for text lines in a
         * screenshot get as much travel as wide ones for a photo.
         */
        fun sliderPosition(width: Float): Float = (ln(coerceWidth(width) / MIN_WIDTH) / ln(MAX_WIDTH / MIN_WIDTH))

        fun widthAt(position: Float): Float {
            val clamped = if (position.isNaN()) sliderPosition(DEFAULT_WIDTH) else position.coerceIn(0f, 1f)
            return coerceWidth(MIN_WIDTH * exp(clamped * ln(MAX_WIDTH / MIN_WIDTH)))
        }
    }
}
