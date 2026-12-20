package moe.nikableh.censorka.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.RedactionStyle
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
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.StyleSheetState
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

/** A tablet, a common phone on its side and the narrowest window that still gets the side panel. Recorded like ScreenshotTest. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WideScreenshotTest(
    private val window: Window,
) {
    enum class Window(
        val qualifiers: String,
        val dark: Boolean = false,
    ) {
        Tablet("w1280dp-h800dp-xhdpi"),
        TabletDark("w1280dp-h800dp-night-xhdpi", dark = true),
        Landscape("w844dp-h390dp-xhdpi"),
        Smallest("ru-w786dp-h360dp-xhdpi"),
    }

    @get:Rule
    val compose = createComposeRule()

    private fun shoot(
        name: String,
        content: @Composable () -> Unit,
    ) {
        RuntimeEnvironment.setQualifiers(window.qualifiers)
        compose.setContent { CensorkaTheme(darkTheme = window.dark, content = content) }
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/wide_${name}_${window.name.lowercase()}.png")
    }

    private fun editor(
        name: String,
        state: EditorUiState.Ready,
        comparing: Boolean = false,
        view: CanvasViewState.() -> Unit = {},
    ) = shoot(name) {
        EditorScreen(
            state = state,
            images = remember { EditorFixtures.images(state.document) },
            comparing = comparing,
            viewState = remember { CanvasViewState().apply(view) },
            actions = EditorActions(),
            layout = WindowLayout.Wide,
        )
    }

    @Test
    fun editorLayers() = editor("editor", EditorFixtures.ready(EditorFixtures.fourLayers))

    /** The panel beside the canvas marks the open layer while the brush row says where the next stroke goes. */
    @Test
    fun editorPainting() =
        editor("editor_painting", EditorFixtures.ready(EditorFixtures.paintedHistory, currentLayer = EditorFixtures.paintedLayer))

    /** Zoomed and turned, so the zoom chip is near its widest beside the Original pill. */
    @Test
    fun editorCompare() =
        editor("editor_compare", EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.None), comparing = true) {
            transformBy(Offset.Zero, Offset.Zero, zoomChange = 16f, rotationChange = -120f)
        }

    @Test
    fun editorStyle() =
        editor(
            "editor_style",
            EditorFixtures.ready(
                EditorFixtures.fourLayers,
                sheet = EditorSheet.Style,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
            ),
        )

    @Test
    fun editorCrop() = editor("editor_crop", EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.crop))

    @Test
    fun start() =
        shoot("start") {
            StartScreen(StartUiState(pasteImage = Availability.Available, draftCard = DraftCard.Restore(layerCount = 3)), StartActions())
        }

    @Test
    fun settings() = shoot("settings") { SettingsScreen(SettingsUiState(), SettingsActions()) }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun windows() = Window.entries.map { arrayOf<Any>(it) }
    }
}
