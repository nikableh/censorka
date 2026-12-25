package moe.nikableh.censorka.domain.text

import moe.nikableh.censorka.domain.document.TextLook
import kotlin.math.abs

/** What of a [TextLook] a font can show. */
data class FontTraits(
    val weights: FontWeights,
    /** In percent of its normal width. Null for a font of one width. */
    val widths: IntRange? = null,
    /** It has slanted letters of its own. Others are slanted when drawn. */
    val italic: Boolean = false,
)

sealed interface FontWeights {
    /** The weight nearest to [wanted] the font has. */
    fun nearest(wanted: Int): Int

    /** Any weight of [range]. */
    data class Sliding(
        val range: IntRange,
    ) : FontWeights {
        override fun nearest(wanted: Int): Int = wanted.coerceIn(range)
    }

    /** A file for each of [weights], in rising order. */
    data class Steps(
        val weights: List<Int>,
    ) : FontWeights {
        init {
            require(weights.isNotEmpty()) { "A font has a weight" }
        }

        override fun nearest(wanted: Int): Int = weights.minBy { abs(it - wanted) }
    }
}

/** The faces of one family, as their files say. */
fun List<FontFace>.traits(): FontTraits {
    val upright = filterNot { it.italic }.ifEmpty { this }
    val sliding = upright.firstNotNullOfOrNull { it.axis(FontAxis.WEIGHT) }
    val width = upright.firstNotNullOfOrNull { it.axis(FontAxis.WIDTH) }
    return FontTraits(
        weights =
            if (sliding != null) {
                FontWeights.Sliding(sliding.min.toInt()..sliding.max.toInt())
            } else {
                FontWeights.Steps(upright.map { it.weight }.distinct().sorted())
            },
        widths = width?.let { it.min.toInt()..it.max.toInt() },
        italic = any { face -> face.italic || face.axis(FontAxis.SLANT) != null || face.axis(FontAxis.ITALIC) != null },
    )
}
