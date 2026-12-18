package moe.nikableh.censorka

import moe.nikableh.censorka.AnimatedVectorTimeline.Companion.ANDROID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SplashIconTest {
    private val splash = AnimatedVectorTimeline("src/main/res/drawable/splash_icon.xml")

    // The white outline hides the line under the scribble only where both are drawn
    @Test
    fun theOutlineDrawsWithTheScribble() {
        val outline = splash.steps.single { it.target == "outline" }
        val scribble = splash.steps.single { it.target == "scribble" }
        assertEquals(480L, scribble.start)
        assertEquals(scribble.start to scribble.end, outline.start to outline.end)
    }

    @Test
    fun theAnimationTakesTheDesigned860Ms() {
        assertEquals(860L, splash.steps.maxOf { it.end })
    }

    @Test
    fun noSetCarriesADelay() {
        val delayed = splash.sets.filter { it.hasAttributeNS(ANDROID, "startOffset") }
        assertTrue("a <set> with startOffset plays at once", delayed.isEmpty())
    }

    // The system draws windowSplashScreenIconBackgroundColor apart from the icon surface, so the exit's icon fade would
    // leave it over the start screen
    @Test
    fun noThemeSetsAnIconBackground() {
        for (folder in listOf("values", "values-night")) {
            val theme = File("src/main/res/$folder/themes.xml").readText()
            assertFalse("$folder sets an icon background", theme.contains("windowSplashScreenIconBackgroundColor"))
        }
    }
}
