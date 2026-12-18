package moe.nikableh.censorka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The splash icon plays on the timeline Android builds from it, not the one the XML seems to say. */
class SplashIconTest {
    private val document =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File("src/main/res/drawable/splash_icon.xml"))

    private class Step(
        val target: String,
        val property: String,
        val start: Long,
        val end: Long,
    )

    // AnimatorInflater reads only `ordering` on a <set>, so a startOffset there never takes effect
    private fun Element.steps(
        target: String,
        from: Long,
    ): List<Step> =
        when (localName) {
            "objectAnimator" -> {
                val start = from + long("startOffset")
                listOf(Step(target, getAttributeNS(ANDROID, "propertyName"), start, start + long("duration")))
            }

            "set" -> {
                var next = from
                val sequential = getAttributeNS(ANDROID, "ordering") == "sequentially"
                children().flatMap { child ->
                    val steps = child.steps(target, if (sequential) next else from)
                    if (sequential) next = steps.maxOf { it.end }
                    steps
                }
            }

            else -> {
                emptyList()
            }
        }

    private fun Element.long(name: String) = getAttributeNS(ANDROID, name).ifEmpty { "0" }.toLong()

    private fun Element.children(): List<Element> = (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

    private fun timeline(): List<Step> =
        document.documentElement.children().filter { it.localName == "target" }.flatMap { target ->
            val animation =
                target
                    .children()
                    .single()
                    .children()
                    .single()
            animation.steps(target.getAttributeNS(ANDROID, "name"), 0)
        }

    @Test
    fun theBarLandsWhileItShows() {
        val steps = timeline()
        val shows = steps.single { it.target == "barFill" }.start
        val lands = steps.filter { it.target == "bar" }.minOf { it.start }
        assertEquals(480L, shows)
        assertEquals(shows, lands)
    }

    @Test
    fun theAnimationTakesTheDesigned940Ms() {
        assertEquals(940L, timeline().maxOf { it.end })
    }

    @Test
    fun noSetCarriesADelay() {
        val sets = document.getElementsByTagName("set")
        val delayed = (0 until sets.length).map { sets.item(it) as Element }.filter { it.hasAttributeNS(ANDROID, "startOffset") }
        assertTrue("a <set> with startOffset plays at once", delayed.isEmpty())
    }

    // The system draws windowSplashScreenIconBackgroundColor apart from the icon surface, so the exit's icon fade would
    // leave it over the start screen
    @Test
    fun theDiscIsPartOfTheIcon() {
        for (folder in listOf("values", "values-night")) {
            val theme = File("src/main/res/$folder/themes.xml").readText()
            assertFalse("$folder sets an icon background", theme.contains("windowSplashScreenIconBackgroundColor"))
        }
        val paths = document.getElementsByTagName("path")
        val fills = (0 until paths.length).map { (paths.item(it) as Element).getAttributeNS(ANDROID, "fillColor") }
        assertTrue("no disc drawn in the icon", "@color/ic_launcher_background" in fills)
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
