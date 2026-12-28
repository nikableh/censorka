package moe.nikableh.censorka.ui

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.about.AboutScreen
import moe.nikableh.censorka.editor.CanvasViewState
import moe.nikableh.censorka.editor.EditorActions
import moe.nikableh.censorka.editor.EditorScreen
import moe.nikableh.censorka.export.ExportActions
import moe.nikableh.censorka.export.ExportScreen
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.screens.ExportFixtures
import moe.nikableh.censorka.screens.StartFixtures
import moe.nikableh.censorka.settings.SettingsActions
import moe.nikableh.censorka.settings.SettingsScreen
import moe.nikableh.censorka.start.StartActions
import moe.nikableh.censorka.start.StartScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.about.AboutUiState
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.settings.SettingsUiState
import moe.nikableh.censorka.ui.start.DraftRow
import moe.nikableh.censorka.ui.start.StartUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The last thing on a page ends 16 dp above a navigation bar with buttons, clear of a gesture bar, and at least 28 dp
 * above the window's edge.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w960dp-h400dp-xhdpi")
class PageBottomTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun withNoBarSettingsKeepsTheFramesGap() = assertGap(bar = 0, gap = 28f, last = ::defaultFormat) { Settings() }

    @Test
    fun aGestureBarLeavesSettingsTheFramesGap() = assertGap(bar = 24, buttons = false, gap = 28f, last = ::defaultFormat) { Settings() }

    @Test
    fun settingsEndsClearOfATallGestureBar() = assertGap(bar = 34, buttons = false, gap = 34f, last = ::defaultFormat) { Settings() }

    @Test
    @Config(qualifiers = PHONE)
    fun aGestureBarLeavesStartsButtonsTheFramesGap() =
        assertGap(bar = 24, buttons = false, gap = 28f, last = { compose.onNodeWithText(text(R.string.start_paste_image)) }) {
            StartScreen(state = StartUiState(), actions = StartActions())
        }

    @Test
    fun settingsEndsAboveATaskbar() = assertGap(bar = TASKBAR, gap = TASKBAR + 16f, last = ::defaultFormat) { Settings() }

    @Test
    fun aboutEndsAboveATaskbar() =
        assertGap(bar = TASKBAR, gap = TASKBAR + 16f, last = { compose.onNodeWithText(text(R.string.about_copyright)) }) {
            AboutScreen(
                state = AboutUiState(versionName = "1.0.0", commit = "3f9c2a1e"),
                onBack = {},
                onSourceCodeClick = {},
                onCommitClick = {},
                onPrivacyPolicyClick = {},
                onFeedbackClick = {},
                onUserMessageConsume = {},
            )
        }

    @Test
    fun exportsButtonsStandAboveATaskbar() = assertExport()

    @Test
    @Config(qualifiers = PORTRAIT)
    fun exportsButtonsStandAboveATaskbarInPortrait() = assertExport()

    @Test
    fun startsButtonsStandAboveATaskbar() = assertStart()

    @Test
    @Config(qualifiers = PORTRAIT)
    fun startsButtonsStandAboveATaskbarUnderDrafts() = assertStart(StartFixtures.many)

    @Test
    @Config(qualifiers = PORTRAIT)
    fun startsButtonsStandAboveATaskbarInPortrait() = assertStart()

    private fun assertExport() =
        assertGap(bar = TASKBAR, gap = TASKBAR + 16f, last = { compose.onNodeWithText(text(R.string.export_save_copy)) }) {
            ExportScreen(ExportFixtures.ready(), thumbnail = null, actions = ExportActions())
        }

    private fun assertStart(drafts: List<DraftRow> = emptyList()) =
        assertGap(bar = TASKBAR, gap = TASKBAR + 16f, last = { compose.onNodeWithText(text(R.string.start_paste_image)) }) {
            StartScreen(state = StartUiState(drafts = drafts), actions = StartActions())
        }

    @Test
    fun theEditorsFloatingOptionsStandAboveATaskbar() =
        assertGap(
            bar = TASKBAR,
            gap = TASKBAR + 16f,
            // The button is 44 dp tall and its touch target 48
            tolerance = 2.5f,
            last = { compose.onNodeWithText(text(R.string.editor_original)) },
        ) {
            EditorScreen(
                state = EditorFixtures.ready(EditorFixtures.fourLayers).copy(tool = EditorTool.Hand),
                images = null,
                comparing = false,
                viewState = CanvasViewState(),
                actions = EditorActions(),
                layout = WindowLayout.Wide,
            )
        }

    @Test
    fun theBrushsBarStandsAboveATaskbar() = assertBrushBar(bar = TASKBAR, gap = TASKBAR + 16f)

    @Test
    fun withNoBarTheBrushsBarKeepsItsMargin() = assertBrushBar(bar = 0, gap = 16f)

    private fun assertBrushBar(
        bar: Int,
        gap: Float,
    ) = assertGap(
        bar = bar,
        // The bar has 8 dp of padding below its buttons
        gap = gap + 8f,
        tolerance = 2.5f,
        last = { compose.onNodeWithContentDescription(text(R.string.style_title), substring = true) },
    ) {
        EditorScreen(
            state = EditorFixtures.ready(EditorFixtures.empty),
            images = null,
            comparing = false,
            viewState = CanvasViewState(),
            actions = EditorActions(),
            layout = WindowLayout.Wide,
        )
    }

    @Composable
    private fun Settings() = SettingsScreen(state = SettingsUiState(), actions = SettingsActions())

    private fun defaultFormat() = compose.onNodeWithText(text(R.string.settings_default_format))

    private fun assertGap(
        bar: Int,
        gap: Float,
        last: () -> SemanticsNodeInteraction,
        tolerance: Float = 0.5f,
        buttons: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            CensorkaTheme(darkTheme = false, content = content)
        }
        val density = context.resources.displayMetrics.density
        compose.runOnIdle {
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (bar * density).toInt()))
                    .setInsets(WindowInsetsCompat.Type.tappableElement(), Insets.of(0, 0, 0, if (buttons) (bar * density).toInt() else 0))
                    .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        compose.waitForIdle()
        repeat(3) { compose.onRoot().performTouchInput { swipeUp() } }
        compose.waitForIdle()
        val root = compose.onRoot().fetchSemanticsNode().size
        val node = last().fetchSemanticsNode()
        val bottom = Rect(node.positionInRoot, node.size.toSize()).bottom
        assertEquals(gap, (root.height - bottom) / density, tolerance)
    }

    private fun text(id: Int): String = context.getString(id)

    private companion object {
        const val TASKBAR = 56
        const val PORTRAIT = "w800dp-h1280dp-port-xhdpi"
        const val PHONE = "w412dp-h915dp-port-xhdpi"
    }
}
