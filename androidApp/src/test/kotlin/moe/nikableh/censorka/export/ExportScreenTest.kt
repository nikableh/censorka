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
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.start.DraftPreview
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
    fun aRefusedSaveShowsItsReason() {
        show(ready(save = Availability.Unavailable(UnavailableReason.ExportRunning)))
        compose.onNodeWithText(text(R.string.export_save_copy)).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.reason_export_running), substring = true).assertExists()
    }

    private fun ready(save: Availability = Availability.Available) =
        ExportUiState.Ready(
            preview = DraftPreview(EditorFixtures.restoreDocument, "/draft/source"),
            fileName = "image-7f3a.jpg",
            hiddenLayerCount = 0,
            reviewLayerCount = 0,
            format = ExportFormat.Jpeg,
            quality = 90,
            save = save,
            share = Availability.Available,
            copy = Availability.Available,
        )
}
