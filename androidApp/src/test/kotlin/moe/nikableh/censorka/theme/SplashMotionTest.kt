package moe.nikableh.censorka.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashMotionTest {
    @Test
    fun theStartScreenShowsOnlyOnceTheIconIsGone() {
        for (elapsed in 0L..SplashMotion.TOTAL_MILLIS) {
            if (SplashMotion.splashAlpha(elapsed) < 1f) {
                assertEquals("icon at $elapsed ms", 0f, SplashMotion.iconAlpha(elapsed), 0f)
            }
        }
    }

    @Test
    fun theIconFadesFirstAndTheSplashIsGoneAtTheEnd() {
        assertEquals(1f, SplashMotion.iconAlpha(0), 0f)
        assertTrue(SplashMotion.iconAlpha(SplashMotion.ICON_FADE_MILLIS / 2L) in 0.01f..0.99f)
        assertEquals(1f, SplashMotion.splashAlpha(SplashMotion.ICON_FADE_MILLIS.toLong()), 0f)
        assertEquals(0f, SplashMotion.splashAlpha(SplashMotion.TOTAL_MILLIS.toLong()), 0f)
    }
}
