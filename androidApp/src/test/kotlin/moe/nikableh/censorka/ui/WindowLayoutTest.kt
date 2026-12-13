package moe.nikableh.censorka.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WindowLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun layout(): WindowLayout {
        var layout: WindowLayout? = null
        compose.setContent { layout = currentWindowLayout() }
        compose.waitForIdle()
        return requireNotNull(layout)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun aTabletInLandscapeIsWide() = assertEquals(WindowLayout.Wide, layout())

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun aTabletInPortraitKeepsThePhoneLayout() = assertEquals(WindowLayout.Phone, layout())

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun aPhoneOnItsSideIsWide() = assertEquals(WindowLayout.Wide, layout())

    @Test
    @Config(qualifiers = "w780dp-h360dp")
    fun aSidewaysPhoneTooNarrowForTheBarKeepsThePhoneLayout() = assertEquals(WindowLayout.Phone, layout())

    @Test
    @Config(qualifiers = "w390dp-h844dp")
    fun aPhoneIsNot() = assertEquals(WindowLayout.Phone, layout())
}
