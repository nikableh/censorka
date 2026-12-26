package moe.nikableh.censorka.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import moe.nikableh.censorka.R
import moe.nikableh.censorka.about.AboutScreen
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.CropSide
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.TransformTab
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.editor.CanvasFit
import moe.nikableh.censorka.editor.CanvasViewState
import moe.nikableh.censorka.editor.EditorActions
import moe.nikableh.censorka.editor.EditorImages
import moe.nikableh.censorka.editor.EditorPixels
import moe.nikableh.censorka.editor.EditorScreen
import moe.nikableh.censorka.editor.RulerViewState
import moe.nikableh.censorka.settings.SettingsActions
import moe.nikableh.censorka.settings.SettingsScreen
import moe.nikableh.censorka.start.StartActions
import moe.nikableh.censorka.start.StartScreen
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.about.AboutUiState
import moe.nikableh.censorka.ui.editor.AddImageState
import moe.nikableh.censorka.ui.editor.CropState
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.FontListState
import moe.nikableh.censorka.ui.editor.FontSource
import moe.nikableh.censorka.ui.editor.RulerState
import moe.nikableh.censorka.ui.editor.SelectionState
import moe.nikableh.censorka.ui.editor.StylePick
import moe.nikableh.censorka.ui.editor.StyleTarget
import moe.nikableh.censorka.ui.editor.TextSheetState
import moe.nikableh.censorka.ui.editor.TextTab
import moe.nikableh.censorka.ui.editor.TransformMenu
import moe.nikableh.censorka.ui.editor.TypingState
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.settings.SettingsDialog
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
import kotlin.math.cos
import kotlin.math.sin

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
    fun startPasteRefused() {
        compose.mainClock.autoAdvance = false
        shoot("start_paste_refused", { StartContent(false) }) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            compose.onNodeWithText(context.getString(R.string.start_paste_image)).performClick()
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test
    fun startPasteRefusedWithDrafts() {
        compose.mainClock.autoAdvance = false
        shoot("start_paste_refused_drafts", { StartContent(false, StartFixtures.several, crash = true) }) {
            compose.onNodeWithText(string(R.string.start_paste_image)).performClick()
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test
    fun startOpening() = shoot("start_opening", { StartContent(true, opening = true) })

    @Test
    fun startOpeningWithDrafts() = shoot("start_opening_drafts", { StartContent(true, StartFixtures.several, opening = true) })

    @Test
    fun startDraft() = shoot("start_draft", { StartContent(true, StartFixtures.one) })

    @Test
    fun startDrafts() = shoot("start_drafts", { StartContent(true, StartFixtures.several) })

    @Test
    fun startManyDrafts() = shoot("start_drafts_many", { StartContent(true, StartFixtures.many) })

    @Test
    fun startManyDraftsScrolled() =
        shoot("start_drafts_many_scrolled", { StartContent(true, StartFixtures.many) }) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(StartFixtures.many.size + 1)
        }

    @Test
    fun startCrashDrafts() = shoot("start_crash_drafts", { StartContent(true, StartFixtures.several, crash = true) })

    @Test
    fun startDeletePhoto() = shoot("start_delete_photo", { StartContent(true, StartFixtures.photo, deletePhotoAsked = true) })

    private fun shootSwipe(
        name: String,
        dp: Int,
    ) = shoot(name, { StartContent(true, StartFixtures.several) }) {
        compose.onNodeWithText(layers(1), substring = true).performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop, 0f))
            repeat(10) { moveBy(Offset(dp.dp.toPx() / 10, 0f)) }
        }
        compose.waitForIdle()
    }

    @Test
    fun startSwipeHeld() = shootSwipe("start_swipe_held", 110)

    @Test
    fun startSwipeLoose() = shootSwipe("start_swipe_loose", 190)

    @Test
    fun startDraftsDeleted() {
        compose.mainClock.autoAdvance = false
        val message = UserMessage(MessageKey.DraftsDeleted, listOf("2"), action = MessageAction.Undo)
        shoot("start_drafts_deleted", { StartContent(true, StartFixtures.one, message) }) { compose.mainClock.advanceTimeBy(1_000) }
    }

    @Test
    fun startPasteRefusedOverAMessage() {
        compose.mainClock.autoAdvance = false
        val message = UserMessage(MessageKey.DraftsDeleted, listOf("2"), action = MessageAction.Undo)
        shoot("start_paste_refused_over_message", { StartContent(false, StartFixtures.one, message) }) {
            compose.mainClock.advanceTimeBy(1_000)
            compose.onNodeWithText(string(R.string.start_paste_image)).performClick()
            compose.mainClock.advanceTimeBy(500)
        }
    }

    @Test
    fun startDraftNotDeleted() {
        compose.mainClock.autoAdvance = false
        val message = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        shoot("start_draft_not_deleted", { StartContent(true, StartFixtures.one, message) }) { compose.mainClock.advanceTimeBy(1_000) }
    }

    @Test
    fun editor() =
        shoot("editor", { EditorContent(EditorFixtures.ready(EditorFixtures.idleHistory)) }) {
            compose.onNodeWithContentDescription(string(R.string.editor_redo)).performTouchInput { longClick() }
        }

    @Test
    fun editorUndone() {
        compose.mainClock.autoAdvance = false
        val painted = EditorFixtures.paintedHistory
        shoot("editor_undone", {
            EditorContent(
                EditorFixtures.ready(painted.undo(), currentLayer = EditorFixtures.paintedLayer, historyMove = painted.undoMove),
            )
        }) { compose.mainClock.advanceTimeBy(1_000) }
    }

    @Test
    fun editorCompare() =
        shoot("editor_compare", {
            EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, brush = FlatBrush, tool = EditorTool.Hand), comparing = true)
        })

    @Test
    fun editorHistory() =
        shoot("editor_history", { EditorContent(EditorFixtures.ready(EditorFixtures.history31, sheet = EditorSheet.History)) })

    @Test
    fun editorStyle() =
        shoot("editor_style", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.idleHistory,
                    sheet = EditorSheet.Style,
                    newLayerStyle = BlurStyle,
                    styleSheet = EditorFixtures.newLayersSheet(BlurStyle),
                ),
            )
        })

    @Test
    fun editorStyleShapes() =
        shoot("editor_style_shapes", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.idleHistory,
                    tool = EditorTool.Select,
                    sheet = EditorSheet.Style,
                    newLayerStyle = BlurStyle,
                    styleSheet = EditorFixtures.newLayersSheet(BlurStyle, target = StyleTarget.Shapes),
                ),
            )
        })

    @Test
    fun editorStyleLayer() = shoot("editor_style_layer", { RestyledLayer() })

    /** A common small phone, where the sheet leaves little room under the zoom chip, least in Russian. */
    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    fun editorStyleLayerShort() = shoot("editor_style_layer_short", { RestyledLayer() })

    @Composable
    private fun RestyledLayer() {
        val history = EditorFixtures.styledLayer
        EditorContent(
            EditorFixtures.ready(
                history,
                tool = EditorTool.Pointer,
                selection =
                    EditorFixtures.layerSelection(
                        history.document,
                        history.document.layers
                            .last()
                            .id,
                    ),
                sheet = EditorSheet.LayerStyle,
                styleSheet = EditorFixtures.newLayersSheet(BlurStyle, target = StyleTarget.Shapes),
            ),
        )
    }

    @Test
    fun editorStyleEraser() =
        shoot("editor_style_eraser", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.paintedHistory,
                    erasing = true,
                    sheet = EditorSheet.Style,
                    currentLayer = EditorFixtures.paintedLayer,
                    styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid(), target = StyleTarget.Eraser),
                ),
            )
        })

    @Test
    fun editorStyleColour() = shoot("editor_style_colour", { EditorContent(colourSheetState()) })

    @Test
    fun editorCustomColour() =
        shoot("editor_custom_colour", {
            EditorContent(
                colourSheetState().copy(
                    dialog = EditorDialog.CustomColour(currentRgb = 0x000000, text = "1C2B3A", confirm = Availability.Available),
                ),
            )
        })

    @Test
    fun editorStyleSmartFill() =
        shoot("editor_style_smart_fill", {
            val brush = Brush(caps = EndCaps.Flat)
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.idleHistory,
                    sheet = EditorSheet.Style,
                    brush = brush,
                    newLayerStyle = RedactionStyle.SmartFill,
                    styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.SmartFill, brush),
                ),
            )
        })

    @Test
    fun editorStyleLargestBrush() =
        shoot("editor_style_largest_brush", {
            val brush = Brush(Brush.sizeScale.max)
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.idleHistory,
                    sheet = EditorSheet.Style,
                    brush = brush,
                    newLayerStyle = RedactionStyle.SmartFill,
                    styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.SmartFill, brush),
                ),
            )
        })

    @Test
    fun editorMagnifier() =
        shoot("editor_magnifier", { EditorContent(EditorFixtures.ready(EditorFixtures.empty)) }) {
            // Frame 16 draws the stroke from the receipt's left edge up to the finger, which is still down
            compose.onRoot().performTouchInput {
                val path = listOf(84f to 384f, 110f to 372f, 132f to 364f, 152f to 346f, 172f to 334f, 189.7f to 318.9f)
                down(0, dp(path.first()))
                path.drop(1).forEach { moveTo(0, dp(it)) }
            }
        }

    /** The finger past the image's right edge, where the magnifier shows the editor's background. */
    @Test
    fun editorMagnifierEdge() =
        shoot("editor_magnifier_edge", { EditorContent(EditorFixtures.ready(EditorFixtures.empty)) }) {
            compose.onRoot().performTouchInput {
                down(0, dp(300f to 384f))
                moveTo(0, dp(372f to 400f))
            }
        }

    @Test
    fun editorEyedropper() =
        eyedropper("editor_eyedropper") {
            // The finger rests on the paper right of the lines, as frame 34 aims at the paper
            down(0, dp(264f to 404f))
            moveTo(0, dp(260f to 400f))
        }

    /** The finger at the image's bottom right corner, where the grid ends and the magnifier shows the editor's background. */
    @Test
    fun editorEyedropperEdge() =
        eyedropper("editor_eyedropper_edge") {
            down(0, dp(imageDp(350f to 470f)))
            moveTo(0, dp(imageDp(357f to 477f)))
        }

    /** A tap that found no blur or pixelate, as the strip says. */
    @Test
    fun editorStrengthPick() =
        shoot("editor_strength_pick", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.idleHistory,
                    sheet = EditorSheet.Style,
                    newLayerStyle = BlurStyle,
                    styleSheet = EditorFixtures.newLayersSheet(BlurStyle),
                    pick = StylePick.Strength(Availability.Unavailable(UnavailableReason.NoStrengthThere)),
                ),
            )
        })

    private fun eyedropper(
        name: String,
        gesture: TouchInjectionScope.() -> Unit,
    ) {
        val state =
            EditorFixtures.ready(
                EditorFixtures.twoLines,
                sheet = EditorSheet.Style,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
                pick = StylePick.Colour,
            )
        shoot(name, { EditorContent(state, pixels = EditorFixtures.pixels(state.document)) }) {
            compose.onRoot().performTouchInput(gesture)
        }
    }

    @Test
    fun editorrulerPlace() = shoot("editor_ruler_place", { EditorContent(rulerState(EditorFixtures.empty), ruler = rulerPlace()) })

    @Test
    fun editorRulerSnap() =
        shoot("editor_ruler_snap", { EditorContent(rulerState(EditorFixtures.empty), ruler = rulerPlace()) }) {
            // Frame 6: two fingers on the ruler twist it 32 degrees counterclockwise, which snaps to 30
            compose.onRoot().performTouchInput {
                val centre = imageDp(RULER_PLACE)
                down(0, dp(centre.first - TWIST_REACH to centre.second))
                down(1, dp(centre.first + TWIST_REACH to centre.second))
                for (step in 1..TWIST_STEPS) {
                    val radians = Math.toRadians(TWIST_DEGREES * step / TWIST_STEPS)
                    val dx = TWIST_REACH * cos(radians).toFloat()
                    val dy = TWIST_REACH * sin(radians).toFloat()
                    moveTo(0, dp(centre.first - dx to centre.second + dy))
                    moveTo(1, dp(centre.first + dx to centre.second - dy))
                }
            }
        }

    @Test
    fun editorrulerAtStroke() =
        shoot("editor_ruler_stroke", {
            EditorContent(rulerState(EditorFixtures.threeLines, angle = 30f), ruler = rulerAtStroke())
        }) {
            // Frame 7: the stroke starts free above the ruler, comes down to its edge and runs along it under the finger
            drag(
                listOf(
                    -34f to 112f,
                    -36f to 130f,
                    -28f to 148f,
                    -12f to 165f,
                    12f to 178f,
                    40f to 186f,
                    66f to 189f,
                    88f to 192f,
                    104f to 196f,
                ),
            )
        }

    @Test
    fun editorRulerAngle() =
        shoot("editor_ruler_angle", {
            EditorContent(
                rulerState(EditorFixtures.empty).copy(dialog = EditorDialog.RulerAngle(text = "30", confirm = Availability.Available)),
                ruler = rulerPlace(),
            )
        })

    @Test
    fun editorMatchAngle() =
        shoot("editor_match_angle", {
            EditorContent(rulerState(EditorFixtures.empty, matching = true), ruler = rulerPlace())
        }) {
            // Frame 38: down on the left end of a text line, the finger now at its right end
            compose.onRoot().performTouchInput {
                val from = imageDp(MATCH_FROM)
                val to = imageDp(MATCH_TO)
                down(0, dp(from))
                for (step in 1..TWIST_STEPS) {
                    val t = step / TWIST_STEPS.toFloat()
                    moveTo(0, dp(from.first + (to.first - from.first) * t to from.second + (to.second - from.second) * t))
                }
            }
        }

    @Test
    fun editorSelectDraw() =
        shoot("editor_select_draw", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fourLines,
                    tool = EditorTool.Select,
                    selection = SelectionState(shape = SelectionShape.Polygon),
                    magnifier = false,
                ),
            )
        }) {
            PolygonCorners.forEach { corner ->
                compose.onRoot().performTouchInput {
                    down(0, dp(imageDp(corner)))
                    up(0)
                }
            }
            compose.onRoot().performTouchInput { down(0, dp(imageDp(PolygonFinger))) }
        }

    @Test
    fun editorSelectSquare() =
        shoot("editor_select_square", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fourLines,
                    tool = EditorTool.Select,
                    selection = SelectionState(shape = SelectionShape.Rectangle, squareForms = setOf(SelectionShape.Rectangle)),
                    magnifier = false,
                ),
            )
        }) {
            // Square picked: the finger reaches further across than down, so the square takes the across distance
            compose.onRoot().performTouchInput {
                down(0, dp(imageDp(SquareFrom)))
                moveTo(0, dp(imageDp(SquareFrom.first + 60f to SquareFrom.second + 20f)))
                moveTo(0, dp(imageDp(SquareFrom.first + 120f to SquareFrom.second + 40f)))
            }
        }

    @Test
    fun editorCircleLayerSelect() =
        shoot("editor_circle_layer_select", {
            val document = EditorFixtures.circleLayer.document
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.circleLayer,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(document, document.layers.last().id),
                ),
            )
        })

    @Test
    fun editorPolygonCorners() =
        shoot("editor_polygon_corners", {
            val document = EditorFixtures.polygonLayer.document
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.polygonLayer,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(document, document.layers.last().id, corners = true, markedCorner = 2),
                ),
            )
        })

    @Test
    fun editorLayerSelect() =
        shoot("editor_layer_select", {
            val document = EditorFixtures.fiveLayers.document
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fiveLayers,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(document, document.layers[2].id),
                ),
            )
        })

    @Test
    fun editorGroupSelect() =
        shoot("editor_group_select", {
            val lines =
                EditorFixtures.fourLayers.document.layers
                    .take(3)
                    .map { it.id }
            EditorContent(
                EditorFixtures.ready(EditorFixtures.fourLayers, tool = EditorTool.Pointer, selection = SelectionState(group = lines)),
            )
        })

    @Test
    fun editorLayerSelectRuler() =
        shoot("editor_layer_select_ruler", {
            val document = EditorFixtures.fiveLayers.document
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fiveLayers,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(document, document.layers[2].id),
                    ruler = RulerState(isOn = true),
                ),
                ruler = rulerPlace(),
            )
        })

    @Test
    fun editorTransform() = shootTransform("editor_transform", TransformMenu(TransformTab.X))

    @Test
    fun editorTransformAngle() =
        shootTransform(
            "editor_transform_angle",
            TransformMenu(TransformTab.Angle, degrees = -12.5f, reset = Availability.Available),
            locks = setOf(TransformControl.Angle, TransformControl.Size),
        )

    @Test
    fun editorTransformSize() = shootTransform("editor_transform_size", TransformMenu(TransformTab.Size, reset = Availability.Available))

    @Test
    fun editorTransformWidth() =
        shootTransform("editor_transform_width", TransformMenu(TransformTab.Width, reset = Availability.Available), linked = false)

    private fun shootTransform(
        name: String,
        menu: TransformMenu,
        locks: Set<TransformControl> = emptySet(),
        linked: Boolean = true,
    ) = shoot(name, {
        val history = EditorFixtures.fiveLayers
        val document = history.document
        val selection = EditorFixtures.layerSelection(document, document.layers[2].id, transform = menu, locks = locks, linked = linked)
        EditorContent(EditorFixtures.ready(history, tool = EditorTool.Pointer, selection = selection))
    })

    /** A finger is moving the layer, so its frame is out of the way. */
    @Test
    fun editorLayerHeld() =
        shoot("editor_layer_held", {
            val document = EditorFixtures.fiveLayers.document
            val selection = EditorFixtures.layerSelection(document, document.layers[2].id)
            EditorContent(EditorFixtures.ready(EditorFixtures.fiveLayers, tool = EditorTool.Pointer, selection = selection))
        }) {
            compose.onRoot().performTouchInput {
                down(Offset(157.dp.toPx(), 437.dp.toPx()))
                repeat(10) { moveBy(Offset(1.dp.toPx(), 8.dp.toPx())) }
            }
        }

    @Test
    fun editorNewLayer() =
        shoot("editor_new_layer", {
            val ready = EditorFixtures.ready(EditorFixtures.paintedHistory, sheet = EditorSheet.Layers)
            EditorContent(ready.copy(addImage = AddImageState(open = Availability.Available, paste = Availability.Available)))
        }) {
            compose.onNodeWithText(string(R.string.editor_new_layer)).performClick()
        }

    @Test
    fun editorImageLayerSelect() = shoot("editor_image_layer_select", { EditorContent(imageLayerState(EditorTool.Pointer)) })

    @Test
    fun editorBrushOnAnImageLayer() = shoot("editor_brush_image_layer", { EditorContent(imageLayerState(EditorTool.Brush)) })

    @Test
    fun editorImageLayers() =
        shoot("editor_image_layers", {
            val picture =
                remember {
                    mapOf(
                        EditorFixtures.imageLayer.document.layers
                            .last()
                            .id to EditorFixtures.picture().asImageBitmap(),
                    )
                }
            EditorContent(imageLayerState(EditorTool.Pointer, EditorSheet.Layers), layerPictures = picture)
        })

    /** The image over the receipt is current, as right after it was added. */
    private fun imageLayerState(
        tool: EditorTool,
        sheet: EditorSheet? = null,
    ): EditorUiState.Ready {
        val history = EditorFixtures.imageLayer
        val id =
            history.document.layers
                .last()
                .id
        val selection = if (tool == EditorTool.Pointer) EditorFixtures.layerSelection(history.document, id) else SelectionState()
        return EditorFixtures.ready(history, tool = tool, sheet = sheet, currentLayer = id, selection = selection)
    }

    @Test
    fun editorTextTool() =
        shoot("editor_text_tool", { EditorContent(EditorFixtures.ready(EditorFixtures.fourLines, tool = EditorTool.Text)) })

    @Test
    fun editorTextSelect() = shoot("editor_text_select", { EditorContent(textLayerState()) })

    @Test
    fun editorTyping() = shoot("editor_typing", { EditorContent(typingState()) })

    @Test
    fun editorTextSheet() = shoot("editor_text_sheet", { EditorContent(textLayerState(EditorFixtures.textSheet())) })

    @Test
    fun editorTextSpacing() = shoot("editor_text_spacing", { EditorContent(textLayerState(EditorFixtures.textSheet(TextTab.Spacing))) })

    @Test
    fun editorTextColour() = shoot("editor_text_colour", { EditorContent(textLayerState(EditorFixtures.textSheet(TextTab.Colour))) })

    @Test
    fun editorTextOutline() = shoot("editor_text_outline", { EditorContent(textLayerState(EditorFixtures.textSheet(TextTab.Outline))) })

    @Test
    fun editorTextShadow() = shoot("editor_text_shadow", { EditorContent(textLayerState(EditorFixtures.textSheet(TextTab.Shadow))) })

    @Test
    fun editorTextBackground() =
        shoot("editor_text_background", { EditorContent(textLayerState(EditorFixtures.textSheet(TextTab.Background))) })

    @Test
    fun editorTextFonts() =
        shoot("editor_text_fonts", {
            EditorContent(textLayerState(EditorFixtures.textSheet(fonts = FontListState(FontSource.BuiltIn))))
        })

    @Test
    fun editorTextMyFonts() =
        shoot("editor_text_my_fonts", {
            EditorContent(textLayerState(EditorFixtures.textSheet(fonts = FontListState(FontSource.Added, added = emptyList()))))
        })

    @Test
    fun editorTextLayers() =
        shoot("editor_text_layers", {
            val id =
                EditorFixtures.textLayer.document.layers
                    .last()
                    .id
            val letters = remember { mapOf(id to EditorFixtures.textPicture().asImageBitmap()) }
            EditorContent(textLayerState(sheet = EditorSheet.Layers), layerPictures = letters)
        })

    /** The text over the receipt is selected, with [textSheet] open on it when there is one. */
    private fun textLayerState(
        textSheet: TextSheetState? = null,
        sheet: EditorSheet? = EditorSheet.Text.takeIf { textSheet != null },
    ): EditorUiState.Ready {
        val history = EditorFixtures.textLayer
        val id =
            history.document.layers
                .last()
                .id
        return EditorFixtures.ready(
            history,
            tool = EditorTool.Pointer,
            sheet = sheet,
            currentLayer = id,
            selection = EditorFixtures.layerSelection(history.document, id),
            textSheet = textSheet,
        )
    }

    /** The caret stands where the finger came down on the second line. */
    private fun typingState(): EditorUiState.Ready {
        val history = EditorFixtures.textLayer
        val layer = history.document.layers.last()
        val text = layer.shape as LayerShape.Text
        val frame = text.frame
        val tapped = Point(frame.center.x + frame.width / 2, frame.center.y + frame.height / 4)
        return EditorFixtures.ready(history, tool = EditorTool.Text, currentLayer = layer.id, typing = TypingState(text, tapped))
    }

    @Test
    fun editorBrushOnAShapeLayer() =
        shoot("editor_brush_shape_layer", {
            val history = EditorFixtures.fourLayers
            EditorContent(
                EditorFixtures.ready(
                    history,
                    currentLayer =
                        history.document.layers
                            .last()
                            .id,
                ),
            )
        })

    @Test
    fun editorEraser() =
        shoot("editor_eraser", {
            EditorContent(EditorFixtures.ready(EditorFixtures.erasedHistory, erasing = true, currentLayer = EditorFixtures.paintedLayer))
        })

    @Test
    fun editorEraserOnAShapeLayer() =
        shoot("editor_eraser_shape_layer", {
            val history = EditorFixtures.fourLayers
            val top = history.document.layers.last()
            EditorContent(EditorFixtures.ready(history, erasing = true, currentLayer = top.id))
        })

    @Test
    fun editorErasedLayers() =
        shoot("editor_erased_layers", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.erasedHistory,
                    sheet = EditorSheet.Layers,
                    erasing = true,
                    currentLayer = EditorFixtures.paintedLayer,
                ),
            )
        })

    @Test
    fun editorPaintingLayers() =
        shoot("editor_painting_layers", {
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.paintedHistory,
                    sheet = EditorSheet.Layers,
                    currentLayer = EditorFixtures.paintedLayer,
                ),
            )
        })

    @Test
    fun editorMergeLayers() =
        shoot("editor_merge_layers", {
            val history = EditorFixtures.touchingHistory
            val top = history.document.layers.last()
            EditorContent(EditorFixtures.ready(history, sheet = EditorSheet.Layers, currentLayer = top.id))
        })

    @Test
    fun editorMergedLayers() =
        shoot("editor_merged_layers", {
            val history = EditorFixtures.mergedHistory
            val top = history.document.layers.last()
            EditorContent(EditorFixtures.ready(history, sheet = EditorSheet.Layers, currentLayer = top.id))
        })

    @Test
    fun editorMergedLayerSelect() =
        shoot("editor_merged_layer_select", {
            val history = EditorFixtures.mergedHistory
            val top = history.document.layers.last()
            EditorContent(
                EditorFixtures.ready(
                    history,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(history.document, top.id),
                ),
            )
        })

    @Test
    fun editorPaintedLayerSelect() =
        shoot("editor_painted_layer_select", {
            val document = EditorFixtures.paintedHistory.document
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.paintedHistory,
                    tool = EditorTool.Pointer,
                    selection = EditorFixtures.layerSelection(document, EditorFixtures.paintedLayer),
                ),
            )
        })

    @Test
    fun editorLayers() =
        shoot("editor_layers", {
            val document = EditorFixtures.fiveLayers.document
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fiveLayers,
                    sheet = EditorSheet.Layers,
                    layersPanel = EditorFixtures.layersPanel(document, checked = setOf(document.layers[3].id, document.layers[2].id)),
                ),
            )
        })

    @Test
    fun editorLayerMenu() =
        shoot("editor_layer_menu", {
            val document = EditorFixtures.fiveLayers.document
            val faded = document.updateLayer(document.layers[3].id) { it.copy(previewOpacity = FRAME_OPACITY) }
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fiveLayers,
                    sheet = EditorSheet.Layers,
                    layersPanel = EditorFixtures.layersPanel(faded, checked = setOf(document.layers[3].id)),
                ),
            )
        }) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            compose
                .onNodeWithContentDescription(
                    context.getString(R.string.layers_row_more, context.getString(R.string.layer_stroke, 4)),
                ).performClick()
        }

    @Test
    fun editorLayerRename() =
        shoot("editor_layer_rename", {
            val document = EditorFixtures.fiveLayers.document
            val layer = document.layers[3]
            EditorContent(
                EditorFixtures.ready(
                    EditorFixtures.fiveLayers,
                    sheet = EditorSheet.Layers,
                    dialog = EditorDialog.RenameLayer(layer.id, layer.ref, "Account number"),
                    layersPanel = EditorFixtures.layersPanel(document, checked = setOf(layer.id)),
                ),
            )
        })

    @Test
    fun editorCrop() = shoot("editor_crop", { EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.crop)) })

    @Test
    fun editorCropSize() = shoot("editor_crop_size", { CropSizeContent(EditorDialog.CropSize(EditorFixtures.crop.edit)) })

    @Test
    fun editorCropSizeKept() =
        shoot("editor_crop_size_kept", {
            CropSizeContent(EditorDialog.CropSize(EditorFixtures.crop.edit.withAspect(AspectPreset.FourThree)).typed(CropSide.Width, "300"))
        })

    @Test
    fun editorCropSizeRefused() =
        shoot("editor_crop_size_refused", {
            CropSizeContent(EditorDialog.CropSize(EditorFixtures.crop.edit.straightened(-10f)).typed(CropSide.Width, "650"))
        })

    @Composable
    private fun CropSizeContent(dialog: EditorDialog.CropSize) =
        EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = CropState(dialog.edit), dialog = dialog))

    @Test
    fun editorCropTurned() =
        shoot("editor_crop_turned", { EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.cropTurned)) })

    /** Frame 12d: the magnifier over the top left corner while a finger brings it onto the receipt. */
    @Test
    fun editorCropCorners() =
        shoot(
            "editor_crop_corners",
            { EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.cropCorners)) },
        ) {
            val from =
                EditorFixtures.cropCorners.placing!!
                    .topLeft
            val to = EditorFixtures.receipt.topLeft
            val shown = cropCanvasPhoto()
            compose.onRoot().performTouchInput {
                down(0, shown(from))
                repeat(10) { moveTo(0, shown(from + (to - from).let { step -> Point(step.x * (it + 1) / 10, step.y * (it + 1) / 10) })) }
            }
        }

    /** The step before a finger is down, with all four knobs. */
    @Test
    fun editorCropCornersIdle() =
        shoot("editor_crop_corners_idle", {
            EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.cropCorners))
        })

    @Test
    fun editorCropFlat() =
        shoot("editor_crop_flat", {
            val images = remember { EditorFixtures.images(EditorFixtures.fourLayers.document, EditorFixtures.receipt) }
            EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.cropFlat), images = images)
        })

    /** Zoomed onto the frame's bottom right corner, so the handles of its two sides leave their middles. */
    @Test
    fun editorCropZoomed() =
        shoot("editor_crop_zoomed", { EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, crop = EditorFixtures.crop)) }) {
            compose.onRoot().performTouchInput {
                val at = percentOffset(0.866f, 0.632f)
                val spread = Offset(0f, 40f)
                down(0, at - spread)
                down(1, at + spread)
                repeat(10) {
                    updatePointerBy(0, Offset(-21f, -46f))
                    updatePointerBy(1, Offset(-21f, -34f))
                    move()
                }
                up(0)
                up(1)
            }
        }

    @Test
    fun editorRulerSnapMenu() =
        shoot("editor_ruler_snap_menu", { EditorContent(rulerState(EditorFixtures.empty), ruler = rulerPlace()) }) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            compose.onNodeWithContentDescription(context.getString(R.string.ruler_actions)).performClick()
            compose.onNodeWithText(context.getString(R.string.editor_snap_step)).performClick()
        }

    @Test
    fun editorRulerMenu() =
        shoot("editor_ruler_menu", { EditorContent(rulerState(EditorFixtures.empty), ruler = rulerPlace()) }) {
            val label = ApplicationProvider.getApplicationContext<Context>().getString(R.string.ruler_actions)
            compose.onNodeWithContentDescription(label).performClick()
        }

    @Test
    fun editorHand() =
        shoot("editor_hand", {
            EditorContent(EditorFixtures.ready(EditorFixtures.fourLayers, brush = FlatBrush, tool = EditorTool.Hand))
        })

    @Test
    fun startNoCamera() = shoot("start_no_camera", { StartContent(true, camera = false) })

    @Test
    fun startPhotoNotOpened() {
        compose.mainClock.autoAdvance = false
        val message = UserMessage(MessageKey.PhotoNotOpened, kind = MessageKind.Sticky, action = MessageAction.TryAgain)
        shoot("start_photo_not_opened", { StartContent(true, message = message) }) { compose.mainClock.advanceTimeBy(1_000) }
    }

    @Test
    fun startCrash() = shoot("start_crash", { StartContent(true, crash = true) })

    @Test
    fun settings() = shoot("settings", { SettingsContent(SettingsUiState()) })

    @Test
    fun settingsTheme() = shoot("settings_theme", { SettingsContent(SettingsUiState(dialog = SettingsDialog.Theme)) })

    @Test
    fun settingsSnapStep() = shoot("settings_snap", { SettingsContent(SettingsUiState(dialog = SettingsDialog.SnapStep)) })

    @Test
    fun settingsFormat() = shoot("settings_format", { SettingsContent(SettingsUiState(dialog = SettingsDialog.DefaultFormat)) })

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
        drafts: List<DraftRow> = emptyList(),
        message: UserMessage? = null,
        opening: Boolean = false,
        crash: Boolean = false,
        camera: Boolean = true,
        deletePhotoAsked: Boolean = false,
    ) {
        var refused by remember { mutableStateOf<UnavailableReason?>(null) }
        val openImage = if (opening) Availability.Unavailable(UnavailableReason.ImageOpening) else Availability.Available
        StartScreen(
            state =
                StartUiState(
                    pasteImage =
                        when {
                            opening -> Availability.Unavailable(UnavailableReason.ImageOpening)
                            paste -> Availability.Available
                            else -> Availability.Unavailable(UnavailableReason.ClipboardHasNoImage)
                        },
                    drafts = drafts,
                    refused = refused,
                    deletePhotoAsked = deletePhotoAsked,
                    userMessage = message,
                    openImage = openImage,
                    takePhoto = openImage.takeIf { camera },
                    crashCard = crash,
                ),
            actions =
                StartActions(
                    onPasteImageClick = { refused = UnavailableReason.ClipboardHasNoImage },
                    onRefusalShow = { refused = null },
                ),
            now = StartFixtures.NOW,
            thumbnail = { StartFixtures.thumbnail(it) },
        )
    }

    @Composable
    private fun EditorContent(
        state: EditorUiState.Ready,
        comparing: Boolean = false,
        pixels: EditorPixels = remember { EditorFixtures.pixels(state.document) },
        ruler: RulerViewState? = null,
        images: EditorImages = remember(state.document) { EditorFixtures.images(state.document) },
        view: CanvasViewState.() -> Unit = {},
        layerPictures: Map<LayerId, ImageBitmap> = emptyMap(),
    ) = EditorScreen(
        state = state,
        images = images,
        comparing = comparing,
        viewState = remember { CanvasViewState().apply(view) },
        actions = EditorActions(),
        pixels = pixels,
        rulerState = remember { ruler ?: RulerViewState() },
        layerPictures = layerPictures,
    )

    /** The ruler on at [angle], snapping at 15 degrees, as frames 5 to 7, 18, 37, 38 and 45 show it. */
    private fun rulerState(
        history: History,
        angle: Float = 0f,
        matching: Boolean = false,
    ) = EditorFixtures.ready(
        history,
        brush = if (history === EditorFixtures.empty) Brush() else LineBrush,
        ruler = RulerState(isOn = true, angleDegrees = angle, matchingAngle = matching),
        magnifier = false,
    )

    /** Frame 5's ruler centre, 179 and 318 into the 358 by 478 image, in output pixels. */
    private fun rulerPlace() = RulerViewState(Offset(RULER_PLACE.first * 2, RULER_PLACE.second * 2))

    /** Frame 7's ruler, with its upper edge just under the paper's fourth line of text. */
    private fun rulerAtStroke() = RulerViewState(EditorFixtures.paper(130f, 211.7f).let { Offset(it.x, it.y) })

    /** One finger down along [path] in the frames' paper coordinates, still down at the end. */
    private fun drag(path: List<Pair<Float, Float>>) {
        val points = path.map { (x, y) -> EditorFixtures.paper(x, y).let { imageDp(it.x / 2 to it.y / 2) } }
        compose.onRoot().performTouchInput {
            down(0, dp(points.first()))
            points.drop(1).forEach { moveTo(0, dp(it)) }
        }
    }

    /** Where the Corners step shows a photo pixel, between the bar's Close and the zoom chip of the panel. */
    private fun cropCanvasPhoto(): (Point) -> Offset {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithContentDescription(string(R.string.crop_corners_back)).fetchSemanticsNode().boundsInRoot
        val hint = compose.onNodeWithText(string(R.string.crop_corners_hint)).fetchSemanticsNode().boundsInRoot
        val canvas = Rect(0f, bar.bottom + 8 * DENSITY, root.width, hint.center.y - 28 * DENSITY).deflate(16 * DENSITY)
        val fit = CanvasFit.of(canvas, EditorFixtures.imageSize)
        return { CanvasViewState().outputToScreen(Offset(it.x, it.y), fit) }
    }

    /** A point in the frames' 358 by 478 image as screen dp, where the editor centres the image (from y 197). */
    private fun imageDp(point: Pair<Float, Float>) = (IMAGE_LEFT + point.first) to (IMAGE_TOP + point.second)

    /** Frame 32: solid black with a picked paper colour and a custom navy in the row. */
    private fun colourSheetState() =
        EditorFixtures.ready(
            EditorFixtures.idleHistory,
            sheet = EditorSheet.Style,
            styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
            recentColours = RecentColours,
        )

    /** Frame coordinates in dp, which include the 44 dp status bar, as pixels at xxhdpi. */
    private fun dp(point: Pair<Float, Float>) = Offset(point.first * DENSITY, point.second * DENSITY)

    private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun layers(count: Int) =
        ApplicationProvider.getApplicationContext<Context>().resources.getQuantityString(R.plurals.start_draft_layers, count, count)

    @Composable
    private fun SettingsContent(state: SettingsUiState) = SettingsScreen(state = state, actions = SettingsActions())

    @Composable
    private fun AboutContent(message: UserMessage?) =
        AboutScreen(
            state = AboutUiState(versionName = "1.0.0", commit = COMMIT, userMessage = message),
            onBack = {},
            onSourceCodeClick = {},
            onCommitClick = {},
            onPrivacyPolicyClick = {},
            onFeedbackClick = {},
            onUserMessageConsume = {},
        )

    companion object {
        private const val COMMIT = "3f9c2a1e"
        private val FlatBrush = Brush(caps = EndCaps.Flat)
        private val BlurStyle = RedactionStyle.Blur(strength = 0.6f)
        private val RecentColours = listOf(0xEDEBE3, 0x1C2B3A)
        private const val DENSITY = 3f
        private val LineBrush = Brush(sizePercent = 4f, caps = EndCaps.Flat)
        private const val IMAGE_LEFT = 16f
        private const val IMAGE_TOP = 197f
        private val RULER_PLACE = 179f to 318f
        private val MATCH_FROM = 85.5f to 246.1f
        private val MATCH_TO = 210.2f to 174.1f
        private const val TWIST_REACH = 70f
        private const val TWIST_DEGREES = 32.0
        private const val TWIST_STEPS = 8

        /** Frame 8's three placed polygon corners and the finger, in the frames' 358 by 478 image. */
        private val PolygonCorners = listOf(122.1f to 321.4f, 236.4f to 255.4f, 273.4f to 319.5f)
        private val PolygonFinger = 170f to 388.4f
        private val SquareFrom = 110f to 290f

        private const val FRAME_OPACITY = 0.4f

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = Variant.entries.map { arrayOf<Any>(it) }
    }
}
