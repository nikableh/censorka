package moe.nikableh.censorka.export

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.export.ResizeEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ResizeDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var edit by mutableStateOf(ResizeEdit.of(ExportChoices(), ImageSize(3024, 4032), ExportFormat.Jpeg))
    private var sets = 0

    private fun show() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                ResizeDialog(
                    edit = edit,
                    actions =
                        ResizeActions(
                            onPercentType = { edit = edit.percentTyped(it) },
                            onSideType = { side, text -> edit = edit.sideTyped(side, text) },
                            onKeepRatioChange = { edit = edit.keepingRatio(it) },
                            onLimitChange = { edit = edit.limiting(it) },
                            onKilobytesType = { edit = edit.kilobytesTyped(it) },
                            onOriginalSizeClick = { edit = edit.original() },
                            onConfirm = { sets++ },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))

    private fun field(id: Int) = compose.onNode(hasSetTextAction() and hasText(context.getString(id)))

    private fun type(
        id: Int,
        number: String,
    ) {
        field(id).performClick()
        compose.waitForIdle()
        field(id).performTextInput(number)
        compose.waitForIdle()
    }

    private fun assertFields(
        percent: String,
        width: String,
        height: String,
    ) {
        field(R.string.resize_scale).assertTextContains(percent)
        field(R.string.crop_size_width).assertTextContains(width)
        field(R.string.crop_size_height).assertTextContains(height)
    }

    @Test
    fun theThreeFieldsFollowTheOneInUse() {
        show()
        field(R.string.resize_scale).assertIsNotFocused()
        assertFields("100", "3024", "4032")
        type(R.string.resize_scale, "50")
        assertFields("50", "1512", "2016")
        type(R.string.crop_size_height, "1000")
        assertFields("25", "750", "1000")
        assertEquals(Resize.Side(SizeSide.Height, 1000), edit.resize)
        type(R.string.crop_size_width, "600")
        assertFields("20", "600", "800")
        type(R.string.resize_scale, "10")
        assertFields("10", "302", "403")
        field(R.string.resize_scale).performImeAction()
        assertEquals(1, sets)
    }

    /** The field still has the focus. It shows the number it is given, and what is typed next replaces that. */
    @Test
    fun originalSizeFillsTheFieldInUse() {
        show()
        type(R.string.crop_size_width, "600")
        text(R.string.resize_original).performClick()
        compose.waitForIdle()
        assertFields("100", "3024", "4032")
        assertNull(edit.resize)
        field(R.string.crop_size_width).performTextInput("700")
        compose.waitForIdle()
        assertEquals(Resize.Side(SizeSide.Width, 700), edit.resize)
    }

    /** With a physical keyboard the first key can arrive in the same frame as the focus. */
    @Test
    fun keysRightAfterTheFocusAllCount() {
        show()
        compose.mainClock.autoAdvance = false
        field(R.string.resize_scale).requestFocus()
        field(R.string.resize_scale).performKeyInput { pressKey(Key.One) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        field(R.string.resize_scale).performKeyInput {
            pressKey(Key.Five)
            pressKey(Key.Zero)
        }
        compose.waitForIdle()
        assertEquals(Resize.Percent(150), edit.resize)
    }

    @Test
    fun typingAScaleTurnsKeepRatioOn() {
        show()
        text(R.string.crop_size_keep_ratio).performClick()
        compose.waitForIdle()
        text(R.string.crop_size_keep_ratio).assertIsOff()
        type(R.string.crop_size_width, "600")
        assertFields("", "600", "4032")
        type(R.string.resize_scale, "50")
        assertFields("50", "1512", "2016")
    }

    @Test
    fun aRefusedNumberHoldsSetBack() {
        show()
        text(R.string.resize_limit).performClick()
        compose.waitForIdle()
        type(R.string.resize_limit_field, "0")
        text(R.string.action_set).assertIsNotEnabled()
        field(R.string.resize_limit_field).performImeAction()
        assertEquals(0, sets)
    }

    @Test
    @Config(qualifiers = "w360dp-h320dp-xxhdpi")
    fun theButtonsStayInViewWhereTheFieldsDoNotFit() {
        edit = edit.limiting(true)
        show()
        text(R.string.action_set).assertIsDisplayed()
        field(R.string.resize_limit_field).performScrollTo().assertIsDisplayed()
        text(R.string.action_set).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h800dp-xxhdpi")
    fun aLongLanguageCutsNoButton() {
        show()
        for (id in listOf(R.string.resize_original, R.string.action_cancel, R.string.action_set)) text(id).assertIsDisplayed()
    }
}
