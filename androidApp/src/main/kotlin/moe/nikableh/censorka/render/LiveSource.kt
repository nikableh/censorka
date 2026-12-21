package moe.nikableh.censorka.render

import android.graphics.Bitmap
import androidx.core.graphics.scale
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.ScaledSource
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The decoded preview [base] shrunk to [scale] of its size, about what the screen shows, for live renders. Halves are
 * made on first use and kept, so renders one after another read them at once. It never holds a copy of [base].
 */
class LiveSource(
    val base: Bitmap,
    val scale: Float,
) : ScaledSource {
    private val levels = mutableListOf<Bitmap>()

    override fun size(halvings: Int): ImageSize = level(halvings).let { ImageSize(it.width, it.height) }

    override fun read(
        rect: PixelRect,
        halvings: Int,
    ): Pixels =
        Pixels(rect.width, rect.height).also {
            level(halvings).getPixels(it.argb, 0, rect.width, rect.left, rect.top, rect.width, rect.height)
        }

    @Synchronized
    private fun level(halvings: Int): Bitmap {
        while (levels.size <= halvings) {
            levels +=
                levels.lastOrNull()?.halved()
                    ?: base.shrunkTo(max(1, (base.width * scale).roundToInt()), max(1, (base.height * scale).roundToInt()))
        }
        return levels[halvings]
    }

    companion object {
        /** The scale for [screenStep] screen pixels to one of the preview, in quarter octaves so a zoom rarely shrinks it anew. */
        fun scaleFor(screenStep: Float): Float = min(1f, 2f.pow(ceil(log2(screenStep) * 4) / 4))
    }
}

private fun Bitmap.halved(): Bitmap = scale(max(1, width / 2), max(1, height / 2))

/** Halving at a time keeps each filtered pixel an average of all it covers. */
private fun Bitmap.shrunkTo(
    width: Int,
    height: Int,
): Bitmap {
    if (width >= this.width && height >= this.height) return this
    var bitmap = this
    while (bitmap.width >= width * 2 && bitmap.height >= height * 2) bitmap = bitmap.halved()
    return bitmap.scale(width, height)
}
