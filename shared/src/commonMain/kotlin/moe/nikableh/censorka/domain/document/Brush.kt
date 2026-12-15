package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
import kotlin.math.roundToInt

/**
 * The brush for new strokes, set in frame 4 and kept in Settings as the default brush. [sizePercent] is a share of
 * the screen's shorter side, so the brush looks the same on every image and zooming in gives a finer stroke.
 */
data class Brush(
    val sizePercent: Float = DEFAULT_SIZE,
    val caps: EndCaps = EndCaps.Round,
) {
    /**
     * The width a stroke drawn now gets, in image pixels. [viewScale] is how many dp one image pixel spans on screen,
     * and [screenShortSide] is the screen's shorter side in dp.
     */
    fun imageWidth(
        viewScale: Float,
        screenShortSide: Float,
    ): Float {
        val width = screenShortSide * sizePercent / 100 / viewScale
        return if (width.isFinite()) width.coerceAtLeast(MIN_LAYER_SIZE) else MIN_LAYER_SIZE
    }

    /** One key press larger or smaller: a tenth of the size, and at least 1 percent. */
    fun stepped(larger: Boolean): Brush {
        val step = (sizePercent * STEP).roundToInt().coerceAtLeast(1)
        return copy(sizePercent = coerceSize(sizePercent.roundToInt() + if (larger) step.toFloat() else -step.toFloat()))
    }

    companion object {
        private const val STEP = 0.1f
        const val DEFAULT_SIZE: Float = 5f

        /** The size slider of frame 4, in percent. */
        val sizeScale = LogScale(min = 1f, max = 50f)

        fun coerceSize(percent: Float): Float = if (percent.isNaN()) DEFAULT_SIZE else sizeScale.coerce(percent)
    }
}
