package moe.nikableh.censorka.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.export.ExportPreviewActions
import moe.nikableh.censorka.export.ExportPreviewScreen
import moe.nikableh.censorka.export.PreviewPicture
import moe.nikableh.censorka.render.ViewerPicture
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.export.ExportPreviewUiState
import moe.nikableh.censorka.ui.export.PreviewImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Export's full screen preview, frame DraftExportViewer, with the Result and with Original held, while the file encodes and when it fails. The
 * status bar is a black strip, since Robolectric has no insets. Recorded like ScreenshotTest.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ExportPreviewScreenshotTest(
    private val variant: ScreenshotTest.Variant,
) {
    @get:Rule
    val compose = createComposeRule()

    private val size = IntSize(EditorFixtures.imageSize.width, EditorFixtures.imageSize.height)
    private val ready = PreviewImage.Ready("/cache/exports/1/preview.jpg", size.width, size.height, bytes = 184_320)

    private fun picture(bitmap: ImageBitmap) = PreviewPicture.Shown(ViewerPicture(size, bitmap, baseSample = 1, patches = null))

    private fun shoot(
        name: String,
        state: ExportPreviewUiState,
        comparing: Boolean = false,
    ) {
        variant.qualifiers?.let(RuntimeEnvironment::setQualifiers)
        val result = picture(EditorFixtures.thumbnail(EditorFixtures.restoreDocument))
        val original = picture(EditorFixtures.photo().asImageBitmap())
        // The progress ring never stops, so the clock only moves when told to
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CensorkaTheme(darkTheme = variant.dark) {
                Column(Modifier.fillMaxSize().background(CensorkaTheme.colors.overlay.backdrop)) {
                    Spacer(Modifier.height(Sizes.statusBarInset))
                    ExportPreviewScreen(
                        state = state,
                        fileName = "image-7f3a.jpg",
                        comparing = comparing,
                        result = result,
                        original = original,
                        actions = ExportPreviewActions(),
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(SETTLE_MS)
        captureScreenRoboImage("src/test/screenshots/${name}_${variant.name.lowercase()}.png")
    }

    @Test
    fun result() = shoot("export_preview_result", ExportPreviewUiState(open = true, result = ready, original = ready))

    @Test
    fun original() = shoot("export_preview_original", ExportPreviewUiState(open = true, result = ready, original = ready), comparing = true)

    @Test
    fun encoding() = shoot("export_preview_encoding", ExportPreviewUiState(open = true))

    @Test
    fun failed() =
        shoot(
            "export_preview_failed",
            ExportPreviewUiState(open = true, result = PreviewImage.Failed(ExportFailure.NotEnoughMemory), original = ready),
        )

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotTest.Variant.entries.toList()

        private const val SETTLE_MS = 500L
    }
}
