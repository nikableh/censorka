package moe.nikableh.censorka.export

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.screens.ExportFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.export.ExportUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screen calls each callback once per tap, and a refused save says why. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ExportScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var state by mutableStateOf<ExportUiState>(ExportUiState.Loading)
    private val calls = mutableListOf<String>()

    private val actions =
        ExportActions(
            onSaveClick = { calls += "save" },
            onFormatSelect = { calls += "format:$it" },
            onPreviewClick = { calls += "preview" },
            onAlwaysRemovedToggle = { calls += "removed" },
        )

    private fun show(initial: ExportUiState.Ready) {
        state = initial
        compose.setContent { CensorkaTheme(darkTheme = false) { ExportScreen(state, thumbnail = null, actions = actions) } }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun saveCopyCallsTheViewModelOnce() {
        show(ready())
        compose.onNodeWithText(text(R.string.export_save_copy)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("save"), calls)
    }

    @Test
    fun pickingAFormatCallsTheViewModelOnce() {
        show(ready())
        compose.onNodeWithText(text(R.string.settings_format_webp)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("format:${ExportFormat.Webp}"), calls)
    }

    @Test
    fun thePreviewRowOpensThePreview() {
        show(ready())
        compose.onNodeWithText(text(R.string.export_preview_row)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("preview"), calls)
    }

    @Test
    fun alwaysRemovedFoldsWithItsStateSaid() {
        show(ready())
        val title = compose.onNodeWithText(text(R.string.export_always_removed))
        title.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.state_collapsed)))
        title.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
        compose.onNodeWithText(text(R.string.export_removed_maker_notes)).assertDoesNotExist()
        compose
            .onNodeWithText(
                context.resources.getQuantityString(R.plurals.export_removed_summary, 6, "Location, camera, dates", 6),
            ).assertExists()
        title.performClick()
        compose.waitForIdle()
        assertEquals(listOf("removed"), calls)

        state = ExportFixtures.ready(alwaysRemovedOpen = true)
        compose.waitForIdle()
        title.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.state_expanded)))
        title.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
        compose.onNodeWithText(text(R.string.export_removed_maker_notes)).assertExists()
    }

    @Test
    fun aRefusedSaveSaysWhyOnTapWithoutALineUnderTheButtons() {
        show(ready(save = Availability.Unavailable(UnavailableReason.ExportRunning)))
        val reason = text(R.string.reason_export_running)
        val save = compose.onNode(hasClickAction() and hasText(text(R.string.export_save_copy)))
        save.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, reason))
        compose.onNodeWithText(reason).assertDoesNotExist()

        save.performClick()
        compose.onNodeWithText(reason).assertExists()
    }

    private fun ready(save: Availability = Availability.Available) = ExportFixtures.ready(save = save)
}
