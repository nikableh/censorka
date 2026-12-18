package moe.nikableh.censorka.domain.geometry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AngleDetentTest {
    private fun DetentTurn.turnedBy(vararg deltas: Float): DetentTurn = deltas.fold(this) { turn, delta -> turn.turnedBy(delta) }

    @Test
    fun aNudgeTowardsZeroFromAFewDegreesLandsOnIt() {
        for (start in listOf(-3f, -2f, -1f, 1f, 3f)) {
            val towards = if (start < 0f) 0.1f else -0.1f
            val turn = DetentTurn(start).turnedBy(towards)
            assertEquals(0f, turn.shown, "from $start")
            assertTrue(turn.onDetent)
        }
    }

    @Test
    fun turningAwayFromZeroOrFarOffIsFree() {
        assertEquals(-3.5f, DetentTurn(-3f).turnedBy(-0.5f).shown)
        assertEquals(8f, DetentTurn(10f).turnedBy(-2f).shown)
        assertEquals(-5f, DetentTurn(-10f).turnedBy(5f).shown)
    }

    @Test
    fun aTurnAcrossZeroStopsOnIt() {
        val turn = DetentTurn(-10f).turnedBy(4f, 4f, 4f)
        assertEquals(0f, turn.shown)
        assertEquals(0f, DetentTurn(6f).turnedBy(-12f).shown)
    }

    @Test
    fun leavingZeroNeedsTheReleaseTurnAndThenGoesOnWithoutAJump() {
        val held = DetentTurn(0f).turnedBy(2f, 2f)
        assertEquals(0f, held.shown)
        assertEquals(4f, held.pull)
        val left = held.turnedBy(2f)
        assertEquals(1f, left.shown, 0.0001f)
        assertFalse(left.onDetent)
        assertEquals(2.5f, left.turnedBy(1.5f).shown, 0.0001f)
    }

    @Test
    fun smallAnglesAreReachableTurningAwayFromZero() {
        assertEquals(1f, DetentTurn(0f).turnedBy(ZERO_DETENT_RELEASE_DEGREES + 1f).shown, 0.0001f)
        assertEquals(-2.5f, DetentTurn(0f).turnedBy(-1f, -1f, -1f, -1f, -1f, -1f, -1.5f).shown, 0.0001f)
    }

    @Test
    fun turningBackWhileHeldCancelsThePull() {
        val turn = DetentTurn(0f).turnedBy(4f, -4f, 4f)
        assertEquals(0f, turn.shown)
        assertEquals(4f, turn.pull)
    }

    @Test
    fun wholeTurnsAreDetentsToo() {
        assertEquals(360f, DetentTurn(357.5f).turnedBy(0.2f).shown)
        assertEquals(-360f, DetentTurn(-362f).turnedBy(0.5f).shown)
    }

    @Test
    fun zeroIsNeverNegative() {
        val turn = DetentTurn(0.5f).turnedBy(-1f)
        assertEquals(0f, turn.shown)
        assertEquals(0f.toBits(), turn.shown.toBits())
    }

    @Test
    fun aWobbleJustAfterLeavingZeroDoesNotSnapBack() {
        assertEquals(0.65f, DetentTurn(0f).turnedBy(5.2f, -0.05f, 0.5f).shown, 0.0001f)
        assertEquals(1.7f, DetentTurn(0f).turnedBy(7f, -0.3f).shown, 0.0001f)
    }

    @Test
    fun goingBackAcrossZeroAfterLeavingLandsWithThePullItLeftWith() {
        val back = DetentTurn(0f).turnedBy(5.2f, -0.3f)
        assertEquals(0f, back.shown)
        assertEquals(4.9f, back.pull, 0.0001f)
        assertEquals(0.15f, back.turnedBy(0.25f).shown, 0.0001f)
    }

    @Test
    fun onceOutOfTheZoneItCatchesAgain() {
        val out = DetentTurn(0f).turnedBy(9f)
        assertTrue(out.armed)
        assertEquals(0f, out.turnedBy(-1.5f).shown)
    }

    @Test
    fun aMarkCountsWhenTheAngleLandsOnItOrPassesIt() {
        assertTrue(crossesMark(-3f, 0f, 15f))
        assertTrue(crossesMark(14.5f, 15f, 15f))
        assertTrue(crossesMark(10f, 32f, 15f))
        assertTrue(crossesMark(-14f, -16f, 15f))
        assertTrue(crossesMark(3f, -1f, 15f))
    }

    @Test
    fun leavingAMarkOrMovingBetweenMarksDoesNotCount() {
        assertFalse(crossesMark(0f, 0.5f, 15f))
        assertFalse(crossesMark(15f, 14.5f, 15f))
        assertFalse(crossesMark(1f, 14f, 15f))
        assertFalse(crossesMark(-1f, -14f, 15f))
        assertFalse(crossesMark(0f, 0f, 15f))
    }
}
