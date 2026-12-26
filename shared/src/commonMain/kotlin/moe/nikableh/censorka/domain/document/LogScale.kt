package moe.nikableh.censorka.domain.document

import kotlin.math.exp
import kotlin.math.ln

/**
 * A slider from 0 to 1 over [min] to [max], both above 0. It is logarithmic, so fine values get as much travel as
 * wide ones. With [min] and [max] the same it stays at 0.
 */
data class LogScale(
    val min: Float,
    val max: Float,
) {
    fun coerce(value: Float): Float = if (value.isNaN()) min else value.coerceIn(min, max)

    fun position(value: Float): Float = if (min == max) 0f else ln(coerce(value) / min) / ln(max / min)

    fun valueAt(position: Float): Float {
        val clamped = if (position.isNaN()) 0f else position.coerceIn(0f, 1f)
        return coerce(min * exp(clamped * ln(max / min)))
    }
}
