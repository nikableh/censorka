package moe.nikableh.censorka

import moe.nikableh.censorka.AnimatedVectorTimeline.Companion.ANDROID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SplashIconTest {
    private val splash = AnimatedVectorTimeline("src/main/res/drawable/splash_icon.xml")

    // The system keeps an animated icon up for 400 ms from the splash's creation, a little before the icon starts
    @Test
    fun theAnimationEndsBeforeTheSystemMayRemoveIt() {
        assertEquals(320L, splash.steps.maxOf { it.end })
    }

    @Test
    fun theIconEndsAsTheLauncherIcon() {
        val last = splash.steps.groupBy { it.target to it.property }.mapValues { (_, steps) -> steps.maxBy { it.end }.to }
        val rest = mapOf("alpha" to 1f, "rotation" to 0f, "scaleX" to 1f, "scaleY" to 1f)
        assertEquals(rest, last.mapKeys { (key, _) -> key.second })
    }

    @Test
    fun noSetCarriesADelay() {
        val delayed = splash.sets.filter { it.hasAttributeNS(ANDROID, "startOffset") }
        assertTrue("a <set> with startOffset plays at once", delayed.isEmpty())
    }

    // The page's own outline reads on both backgrounds, so the splash has no disc
    @Test
    fun noThemeSetsAnIconBackground() {
        for (folder in listOf("values", "values-night")) {
            val theme = File("src/main/res/$folder/themes.xml").readText()
            assertFalse("$folder sets an icon background", theme.contains("windowSplashScreenIconBackgroundColor"))
        }
    }
}
