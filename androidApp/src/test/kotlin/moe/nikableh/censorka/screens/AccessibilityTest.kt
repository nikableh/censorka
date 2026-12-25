package moe.nikableh.censorka.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.editor.CanvasViewState
import moe.nikableh.censorka.editor.EditorActions
import moe.nikableh.censorka.editor.EditorScreen
import moe.nikableh.censorka.settings.SettingsActions
import moe.nikableh.censorka.settings.SettingsScreen
import moe.nikableh.censorka.start.StartActions
import moe.nikableh.censorka.start.StartScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.SelectionState
import moe.nikableh.censorka.ui.settings.SettingsUiState
import moe.nikableh.censorka.ui.start.DeleteSubject
import moe.nikableh.censorka.ui.start.StartUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every control has a label for TalkBack and a 48 dp touch target. Compose's own accessibility checks do not run on
 * Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xhdpi")
class AccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private fun check(content: @Composable () -> Unit) {
        compose.setContent { CensorkaTheme(darkTheme = false, content = content) }
        compose.waitForIdle()
        val adjustable = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        val controls = compose.onAllNodes(hasClickAction() or adjustable).fetchSemanticsNodes()
        assertTrue("No controls found", controls.isNotEmpty())
        val problems = controls.filter { it.isWholeOnScreen() }.flatMap { it.problems() }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    // A row scrolled half out of its list reports only the part that shows
    private fun SemanticsNode.isWholeOnScreen() = boundsInRoot.width >= size.width && boundsInRoot.height >= size.height

    private fun SemanticsNode.problems(): List<String> {
        val label =
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString() +
                config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString()
        val least = with(compose.density) { 48.dp.toPx() } - 1f
        val target = touchBoundsInRoot
        return buildList {
            if (label.isBlank()) add("No label on the control at $boundsInRoot")
            // A slider is as tall as its token, 44 dp
            if (SemanticsActions.OnClick in config &&
                (target.width < least || target.height < least)
            ) {
                add("\"$label\" has a touch target of only ${target.size}")
            }
        }
    }

    private fun editor(
        sheet: EditorSheet? = null,
        layout: WindowLayout = WindowLayout.Phone,
        tool: EditorTool = EditorTool.Brush,
        selection: SelectionState = SelectionState(),
        ruler: RulerState = RulerState(),
    ) = check {
        val styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()).takeIf { sheet == EditorSheet.Style }
        val state =
            EditorFixtures.ready(
                EditorFixtures.fourLayers,
                sheet = sheet,
                tool = tool,
                selection = selection,
                styleSheet = styleSheet,
                ruler = ruler,
            )
        EditorScreen(
            state = state,
            images = remember { EditorFixtures.images(state.document) },
            comparing = false,
            viewState = remember { CanvasViewState() },
            actions = EditorActions(),
            layout = layout,
        )
    }

    @Test
    fun editorOnAPhone() = editor()

    @Test
    fun selectShapesNameTheirSecondForm() {
        editor(tool = EditorTool.Select, selection = SelectionState(squareForms = setOf(SelectionShape.Rectangle, SelectionShape.Ellipse)))
        compose.onNodeWithContentDescription("Square").assertExists()
        compose.onNodeWithContentDescription("Circle").assertExists()
        compose.onNodeWithContentDescription("Lasso").assertExists()
    }

    @Test
    fun rulerControlsAndItsMenuButton() {
        editor(ruler = RulerState(isOn = true))
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        compose.onNodeWithContentDescription(resources.getString(R.string.ruler_actions)).assertExists()
        compose.onNodeWithContentDescription(resources.getString(R.string.ruler_move)).assertExists()
        compose.onNodeWithContentDescription(resources.getString(R.string.ruler_rotate)).assertExists()
    }

    @Test
    fun theHandShowsTheOriginalButton() {
        editor(tool = EditorTool.Hand)
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        compose.onNodeWithText(resources.getString(R.string.editor_original)).assertHasClickAction()
        compose.onNodeWithContentDescription(resources.getString(R.string.editor_undo)).assertExists()
    }

    @Test
    fun layersSheet() = editor(sheet = EditorSheet.Layers)

    @Test
    fun historySheet() = editor(sheet = EditorSheet.History)

    @Test
    fun styleSheet() = editor(sheet = EditorSheet.Style)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    fun editorOnATablet() = editor(layout = WindowLayout.Wide)

    @Test
    fun start() =
        check {
            StartScreen(
                state = StartUiState(drafts = StartFixtures.several, crashCard = true, takePhoto = Availability.Available),
                actions = StartActions(),
                now = StartFixtures.NOW,
            )
        }

    @Test
    fun startWithNoDrafts() =
        check {
            StartScreen(
                state = StartUiState(drafts = emptyList(), takePhoto = Availability.Available),
                actions = StartActions(),
            )
        }

    @Test
    fun startDeletePhoto() = check { StartScreen(state = StartUiState(deleteAsked = DeleteSubject.Photo), actions = StartActions()) }

    @Test
    fun settings() = check { SettingsScreen(state = SettingsUiState(), actions = SettingsActions()) }
}
