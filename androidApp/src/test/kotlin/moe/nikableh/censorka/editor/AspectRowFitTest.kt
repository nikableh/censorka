package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** All five ratio chips fit inside the screen margins of the frames' 390 dp phone in English, with no scrolling. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class AspectRowFitTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theRatioChipsFitOnAPhone() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val crop = CropState(CropEdit(ImageSize(400, 300)))
                CropContent(crop = crop, imageSize = crop.edit.imageSize, source = null, actions = CropActions(), hapticTick = false)
            }
        }
        compose.waitForIdle()
        val density = compose.density.density
        val margin = Layout.screenMargin.value * density
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val labels =
            listOf(
                R.string.crop_aspect_free,
                R.string.crop_aspect_original,
                R.string.aspect_one_one,
                R.string.aspect_four_three,
                R.string.aspect_sixteen_nine,
            )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chips = labels.map { compose.onNodeWithText(context.getString(it)).fetchSemanticsNode() }
        val left = chips.first().positionInRoot.x
        val right = chips.last().let { it.positionInRoot.x + it.size.width }
        val widths = chips.joinToString { "${it.size.width / density}" }
        assertTrue("Starts at ${left / density} dp, widths $widths", left >= margin - 1f)
        assertTrue("Ends at ${right / density} of ${width / density} dp, widths $widths", right <= width - margin + 1f)
    }
}
