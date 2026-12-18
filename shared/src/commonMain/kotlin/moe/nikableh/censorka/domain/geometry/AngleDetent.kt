package moe.nikableh.censorka.domain.geometry

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sign

/** An angle turning towards 0 lands on it from this close, so -1 to -3 degrees need only a nudge. */
const val ZERO_DETENT_CATCH_DEGREES: Float = 3f

/** How far a turn has to go past 0 before the angle leaves it. */
const val ZERO_DETENT_RELEASE_DEGREES: Float = 5f

/**
 * An angle being turned by a gesture, with 0 and every whole turn as a sticky detent. [shown] is the angle to draw, in
 * degrees. Turning towards the detent from within [ZERO_DETENT_CATCH_DEGREES], or across it, lands on it exactly. On
 * the detent, [pull] collects the turn since, and the angle leaves once that passes [ZERO_DETENT_RELEASE_DEGREES],
 * going on from the detent without a jump. So 1 and 2.5 degrees can still be reached by turning away from 0.
 */
data class DetentTurn(
    val shown: Float,
    val pull: Float = 0f,
) {
    val onDetent: Boolean get() = shown == detent(shown)

    fun turnedBy(delta: Float): DetentTurn {
        if (!delta.isFinite()) return this
        val detent = detent(shown)
        val off = shown - detent
        if (off == 0f) {
            val pulled = pull + delta
            if (abs(pulled) <= ZERO_DETENT_RELEASE_DEGREES) return DetentTurn(detent, pulled)
            return DetentTurn(detent + pulled - sign(pulled) * ZERO_DETENT_RELEASE_DEGREES)
        }
        val next = off + delta
        val crossed = next == 0f || sign(next) != sign(off)
        val caught = abs(next) < abs(off) && abs(next) <= ZERO_DETENT_CATCH_DEGREES
        return if (crossed || caught) DetentTurn(detent) else DetentTurn(detent + next)
    }
}

/** True when a multiple of [step] lies after [from] and up to [to], so the angle moved onto or across a mark. */
fun crossesMark(
    from: Float,
    to: Float,
    step: Float,
): Boolean {
    if (from == to || step <= 0f) return false
    val a = from / step
    val b = to / step
    return if (b > a) floor(b) > a else ceil(b) < a
}

private fun detent(degrees: Float): Float = FULL_TURN_DEGREES * round(degrees / FULL_TURN_DEGREES) + 0f

private const val FULL_TURN_DEGREES = 360f
