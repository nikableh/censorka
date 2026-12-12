package moe.nikableh.censorka.export

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.data.export.ALBUM_FOLDER
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.export.ExportDialog
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.SaveToOption
import moe.nikableh.censorka.ui.start.DraftPreview
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screen calls each callback once per tap, the Save to sheet goes away on a pick, and Overwrite asks first. */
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
            onSaveClick = {
                calls += "save"
                val ready = state as ExportUiState.Ready
                // What ExportViewModel does: Overwrite asks before it writes, a copy saves straight away
                if (ready.overwrite) state = ready.copy(dialog = ExportDialog.OverwriteConfirm(ready.fileName))
            },
            onOverwriteConfirm = {
                calls += "confirm"
                state = (state as ExportUiState.Ready).copy(dialog = null)
            },
            onSaveToClick = { calls += "saveTo" },
            onSaveTargetSelect = { target ->
                calls += "target:$target"
                state = (state as ExportUiState.Ready).copy(saveTarget = target, dialog = null)
            },
            onDialogDismiss = {
                calls += "dismiss"
                state = (state as ExportUiState.Ready).copy(dialog = null)
            },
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
    fun pickingASaveToTargetClosesTheSheet() {
        show(ready(dialog = saveTo()))
        val sameFolder = text(R.string.settings_save_same_folder)
        compose.onNodeWithText("DCIM/Camera").assertExists()
        compose.onNodeWithText(sameFolder, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf("target:${SaveTarget.SameFolder}"), calls)
        compose.onNodeWithText(text(R.string.export_save_to_body)).assertDoesNotExist()
        // The row on the page now names the new target
        compose.onNodeWithText(sameFolder).assertExists()
    }

    @Test
    fun anUnavailableTargetCannotBePicked() {
        show(ready(dialog = saveTo(), sourceMimeType = "image/heic"))
        compose.onNodeWithText(text(R.string.settings_save_overwrite), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithText(context.getString(R.string.reason_overwrite_format_named, "HEIC"), substring = true).assertExists()
    }

    @Test
    fun overwriteAsksBeforeAnyWrite() {
        show(ready(overwrite = true, saveTarget = SaveTarget.Overwrite, formats = emptyList()))
        compose.onNodeWithText(text(R.string.export_overwrite)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("save"), calls)
        compose.onNodeWithText(text(R.string.overwrite_title)).assertExists()

        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("save", "dismiss"), calls)
        compose.onNodeWithText(text(R.string.overwrite_title)).assertDoesNotExist()

        compose.onNodeWithText(text(R.string.export_overwrite)).performClick()
        compose.waitForIdle()
        // The dialog's Overwrite, not the page's, which sits under the scrim
        compose.onAllNodesWithTextFirstInDialog(text(R.string.export_overwrite))
        assertEquals(listOf("save", "dismiss", "save", "confirm"), calls)
    }

    @Test
    fun aRefusedSaveShowsItsReason() {
        show(ready(save = Availability.Unavailable(UnavailableReason.ExportRunning)))
        compose.onNodeWithText(text(R.string.export_save_copy)).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.reason_export_running), substring = true).assertExists()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextFirstInDialog(label: String) {
        val nodes =
            onAllNodes(
                androidx.compose.ui.test
                    .hasText(label) and
                    androidx.compose.ui.test
                        .hasClickAction(),
            )
        // The dialog draws in its own window, which the test sees after the page's nodes
        nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
        waitForIdle()
    }

    private fun saveTo() =
        ExportDialog.SaveTo(
            listOf(
                SaveToOption(SaveTarget.Album, Availability.Available, ALBUM_FOLDER),
                SaveToOption(SaveTarget.SameFolder, Availability.Available, "DCIM/Camera"),
                SaveToOption(SaveTarget.Overwrite, Availability.Unavailable(UnavailableReason.OverwriteFormatNotWritable), null),
            ),
            SaveTarget.Album,
        )

    private fun ready(
        overwrite: Boolean = false,
        saveTarget: SaveTarget = SaveTarget.Album,
        formats: List<ExportFormat> = ExportFormat.entries,
        sourceMimeType: String? = "image/jpeg",
        save: Availability = Availability.Available,
        dialog: ExportDialog? = null,
    ) = ExportUiState.Ready(
        preview = DraftPreview(EditorFixtures.restoreDocument, "/draft/source"),
        fileName = if (overwrite) "IMG_0412.jpg" else "image-7f3a.jpg",
        overwrite = overwrite,
        hiddenLayerCount = 0,
        reviewLayerCount = 0,
        format = ExportFormat.Jpeg,
        formats = formats,
        quality = 90,
        saveTarget = saveTarget,
        sourceMimeType = sourceMimeType,
        save = save,
        share = Availability.Available,
        copy = Availability.Available,
        dialog = dialog,
    )
}
