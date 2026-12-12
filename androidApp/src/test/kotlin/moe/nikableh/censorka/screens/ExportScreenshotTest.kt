package moe.nikableh.censorka.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import moe.nikableh.censorka.data.export.ALBUM_FOLDER
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.export.ExportActions
import moe.nikableh.censorka.export.ExportScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.export.ExportDialog
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.SaveToOption
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Export's frames 13, 24 to 27, 30 and 47, at 390 by 844 dp with the frames' status bar. Recorded like ScreenshotTest. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ExportScreenshotTest(
    private val variant: ScreenshotTest.Variant,
) {
    @get:Rule
    val compose = createComposeRule()

    private val thumbnail by lazy { EditorFixtures.thumbnail(EditorFixtures.restoreDocument) }

    private fun shoot(
        name: String,
        state: ExportUiState,
        waitForMessage: Boolean = false,
    ) {
        if (waitForMessage) compose.mainClock.autoAdvance = false
        variant.qualifiers?.let(RuntimeEnvironment::setQualifiers)
        compose.setContent {
            CensorkaTheme(darkTheme = variant.dark) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    Content(state)
                }
            }
        }
        if (waitForMessage) compose.mainClock.advanceTimeBy(MESSAGE_SETTLE_MS)
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/${name}_${variant.name.lowercase()}.png")
    }

    @Composable
    private fun Content(state: ExportUiState) = ExportScreen(state = state, thumbnail = thumbnail, actions = ExportActions())

    @Test
    fun export() = shoot("export", ready(hiddenLayerCount = 1))

    @Test
    fun exportTemplateReview() = shoot("export_review", ready(reviewLayerCount = 4))

    @Test
    fun exportSaveTo() =
        shoot(
            "export_save_to",
            ready(
                sourceMimeType = "image/heic",
                dialog =
                    ExportDialog.SaveTo(
                        listOf(
                            SaveToOption(SaveTarget.Album, Availability.Available, ALBUM_FOLDER),
                            SaveToOption(SaveTarget.SameFolder, Availability.Available, "DCIM/Camera"),
                            SaveToOption(
                                SaveTarget.Overwrite,
                                Availability.Unavailable(UnavailableReason.OverwriteFormatNotWritable),
                                null,
                            ),
                        ),
                        SaveTarget.Album,
                    ),
            ),
        )

    @Test
    fun exportOverwrite() =
        shoot(
            "export_overwrite",
            ready(
                fileName = "IMG_0412.jpg",
                overwrite = true,
                formats = emptyList(),
                saveTarget = SaveTarget.Overwrite,
                dialog = ExportDialog.OverwriteConfirm("IMG_0412.jpg"),
            ),
        )

    @Test
    fun exportSaved() =
        shoot(
            "export_saved",
            ready(
                saveTarget = SaveTarget.SameFolder,
                userMessage = UserMessage(MessageKey.SavedNextToOriginal, listOf("DCIM/Camera"), action = MessageAction.Open),
            ),
            waitForMessage = true,
        )

    @Test
    fun exportSavedToAlbumInstead() =
        shoot(
            "export_fallback",
            ready(
                saveTarget = SaveTarget.SameFolder,
                userMessage =
                    UserMessage(
                        MessageKey.SavedToAlbumInstead,
                        listOf(ALBUM_FOLDER),
                        kind = MessageKind.Sticky,
                        action = MessageAction.Open,
                    ),
            ),
            waitForMessage = true,
        )

    @Test
    fun exportSaveFailed() =
        shoot(
            "export_save_failed",
            ready(userMessage = UserMessage(MessageKey.SaveFailed, kind = MessageKind.Sticky, reason = ExportFailure.StorageFull)),
            waitForMessage = true,
        )

    private fun ready(
        fileName: String? = "image-7f3a.jpg",
        overwrite: Boolean = false,
        hiddenLayerCount: Int = 0,
        reviewLayerCount: Int = 0,
        formats: List<ExportFormat> = ExportFormat.entries,
        saveTarget: SaveTarget = SaveTarget.Album,
        sourceMimeType: String? = "image/jpeg",
        dialog: ExportDialog? = null,
        userMessage: UserMessage? = null,
    ) = ExportUiState.Ready(
        preview = DraftPreview(EditorFixtures.restoreDocument, "/draft/source"),
        fileName = fileName,
        overwrite = overwrite,
        hiddenLayerCount = hiddenLayerCount,
        reviewLayerCount = reviewLayerCount,
        format = ExportFormat.Jpeg,
        formats = formats,
        quality = 90,
        saveTarget = saveTarget,
        sourceMimeType = sourceMimeType,
        save = Availability.Available,
        share = Availability.Available,
        copy = Availability.Available,
        dialog = dialog,
        userMessage = userMessage,
    )

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotTest.Variant.entries.toList()

        private const val MESSAGE_SETTLE_MS = 1_000L
    }
}
