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
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.export.ExportActions
import moe.nikableh.censorka.export.ExportScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.ExportWork
import moe.nikableh.censorka.ui.export.MetadataSummary
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Export's frames 13, 26 and 30 and a copy that runs, at 390 by 844 dp with the frames' status bar. Recorded like ScreenshotTest. */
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
    private fun Content(state: ExportUiState) {
        ExportScreen(state = state, thumbnail = thumbnail, actions = ExportActions())
    }

    @Test
    fun export() = shoot("export", ready(hiddenLayerCount = 1))

    @Test
    fun exportMetadataRemovedOpen() = shoot("export_removed_open", ExportFixtures.ready(hiddenLayerCount = 1, metadataRemovedOpen = true))

    @Test
    fun exportMetadataKept() =
        shoot("export_metadata_kept", ExportFixtures.ready(metadataRemovedOpen = true, metadata = allMetadata, keepMetadata = true))

    @Test
    fun exportHdrKept() =
        shoot(
            "export_hdr_kept",
            ExportFixtures.ready(metadataRemovedOpen = true, keepHdr = true, hdrSwitch = Availability.Available),
        )

    @Test
    fun exportHdrRefused() =
        shoot(
            "export_hdr_refused",
            ExportFixtures.ready(format = ExportFormat.Png, hdrSwitch = Availability.Unavailable(UnavailableReason.OnlyJpegKeepsHdr)),
        )

    @Test
    fun exportLocationHidden() =
        shoot(
            "export_location_hidden",
            ExportFixtures.ready(metadata = MetadataSummary(setOf(MetadataKind.Dates, MetadataKind.Camera), true)),
        )

    @Test
    fun exportNoMetadata() = shoot("export_no_metadata", ExportFixtures.ready(metadata = MetadataSummary()))

    @Test
    fun exportSaved() =
        shoot(
            "export_saved",
            ready(userMessage = UserMessage(MessageKey.SavedTo, listOf(ALBUM_FOLDER), action = MessageAction.Open)),
            waitForMessage = true,
        )

    @Test
    fun exportSaveFailed() =
        shoot(
            "export_save_failed",
            ready(userMessage = UserMessage(MessageKey.SaveFailed, kind = MessageKind.Sticky, reason = ExportFailure.StorageFull)),
            waitForMessage = true,
        )

    @Test
    fun exportCopying() =
        shoot(
            "export_copying",
            Availability.Unavailable(UnavailableReason.ExportRunning).let { running ->
                ready().copy(save = running, share = running, copy = running, home = running, working = ExportWork.Copying)
            },
            waitForMessage = true,
        )

    private fun ready(
        hiddenLayerCount: Int = 0,
        userMessage: UserMessage? = null,
    ) = ExportFixtures.ready(hiddenLayerCount, userMessage = userMessage)

    private val allMetadata = MetadataSummary(MetadataKind.entries.toSet(), losingFormats = setOf(ExportFormat.Jpeg))

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotTest.Variant.entries.toList()

        private const val MESSAGE_SETTLE_MS = 1_000L
    }
}
