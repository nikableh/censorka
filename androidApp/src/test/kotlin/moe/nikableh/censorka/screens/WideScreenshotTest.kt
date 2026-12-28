package moe.nikableh.censorka.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.TransformTab
import moe.nikableh.censorka.editor.CanvasViewState
import moe.nikableh.censorka.editor.EditorActions
import moe.nikableh.censorka.editor.EditorScreen
import moe.nikableh.censorka.export.ExportActions
import moe.nikableh.censorka.export.ExportScreen
import moe.nikableh.censorka.settings.SettingsActions
import moe.nikableh.censorka.settings.SettingsScreen
import moe.nikableh.censorka.start.StartActions
import moe.nikableh.censorka.start.StartScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.StyleTarget
import moe.nikableh.censorka.ui.editor.TransformMenu
import moe.nikableh.censorka.ui.editor.TypingState
import moe.nikableh.censorka.ui.settings.SettingsUiState
import moe.nikableh.censorka.ui.start.DraftRow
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
        before: () -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        RuntimeEnvironment.setQualifiers(window.qualifiers)
        compose.setContent { CensorkaTheme(darkTheme = window.dark, content = content) }
        before()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/wide_${name}_${window.name.lowercase()}.png")
    }

    private fun editor(
        name: String,
        state: EditorUiState.Ready,
        comparing: Boolean = false,
        before: () -> Unit = {},
        view: CanvasViewState.() -> Unit = {},
    ) = shoot(name, before) {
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

    /** The panel beside the canvas marks the current layer, which the brush row does not name. */
    @Test
    fun editorPainting() =
        editor("editor_painting", EditorFixtures.ready(EditorFixtures.paintedHistory, currentLayer = EditorFixtures.paintedLayer))

    /** The toast is centred over the brush's bar, which is right of the toolbar. */
    @Test
    fun editorUndone() {
        compose.mainClock.autoAdvance = false
        val painted = EditorFixtures.paintedHistory
        editor(
            "editor_undone",
            EditorFixtures.ready(painted.undo(), currentLayer = EditorFixtures.paintedLayer, historyMove = painted.undoMove),
            before = { compose.mainClock.advanceTimeBy(1_000) },
        )
    }

    @Test
    fun editorEraserWithTheRuler() =
        editor(
            "editor_eraser_ruler",
            EditorFixtures.ready(
                EditorFixtures.erasedHistory,
                erasing = true,
                ruler = RulerState(isOn = true),
                currentLayer = EditorFixtures.paintedLayer,
            ),
        )

    /** The bar says why the brush draws nothing here, with New layer as the way on. */
    @Test
    fun editorRefused() {
        val history = EditorFixtures.fourLayers
        editor(
            "editor_refused",
            EditorFixtures.ready(
                history,
                currentLayer =
                    history.document.layers
                        .last()
                        .id,
            ),
        )
    }

    @Test
    fun editorEraserRefusedWithTheRuler() {
        val history = EditorFixtures.fourLayers
        editor(
            "editor_eraser_refused",
            EditorFixtures.ready(
                history,
                erasing = true,
                ruler = RulerState(isOn = true),
                currentLayer =
                    history.document.layers
                        .last()
                        .id,
            ),
        )
    }

    /** The options of a tool other than the brush float with no bar under them. */
    @Test
    fun editorLayer() {
        val document = EditorFixtures.fourLayers.document
        editor(
            "editor_layer",
            EditorFixtures.ready(
                EditorFixtures.fourLayers,
                tool = EditorTool.Pointer,
                ruler = RulerState(isOn = true),
                selection = EditorFixtures.layerSelection(document, document.layers.last().id),
            ),
        )
    }

    /** Change style takes the side panel and leaves the shape in view. */
    @Test
    fun editorLayerStyle() {
        val document = EditorFixtures.fourLayers.document
        editor(
            "editor_layer_style",
            EditorFixtures.ready(
                EditorFixtures.fourLayers,
                tool = EditorTool.Pointer,
                selection = EditorFixtures.layerSelection(document, document.layers.last().id),
                sheet = EditorSheet.LayerStyle,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.SmartFill, target = StyleTarget.Shapes),
            ),
        )
    }

    /** The Text sheet takes the side panel. */
    @Test
    fun editorTextSheet() {
        val document = EditorFixtures.textLayer.document
        editor(
            "editor_text_sheet",
            EditorFixtures.ready(
                EditorFixtures.textLayer,
                tool = EditorTool.Pointer,
                selection = EditorFixtures.layerSelection(document, document.layers.last().id),
                sheet = EditorSheet.Text,
                textSheet = EditorFixtures.textSheet(),
            ),
        )
    }

    /** With no keyboard on the screen the bar stands at the bottom edge. */
    @Test
    fun editorTyping() {
        val layer =
            EditorFixtures.textLayer.document.layers
                .last()
        val text = layer.shape as LayerShape.Text
        editor(
            "editor_typing",
            EditorFixtures.ready(
                EditorFixtures.textLayer,
                tool = EditorTool.Text,
                currentLayer = layer.id,
                typing = TypingState(text, text.frame.center),
            ),
        )
    }

    /** The transform menu floats as a card over the options row. */
    @Test
    fun editorTransform() {
        val document = EditorFixtures.fourLayers.document
        val selection = EditorFixtures.layerSelection(document, document.layers.last().id, transform = TransformMenu(TransformTab.Width))
        editor("editor_transform", EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Pointer, selection = selection))
    }

    /** The shapes scroll beside the pinned buttons, with the shade on the chips and not on the image. */
    @Test
    fun editorSelect() =
        editor(
            "editor_select",
            EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Select, ruler = RulerState(isOn = true)),
        )

    /** Zoomed and turned, so the zoom chip is near its widest beside the Original pill. */
    @Test
    fun editorCompare() =
        editor("editor_compare", EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Hand), comparing = true) {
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
    fun editorCropCorners() =
        editor("editor_crop_corners", EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.cropCorners))

    @Test
    fun editorCrop() = editor("editor_crop", EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.crop))

    @Test
    fun start() = start("start", emptyList())

    @Test
    fun startDrafts() = start("start_drafts", StartFixtures.several)

    /** The buttons' bar reaches both edges of the window. */
    @Test
    fun startManyDrafts() = start("start_drafts_many", StartFixtures.many)

    @Test
    fun export() =
        shoot("export") {
            ExportScreen(
                ExportFixtures.ready(hiddenLayerCount = 1),
                thumbnail = null,
                actions = ExportActions(),
                result = ExportFixtures.result(),
            )
        }

    private fun start(
        name: String,
        drafts: List<DraftRow>,
    ) = shoot(name) {
        val state =
            StartUiState(
                pasteImage = Availability.Available,
                takePhoto = Availability.Available,
                drafts = drafts,
            )
        StartScreen(state, StartActions(), now = StartFixtures.NOW, thumbnail = { StartFixtures.thumbnail(it) })
    }

    @Test
    fun settings() = shoot("settings") { SettingsScreen(SettingsUiState(), SettingsActions()) }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun windows() = Window.entries.map { arrayOf<Any>(it) }
    }
}
