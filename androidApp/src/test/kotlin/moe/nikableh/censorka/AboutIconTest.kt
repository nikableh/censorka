package moe.nikableh.censorka

import moe.nikableh.censorka.AnimatedVectorTimeline.Companion.ANDROID
import moe.nikableh.censorka.about.ICON_BOUNCE_MILLIS
import moe.nikableh.censorka.about.ICON_DRAW_END_MILLIS
import moe.nikableh.censorka.about.ICON_DRAW_START_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutIconTest {
    private val icon = AnimatedVectorTimeline("src/main/res/drawable/about_icon.xml")
    private val splash = AnimatedVectorTimeline("src/main/res/drawable/splash_icon.xml")

    private fun page(property: String) = icon.steps.filter { it.target == "page" && it.property == property }.sortedBy { it.start }

    // A tap may come at any time, so the animation has to leave the icon as it found it
    @Test
    fun thePageEndsWhereItStarts() {
        for ((property, rest) in listOf("rotation" to 0f, "scaleX" to 1f, "scaleY" to 1f)) {
            val steps = page(property)
            assertEquals(property, rest, steps.first().from)
            assertEquals(property, rest, steps.last().to)
        }
    }

    @Test
    fun theWindUpEndsOnTheSplashsFirstPose() {
        val windUp = page("rotation").first()
        val splashRotation = splash.steps.filter { it.target == "page" && it.property == "rotation" }.minBy { it.start }
        assertEquals(260L, windUp.end)
        assertEquals(splashRotation.from, windUp.to)
    }

    // The new scribble starts empty and the old one full, so the first frame shows one scribble
    @Test
    fun theOldScribbleIsWipedBeforeTheNewOneDraws() {
        val wiped = icon.steps.filter { it.target == "outline" || it.target == "scribble" }
        val drawn = icon.steps.filter { it.target == "new_outline" || it.target == "new_scribble" }
        assertTrue(wiped.all { it.property == "trimPathStart" && it.start == 0L && it.end == 200L })
        assertTrue(drawn.all { it.property == "trimPathEnd" && it.start == 740L && it.end == 1120L })
        assertEquals(2, wiped.size)
        assertEquals(2, drawn.size)
        for (name in listOf("new_outline", "new_scribble")) {
            assertEquals(name, "0", icon.element(name).getAttributeNS(ANDROID, "trimPathEnd"))
        }
    }

    // The haptics are timed in code, so they drift off the motion when the drawable is retimed
    @Test
    fun theHapticsLandOnTheBounceAndTheNewScribble() {
        assertEquals(page("scaleX").first().end, ICON_BOUNCE_MILLIS)
        assertEquals(icon.steps.filter { it.target == "new_scribble" }.minOf { it.start }, ICON_DRAW_START_MILLIS)
        assertEquals(icon.steps.filter { it.target == "new_scribble" }.maxOf { it.end }, ICON_DRAW_END_MILLIS)
    }

    @Test
    fun theAnimationTakes1120Ms() {
        assertEquals(1120L, icon.steps.maxOf { it.end })
    }

    @Test
    fun noSetCarriesADelay() {
        assertTrue(icon.sets.none { it.hasAttributeNS(ANDROID, "startOffset") })
    }
}
