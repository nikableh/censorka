package moe.nikableh.censorka.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import moe.nikableh.censorka.R
import moe.nikableh.censorka.about.AboutScreen
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.editor.CanvasViewState
import moe.nikableh.censorka.editor.EditorActions
import moe.nikableh.censorka.editor.EditorScreen
import moe.nikableh.censorka.settings.SettingsActions
import moe.nikableh.censorka.settings.SettingsScreen
import moe.nikableh.censorka.start.StartActions
import moe.nikableh.censorka.start.StartScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.about.AboutUiState
import moe.nikableh.censorka.ui.editor.BrushState
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.settings.SettingsDialog
import moe.nikableh.censorka.ui.settings.SettingsUiState
import moe.nikableh.censorka.ui.start.DraftCard
import moe.nikableh.censorka.ui.start.StartUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screens at the frames' 390 by 844 dp, with the frames' 44 dp status bar drawn in.
 * Record with `-Proborazzi.test.record=true`, then compare each image to its frame by eye.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ScreenshotTest(
    private val variant: Variant,
) {
    enum class Variant(
        val qualifiers: String?,
        val dark: Boolean,
    ) {
        Light(null, false),
        Dark("+night", true),
        Russian("+ru", false),
    }

    @get:Rule
    val compose = createComposeRule()

    private fun shoot(
        name: String,
        content: @Composable () -> Unit,
        before: () -> Unit = {},
    ) {
        variant.qualifiers?.let(RuntimeEnvironment::setQualifiers)
        compose.setContent {
            CensorkaTheme(darkTheme = variant.dark) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    content()
                }
            }
        }
        before()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/${name}_${variant.name.lowercase()}.png")
    }

    @Test
    fun startWithPaste() = shoot("start_paste", { StartContent(true) })

    @Test
    fun startWithoutPaste() = shoot("start", { StartContent(false) })

    @Test
    fun startOpening() = shoot("start_opening", { StartContent(true, opening = true) })

    @Test
    fun startRestore() =
        shoot("start_restore", {
            StartContent(true, DraftCard.Restore(layerCount = 3), thumbnail = EditorFixtures.thumbnail(EditorFixtures.restoreDocument))
        })

    @Test
    fun editor() =
        shoot("editor", { EditorContent(EditorFixtures.ready(EditorFixtures.idleHistory)) }) {
            compose.onNodeWithContentDescription(string(R.string.editor_redo)).performTouchInput { longClick() }
        }

    @Test
    fun editorCompare() =
        shoot("editor_compare", {
            EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, brush = SquareBrush), comparing = true)
        })

    @Test
    fun editorHistory() =
        shoot("editor_history", { EditorContent(EditorFixtures.ready(EditorFixtures.history31, sheet = EditorSheet.History)) })

    @Test
    fun editorCloseConfirm() =
        shoot("editor_close_confirm", {
            EditorContent(
                EditorFixtures.ready(EditorFixtures.fourLayers, dialog = EditorDialog.CloseConfirm(layerCount = 4), brush = SquareBrush),
            )
        })

    @Test
    fun startRestoreFailed() = shoot("start_restore_failed", { StartContent(true, DraftCard.Damaged) })

    @Test
    fun startDraftNotDeleted() {
        compose.mainClock.autoAdvance = false
        val message = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        shoot("start_draft_not_deleted", { StartContent(true, DraftCard.Restore(layerCount = 1), message) }) {
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test
    fun settings() = shoot("settings", { SettingsContent(SettingsUiState()) })

    @Test
    fun settingsEnd() =
        shoot("settings_end", { SettingsContent(SettingsUiState()) }) {
            val label = ApplicationProvider.getApplicationContext<Context>().getString(R.string.settings_no_network_supporting)
            compose.onNodeWithText(label).performScrollTo()
            compose.onRoot().performTouchInput { swipeUp() }
        }

    @Test
    fun settingsTheme() = shoot("settings_theme", { SettingsContent(SettingsUiState(dialog = SettingsDialog.Theme)) })

    @Test
    fun settingsSnapStep() = shoot("settings_snap", { SettingsContent(SettingsUiState(dialog = SettingsDialog.SnapStep)) })

    @Test
    fun settingsFormat() = shoot("settings_format", { SettingsContent(SettingsUiState(dialog = SettingsDialog.DefaultFormat)) })

    @Test
    fun settingsSaveTo() =
        shoot("settings_save", {
            SettingsContent(SettingsUiState(settings = Settings(), dialog = SettingsDialog.SaveTarget))
        })

    @Test
    fun settingsNotSaved() {
        compose.mainClock.autoAdvance = false
        val message = UserMessage(MessageKey.SettingsNotSaved, kind = MessageKind.Sticky)
        shoot("settings_not_saved", { SettingsContent(SettingsUiState(userMessage = message)) }) {
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test
    fun about() = shoot("about", { AboutContent(null) })

    @Test
    fun aboutCopied() {
        compose.mainClock.autoAdvance = false
        shoot("about_copied", { AboutContent(UserMessage(MessageKey.CommitCopied, listOf(COMMIT))) }) {
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Composable
    private fun StartContent(
        paste: Boolean,
        card: DraftCard? = null,
        message: UserMessage? = null,
        thumbnail: ImageBitmap? = null,
        opening: Boolean = false,
    ) {
        StartScreen(
            state =
                StartUiState(
                    showPasteImage = paste,
                    draftCard = card,
                    userMessage = message,
                    openImage =
                        if (opening) Availability.Unavailable(UnavailableReason.ImageOpening) else Availability.Available,
                ),
            actions = StartActions(),
            restoreThumbnail = thumbnail,
        )
    }

    @Composable
    private fun EditorContent(
        state: EditorUiState.Ready,
        comparing: Boolean = false,
    ) = EditorScreen(
        state = state,
        images = remember(state.document) { EditorFixtures.images(state.document) },
        comparing = comparing,
        viewState = remember { CanvasViewState() },
        actions = EditorActions(),
    )

    private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Composable
    private fun SettingsContent(state: SettingsUiState) = SettingsScreen(state = state, actions = SettingsActions())

    @Composable
    private fun AboutContent(message: UserMessage?) =
        AboutScreen(
            state = AboutUiState(versionName = "1.0.0", commit = COMMIT, userMessage = message),
            onBack = {},
            onSourceCodeClick = {},
            onCommitClick = {},
            onFeedbackClick = {},
            onUserMessageConsume = {},
        )

    companion object {
        private const val COMMIT = "3f9c2a1e"
        private val SquareBrush = BrushState(tip = TipShape.Square)

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = Variant.entries.map { arrayOf<Any>(it) }
    }
}
