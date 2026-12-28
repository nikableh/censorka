package moe.nikableh.censorka.ui

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.geometry.side
import moe.nikableh.censorka.domain.geometry.sizeOfRatio

/**
 * A width and a height in pixels as a dialog's fields hold them. [typing] is the side typed last. While the ratio is kept
 * the other side follows it at [ratio], width over height, and without one the two are free.
 */
data class SizeFields(
    val width: String,
    val height: String,
    val typing: SizeSide = SizeSide.Width,
    val ratio: Float? = null,
) {
    constructor(size: ImageSize, ratio: Float?) : this("${size.width}", "${size.height}", ratio = ratio)

    /** Null while a side holds no number. */
    val size: ImageSize? get() = pixels(SizeSide.Width)?.let { w -> pixels(SizeSide.Height)?.let { h -> ImageSize(w, h) } }

    fun text(side: SizeSide): String = if (side == SizeSide.Width) width else height

    fun pixels(side: SizeSide): Int? = text(side).toCount()

    /** The sides that hold no number in [ranges]. One that only follows leaves that to the side being typed. */
    fun refused(ranges: Map<SizeSide, IntRange>): Set<SizeSide> =
        SizeSide.entries.filterTo(mutableSetOf()) { side ->
            (ratio == null || side == typing) && (pixels(side) ?: 0) !in ranges.getValue(side)
        }

    fun typed(
        side: SizeSide,
        text: String,
    ): SizeFields = if (text == text(side)) this else with(side, text, ratio)

    /** With [ratio] kept from here on, or none. An empty side takes the number that gives it. */
    fun keeping(ratio: Float?): SizeFields {
        val filled = SizeSide.entries.singleOrNull { pixels(it) != null }
        return if (ratio == null || filled == null) copy(ratio = ratio) else with(filled, text(filled), ratio)
    }

    /** Back to [ratio], with the side typed last as it is and the other one worked out from it. */
    fun following(ratio: Float): SizeFields {
        val side = if (pixels(typing) == null) typing.other else typing
        return with(side, text(side), ratio)
    }

    private fun with(
        side: SizeSide,
        text: String,
        ratio: Float?,
    ): SizeFields {
        val other =
            if (ratio == null) {
                text(side.other)
            } else {
                text.toCount()?.let { sizeOfRatio(side, it, ratio).side(side.other).toString() }.orEmpty()
            }
        val (width, height) = if (side == SizeSide.Width) text to other else other to text
        return SizeFields(width, height, side, ratio)
    }
}

/** The whole number above zero this text holds, or null. */
internal fun String.toCount(): Int? = trim().toIntOrNull()?.takeIf { it > 0 }
