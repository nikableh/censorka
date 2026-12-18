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
 * An angle being turned by one gesture, with 0 and every whole turn as a sticky detent. [shown] is the angle to draw,
 * in degrees. Start a new one for each gesture.
 *
 * While [armed], turning towards the detent from within [ZERO_DETENT_CATCH_DEGREES], or across it, lands on it
 * exactly. On the detent, [pull] collects the turn since, and the angle leaves once that passes
 * [ZERO_DETENT_RELEASE_DEGREES], going on from the detent without a jump. A turn that has just left is not armed until
 * it gets out of the catch zone, so a finger wobbling back does not snap it to 0 again, and 1 or 2.5 degrees can be
 * set by turning away from 0. If it goes back across 0 unarmed, it lands with the pull it left with.
 */
data class DetentTurn(
    val shown: Float,
    val pull: Float = 0f,
    val armed: Boolean = true,
) {
    val onDetent: Boolean get() = shown == detent(shown)

    fun turnedBy(delta: Float): DetentTurn {
        if (!delta.isFinite()) return this
        val detent = detent(shown)
        val off = shown - detent
        if (off == 0f) {
            val pulled = pull + delta
            if (abs(pulled) <= ZERO_DETENT_RELEASE_DEGREES) return DetentTurn(detent, pulled)
            val left = pulled - sign(pulled) * ZERO_DETENT_RELEASE_DEGREES
            return DetentTurn(detent + left, armed = abs(left) > ZERO_DETENT_CATCH_DEGREES)
        }
        val next = off + delta
        val crossed = next == 0f || sign(next) != sign(off)
        if (!armed) {
            if (crossed) return DetentTurn(detent, sign(off) * ZERO_DETENT_RELEASE_DEGREES).turnedBy(next)
            return DetentTurn(detent + next, armed = abs(next) > ZERO_DETENT_CATCH_DEGREES)
        }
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
