package moe.nikableh.censorka.editor

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.currentWindowLayout
import moe.nikableh.censorka.ui.editor.CropState
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** With the camera at a side of a phone in landscape, a margin and the cutout do not add up. The larger one holds. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w844dp-h390dp-xhdpi")
class SideInsetsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun withNoCutoutTheChromeKeepsItsMargin() = assertChrome(cutout = 0, left = 16f)

    @Test
    fun aSmallCutoutLiesInTheMargin() = assertChrome(cutout = 10, left = 16f)

    @Test
    fun aLargerCutoutReplacesTheMargin() = assertChrome(cutout = 48, left = 48f)

    private fun assertChrome(
        cutout: Int,
        left: Float,
    ) {
        show(left = cutout) { Editor(EditorFixtures.ready(EditorFixtures.fourLayers, ruler = RulerState(isOn = true))) }
        val canvas = left + 64f to 844f - 390f
        // 8 dp of the bar lie left of its buttons
        assertEquals(left + 8f, bounds(text(R.string.editor_tool_hand)).left, 0.5f)
        assertEquals(canvas.first + 16f, bounds(text(R.string.editor_close_image)).left, 0.5f)
        // The ruler starts at the middle of the image, which lies in the middle of its area
        assertEquals((canvas.first + canvas.second) / 2, bounds(text(R.string.ruler_move)).center.x, 1f)
        val rulerMenu = bounds(text(R.string.ruler_actions))
        assertEquals(canvas.second - BAR_END, rulerMenu.right, 0.5f)
    }

    @Test
    fun aNavigationBarBesideThePanelLeavesTheOptionsInPlace() {
        show(right = 48, type = WindowInsetsCompat.Type.navigationBars()) {
            Editor(EditorFixtures.ready(EditorFixtures.fourLayers, ruler = RulerState(isOn = true)))
        }
        // The panel's own 20 dp count towards the 48
        val canvas = 844f - 390f - 28f
        assertEquals(canvas - BAR_END, bounds(text(R.string.ruler_actions)).right, 0.5f)
    }

    @Test
    fun thePanelsContentStandsAtTheCutout() {
        show(right = 48) { Editor(EditorFixtures.ready(EditorFixtures.fourLayers).copy(sheet = EditorSheet.History)) }
        val title =
            compose
                .onNodeWithText(text(R.string.history_title))
                .fetchSemanticsNode()
                .boundsInRoot
                .scaled()
        assertEquals(844f - 390f - 28f + 20f, title.left, 0.5f)
        // The button's own margin is 8 dp, so it needs more room than the rows to stay clear
        assertEquals(844f - 48f, bounds(text(R.string.action_close)).right, 0.5f)
    }

    @Test
    fun thePanelKeepsItsMarginsWithNoCutout() {
        show { Editor(EditorFixtures.ready(EditorFixtures.fourLayers).copy(sheet = EditorSheet.History)) }
        val title =
            compose
                .onNodeWithText(text(R.string.history_title))
                .fetchSemanticsNode()
                .boundsInRoot
                .scaled()
        assertEquals(844f - 390f + 20f, title.left, 0.5f)
        assertEquals(844f - 8f, bounds(text(R.string.action_close)).right, 0.5f)
    }

    @Test
    fun cropStandsAtTheCutoutToo() {
        show(left = 48) { Crop() }
        assertEquals(48f, bounds(text(R.string.crop_cancel)).left, 0.5f)
    }

    @Test
    fun cropKeepsItsMarginWithNoCutout() {
        show { Crop() }
        assertEquals(16f, bounds(text(R.string.crop_cancel)).left, 0.5f)
    }

    /** 738 dp hold the panel, the toolbar and the top bar, and a cutout takes only what it has past the margin. */
    @Test
    @Config(qualifiers = "w758dp-h360dp-xhdpi")
    fun aCutoutUpTo36DpStillFitsTheSidePanel() = assertEquals(WindowLayout.Wide, layoutWith(cutout = 36))

    @Test
    @Config(qualifiers = "w758dp-h360dp-xhdpi")
    fun aLargerCutoutDoesNot() = assertEquals(WindowLayout.Phone, layoutWith(cutout = 40))

    private fun layoutWith(cutout: Int): WindowLayout {
        var layout: WindowLayout? = null
        show(left = cutout) { layout = currentWindowLayout() }
        return requireNotNull(layout)
    }

    @Composable
    private fun Editor(state: EditorUiState.Ready) =
        EditorScreen(
            state = state,
            images = null,
            comparing = false,
            viewState = CanvasViewState(),
            actions = EditorActions(),
            layout = WindowLayout.Wide,
        )

    @Composable
    private fun Crop() =
        CropContent(
            crop = CropState(CropEdit(ImageSize(400, 300))),
            imageSize = ImageSize(400, 300),
            source = null,
            actions = CropActions(),
            hapticTick = false,
            wide = true,
        )

    private fun show(
        left: Int = 0,
        right: Int = 0,
        type: Int = WindowInsetsCompat.Type.displayCutout(),
        content: @Composable () -> Unit,
    ) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            CensorkaTheme(darkTheme = false, content = content)
        }
        compose.runOnIdle {
            val px = { dp: Int -> (dp * context.resources.displayMetrics.density).toInt() }
            val insets = WindowInsetsCompat.Builder().setInsets(type, Insets.of(px(left), 0, px(right), 0)).build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        compose.waitForIdle()
    }

    private companion object {
        // The bar's margin and padding, and the 2 dp the button's 48 dp touch target reaches into it
        const val BAR_END = 16f + 16f + 2f
    }

    private fun text(id: Int): String = context.getString(id)

    private fun bounds(description: String): Rect =
        compose
            .onNodeWithContentDescription(description)
            .fetchSemanticsNode()
            .boundsInRoot
            .scaled()

    private fun Rect.scaled(): Rect {
        val density = context.resources.displayMetrics.density
        return Rect(left / density, top / density, right / density, bottom / density)
    }
}
