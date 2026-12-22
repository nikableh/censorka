package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** The size of the file under crop's title. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class CropSizeTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var crop by mutableStateOf(CropState(CropEdit(ImageSize(4032, 3024))))

    private fun show() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(
                    crop = crop,
                    imageSize = crop.edit.imageSize,
                    source = null,
                    hapticTick = false,
                    actions = CropActions(onDrag = { grab, delta -> crop = CropState(crop.edit.dragged(grab, delta)) }),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun assertSize(
        width: Int,
        height: Int,
    ) {
        compose.onNodeWithText(context.getString(R.string.crop_size, width, height)).assertExists()
    }

    private fun bounds(id: Int): Rect = compose.onNodeWithText(context.getString(id)).fetchSemanticsNode().boundsInRoot

    @Test
    fun theSizeFollowsTheFingerBeforeTheLift() {
        show()
        assertSize(4032, 3024)
        val before = crop
        // A landscape photo fills the width, so the frame's left side is on the screen margin
        val margin = Layout.screenMargin.value * compose.density.density
        compose.onRoot().performTouchInput {
            down(0, Offset(margin, height * 0.35f))
            repeat(5) { moveBy(0, Offset(20f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(before, crop)
        compose.onNodeWithText(context.getString(R.string.crop_size, 4032, 3024)).assertDoesNotExist()

        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()
        assertTrue(crop.edit.outputSize.width < 4032)
        assertSize(crop.edit.outputSize.width, 3024)
    }

    @Test
    fun theSizeFollowsStraightenAndTurns() {
        show()
        crop = CropState(crop.edit.turnedRight())
        compose.waitForIdle()
        assertSize(3024, 4032)
        crop = CropState(crop.edit.straightened(10f))
        compose.waitForIdle()
        assertTrue(crop.edit.outputSize.width < 3024)
        assertSize(crop.edit.outputSize.width, crop.edit.outputSize.height)
    }

    @Test
    fun theBarKeepsOneLineOnAPhone() {
        show()
        assertEquals(1, barLines())
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun theBarKeepsOneLineOnANarrowPhone() {
        show()
        assertEquals(1, barLines())
    }

    /** Fewer digits must not bring the buttons up beside the title while a finger drags the frame. */
    @Test
    @Config(qualifiers = "w320dp-h700dp-xxhdpi")
    fun aShorterSizeNeverMovesTheButtons() {
        show()
        val whole = bounds(R.string.crop_apply)
        crop = CropState(crop.edit.copy(frame = CropRect(0f, 0f, 9f, 9f)))
        compose.waitForIdle()
        assertSize(9, 9)
        assertEquals(whole, bounds(R.string.crop_apply))
    }

    private fun barLines(): Int = if (bounds(R.string.crop_apply).top < bounds(R.string.crop_title).bottom) 1 else 2
}
