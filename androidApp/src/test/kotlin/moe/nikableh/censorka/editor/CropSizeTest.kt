package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.editor.CropState
import moe.nikableh.censorka.ui.editor.EditorDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** The size of the file under crop's title, and the dialog it opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class CropSizeTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var crop by mutableStateOf(CropState(CropEdit(ImageSize(4032, 3024))))

    private var dialog by mutableStateOf<EditorDialog.CropSize?>(null)
    private var sets = 0

    private fun show() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(
                    crop = crop,
                    source = null,
                    hapticTick = false,
                    actions =
                        CropActions(
                            onDrag = { grab, delta -> crop = CropState(crop.edit.dragged(grab, delta)) },
                            onSizeClick = { dialog = EditorDialog.CropSize(crop.edit) },
                        ),
                )
                dialog?.let {
                    CropSizeDialog(
                        dialog = it,
                        onType = { side, text -> dialog = dialog?.typed(side, text) },
                        onKeepRatioChange = { keep -> dialog = dialog?.keepingRatio(keep) },
                        onConfirm = { sets++ },
                        onDismiss = { dialog = null },
                    )
                }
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

    private fun field(id: Int) = compose.onNode(hasSetTextAction() and hasText(context.getString(id)))

    private fun openDialog() {
        compose.onNodeWithText(context.getString(R.string.crop_size, 4032, 3024)).assertHasClickAction().performClick()
        compose.waitForIdle()
    }

    @Test
    fun typingReplacesEachNumberAsItsFieldIsTapped() {
        show()
        openDialog()
        field(R.string.crop_size_width).assertIsFocused().performTextInput("700")
        field(R.string.crop_size_height).performClick()
        compose.waitForIdle()
        field(R.string.crop_size_height).performTextInput("300")
        compose.waitForIdle()
        assertEquals("700" to "300", dialog?.run { width to height })
        field(R.string.crop_size_height).performImeAction()
        assertEquals(1, sets)
    }

    @Test
    fun theOtherFieldShowsTheKeptRatio() {
        show()
        openDialog()
        compose.onNodeWithText(context.getString(R.string.crop_size_keep_ratio)).assertIsOff().performClick()
        field(R.string.crop_size_width).performTextInput("400")
        compose.waitForIdle()
        field(R.string.crop_size_height).assertTextContains("300")
        field(R.string.crop_size_width).performTextInput("00")
        compose.waitForIdle()
        assertEquals("A fifth digit is more than the image has", "400", dialog?.width)
    }

    /** With the ratio off an emptied field is filled when the switch goes on, though it holds the cursor. */
    @Test
    fun theSwitchFillsTheEmptyFieldInUse() {
        show()
        openDialog()
        field(R.string.crop_size_width).performTextClearance()
        compose.onNodeWithText(context.getString(R.string.crop_size_keep_ratio)).performClick()
        compose.waitForIdle()
        field(R.string.crop_size_width).assertTextContains("4032")
    }

    @Test
    fun aRefusedSizeHoldsSetBack() {
        show()
        openDialog()
        field(R.string.crop_size_width).performTextInput("4033")
        compose.onNodeWithText(context.getString(R.string.action_set)).assertIsNotEnabled()
        field(R.string.crop_size_width).performImeAction()
        assertEquals(0, sets)
    }

    @Test
    fun theSizeIsNoButtonInTheCornersStep() {
        crop = crop.copy(placing = PageCorners.whole(crop.edit.photoSize))
        show()
        compose.onNodeWithText(context.getString(R.string.crop_size, 4032, 3024)).assertHasNoClickAction()
        compose.onNodeWithText(context.getString(R.string.crop_corners)).assertHasNoClickAction()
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
