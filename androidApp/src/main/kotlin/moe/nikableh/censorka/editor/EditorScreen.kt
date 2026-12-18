package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerStroke
import moe.nikableh.censorka.domain.geometry.SNAP_DISTANCE_DP
import moe.nikableh.censorka.domain.geometry.Segment
import moe.nikableh.censorka.domain.geometry.SnapTargets
import moe.nikableh.censorka.domain.geometry.matchMinDistance
import moe.nikableh.censorka.domain.geometry.matchRulerAngle
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.rulerStroke
import moe.nikableh.censorka.domain.geometry.snapTargets
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RedactionStrength
import moe.nikableh.censorka.domain.render.latestRenders
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.SideToolbarSpace
import moe.nikableh.censorka.ui.WideTopBarWidth
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** The editor's two bitmaps in the output frame. [original] has no layers and shows while compare is held. */
class EditorImages(
    val original: ImageBitmap,
    val redacted: ImageBitmap,
    /** The preview without the selected layer [withoutLayerId], which a drag of that layer draws over. */
    val withoutLayer: ImageBitmap? = null,
    val withoutLayerId: LayerId? = null,
    /** The image with its layers in the source frame, which crop turns and flips without a new render. */
    val cropSource: ImageBitmap? = null,
)

/** Callbacks of the editor screen. */
data class EditorActions(
    val onCloseClick: () -> Unit = {},
    val onExportClick: () -> Unit = {},
    val onUndoClick: () -> Unit = {},
    val onRedoClick: () -> Unit = {},
    val onHistoryClick: () -> Unit = {},
    val onHistoryStepClick: (Int) -> Unit = {},
    val onSheetDismiss: () -> Unit = {},
    val onSnapToLayersClick: () -> Unit = {},
    val onCloseConfirm: () -> Unit = {},
    val onDialogDismiss: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
    val onUserMessageAction: () -> Unit = {},
    val onCompareChange: (Boolean) -> Unit = {},
    /** Back from the failed state, where there is no draft to close. */
    val onLeave: () -> Unit = {},
    val onBrushStep: (larger: Boolean) -> Unit = {},
    val onStyleClick: () -> Unit = {},
    /** A one finger stroke ended. Points are in source pixels, [viewScale] in dp per source pixel. */
    val onStrokeDrawn: (points: List<Point>, viewScale: Float) -> Unit = { _, _ -> },
    val style: StyleSheetActions = StyleSheetActions(),
    val onColourPick: (Int) -> Unit = {},
    val onColourPickCancel: () -> Unit = {},
    val onDialogTextChange: (String) -> Unit = {},
    val onDialogConfirm: () -> Unit = {},
    val ruler: RulerActions = RulerActions(),
    val onToolSelect: (EditorTool) -> Unit = {},
    val onLayersClick: () -> Unit = {},
    val selection: SelectionActions = SelectionActions(),
    val layers: LayerActions = LayerActions(),
    val templates: TemplateActions = TemplateActions(),
    val crop: CropActions = CropActions(),
)

/** Callbacks of the Select tool and of gestures on layers, frames 8 to 10. Points are in source pixels, [viewScale] values in dp per source pixel. */
data class SelectionActions(
    val onShapeSelect: (SelectionShape) -> Unit = {},
    /** An area was drawn out or a polygon closed. It becomes a region layer. */
    val onRegionDraw: (RegionPrimitive) -> Unit = {},
    val onImageTap: (point: Point, viewScale: Float) -> Unit = { _, _ -> },
    /** A move or resize ended. Called once per gesture. */
    val onLayerChange: (LayerId, LayerShape) -> Unit = { _, _ -> },
)

/** Callbacks on layers from the options row, the adjust panel, the layers sheet and its row menu, frames 10, 11, 19 and 20. */
data class LayerActions(
    val onStyleClick: (LayerId) -> Unit = {},
    val onAdjustClick: () -> Unit = {},
    /** Pixels in the image as shown. */
    val onNudge: (Point) -> Unit = {},
    /** A held arrow key repeats. */
    val onNudgeRepeat: (Point) -> Unit = {},
    val onGrowClick: () -> Unit = {},
    val onShrinkClick: () -> Unit = {},
    val onGrowStepClick: () -> Unit = {},
    val onDuplicateClick: (LayerId) -> Unit = {},
    val onHiddenToggle: (LayerId) -> Unit = {},
    val onLockedToggle: (LayerId) -> Unit = {},
    val onDeleteClick: (LayerId) -> Unit = {},
    /** The slider was released, 0 to 1. */
    val onOpacityChange: (LayerId, Float) -> Unit = { _, _ -> },
    val onRenameClick: (LayerId) -> Unit = {},
    val onCheck: (LayerId) -> Unit = {},
    /** [index] counts from the bottom layer. */
    val onReorder: (LayerId, index: Int) -> Unit = { _, _ -> },
    val onCheckedDeleteClick: () -> Unit = {},
    val onSaveTemplateClick: () -> Unit = {},
)

/** The options row and adjust panel callbacks for the layer [id]. */
fun LayerActions.forLayer(id: LayerId): LayerOptionsActions =
    LayerOptionsActions(
        onStyleClick = { onStyleClick(id) },
        onAdjustClick = onAdjustClick,
        onDuplicateClick = { onDuplicateClick(id) },
        onHiddenToggle = { onHiddenToggle(id) },
        onDeleteClick = { onDeleteClick(id) },
        onNudge = onNudge,
        onGrowClick = onGrowClick,
        onShrinkClick = onShrinkClick,
        onGrowStepClick = onGrowStepClick,
        onOpacityChange = { onOpacityChange(id, it) },
    )

/** Callbacks of the ruler, frames 5 to 7, 37, 38 and 45. */
data class RulerActions(
    val onToggle: () -> Unit = {},
    /** A twist or handle drag ended at this angle. */
    val onRotate: (Float) -> Unit = {},
    val onAngleClick: () -> Unit = {},
    val onReset: () -> Unit = {},
    /** Null is Off. */
    val onSnapStepSelect: (Int?) -> Unit = {},
    val onMatchAngleClick: () -> Unit = {},
    val onMatchAngleFinish: (from: Point, to: Point, viewScale: Float) -> Unit = { _, _, _ -> },
    val onMatchAngleCancel: () -> Unit = {},
)

/** Reads what the user sees at full resolution for one eyedropper session. */
fun interface EyedropperReads {
    /** What the user sees inside [rect]. Null when it cannot be read. */
    suspend fun region(rect: PixelRect): Pixels?
}

/** Pixels the editor needs off the main thread, from the open image's renderer and sampler. */
interface EditorPixels {
    /**
     * Reads for one eyedropper session. They may keep a render of a large blur to cut later patches from, so a new
     * session starts each time picking starts and the old one is dropped with its memory.
     */
    fun eyedropperReads(): EyedropperReads

    /**
     * [redacted] under the blur or pixelate of [style] for a stroke [strokeWidth] source pixels wide, which a stroke in
     * progress shows inside its path. [previewScale] is preview pixels per source pixel.
     */
    suspend fun brushEffect(
        redacted: ImageBitmap,
        style: RedactionStyle,
        strokeWidth: Float,
        previewScale: Float,
    ): ImageBitmap?

    /**
     * [area] of what [brushEffect] makes, in [redacted]'s pixels, rendered on its own so it takes milliseconds.
     * [screenStep] is preview pixels per screen pixel, so the patch need not be finer than the screen.
     */
    suspend fun brushPatch(
        redacted: ImageBitmap,
        style: RedactionStyle,
        strokeWidth: Float,
        previewScale: Float,
        area: PixelRect,
        screenStep: Float,
    ): EffectPatch?

    /** Reads nothing, for previews. */
    object None : EditorPixels {
        override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

        override suspend fun brushEffect(
            redacted: ImageBitmap,
            style: RedactionStyle,
            strokeWidth: Float,
            previewScale: Float,
        ): ImageBitmap? = null

        override suspend fun brushPatch(
            redacted: ImageBitmap,
            style: RedactionStyle,
            strokeWidth: Float,
            previewScale: Float,
            area: PixelRect,
            screenStep: Float,
        ): EffectPatch? = null
    }
}

// Where frame 2 puts the chrome, measured from the top and bottom insets rather than the screen edges.
private val ZoomChipTop = Layout.editorZoomChipY - Layout.editorTopBarY
private val ImageAreaTop = ZoomChipTop + Sizes.control + Spacing.s8
private val OptionsGap = Layout.editorToolbarY - Layout.editorOptionsY - Sizes.control
private val ImageAreaBottom = Sizes.bar + OptionsGap + Sizes.control + Spacing.s8

// A wide window has the zoom chip in the top bar and the toolbar at the left, so the image starts and ends closer
private val WideImageAreaTop = Spacing.s8 + Sizes.controlLarge + Spacing.s8
private val WideImageAreaBottom = Sizes.control + Spacing.s8

// The widest reading, at 1600% and turned past 100 degrees
private val ZoomChipRoom = Sizes.controlLarge * 3

/** How a wide window's chrome fits next to its side panel. */
private data class WideChrome(
    /** The window is too short for the toolbar between the top bar and the bottom edge, so the bar starts beside it. */
    val toolbarBesideBar: Boolean,
    /** The top bar has room for the zoom chip. Without it the chip floats under the bar, over the image's corner. */
    val zoomInBar: Boolean,
) {
    companion object {
        fun of(
            width: Dp,
            height: Dp,
        ): WideChrome {
            val beside = height < SideToolbarLength + (WideImageAreaTop + Spacing.s8) * 2
            val barWidth = width - Layout.screenMargin - if (beside) SideToolbarSpace else Layout.screenMargin
            return WideChrome(toolbarBesideBar = beside, zoomInBar = barWidth >= WideTopBarWidth + ZoomChipRoom)
        }
    }
}

/**
 * Frames 2 to 11, 16 to 20, 31 to 39 and 45. One finger draws with the brush, draws an area with Select, moves a
 * selected layer, aims the eyedropper or measures match angle, or with no tool pans. Two move the view or turn the
 * ruler. Only the pointer selects a layer, by a tap. [comparing] is the Original button or Space held, which shows the
 * original only while no tool, sheet or dialog is open. Crop replaces the canvas and chrome with frame 12 until Apply
 * or Cancel.
 * Frames 21 to 23, 40 and 41 offer, apply and manage templates.
 *
 * A wide [layout] has no frame. The toolbar stands at the left, and the sheets' content fills a panel at the right that
 * shows the layers whenever no other sheet is open.
 */
@Composable
fun EditorScreen(
    state: EditorUiState,
    images: EditorImages?,
    comparing: Boolean,
    viewState: CanvasViewState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    toolState: CanvasToolState = remember { CanvasToolState() },
    pixels: EditorPixels = EditorPixels.None,
    rulerState: RulerViewState = remember { RulerViewState() },
    editState: CanvasEditState = remember { CanvasEditState() },
    layout: WindowLayout = WindowLayout.Phone,
) {
    val wide = layout == WindowLayout.Wide
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? EditorUiState.Ready
    // The sheet is its own window, so the image under it learns its height from here
    var styleSheetHeight by remember { mutableIntStateOf(0) }
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    MessageEffect(
        message = ready?.userMessage,
        hostState = snackbar,
        onConsume = actions.onUserMessageShown,
        onAction = actions.onUserMessageAction,
    )
    // On a phone these sheets are their own windows over this one and template messages arrive while they are open, so
    // they host the snackbar
    val sheetHostsMessages =
        !wide && ready != null && !ready.pickingColour && (ready.sheet == EditorSheet.Templates || ready.sheet == EditorSheet.Layers)
    val keys = Modifier.editorKeys(ready, actions, onLockedNudge = { editState.lockedDrag = true })
    Box(modifier = modifier.fillMaxSize().then(keys).background(CensorkaTheme.colors.canvas)) {
        when (state) {
            EditorUiState.Loading -> {
                Unit
            }

            is EditorUiState.Failed -> {
                FailedContent(text = state.reason.text(), onBack = actions.onLeave)
            }

            is EditorUiState.Ready if state.crop != null -> {
                state.crop?.let { crop ->
                    CropContent(
                        crop = crop,
                        imageSize = state.document.imageSize,
                        source = images?.cropSource,
                        actions = actions.crop,
                        hapticTick = state.hapticTickOnSnap,
                        wide = wide,
                    )
                }
                ReadyDialogs(state, actions)
            }

            is EditorUiState.Ready -> {
                // Derived, so a hold that never saw its release cannot leave the original on screen once a tool, sheet
                // or dialog takes over. A wide window keeps its sheet in the side panel beside a usable canvas
                val comparing =
                    comparing && state.tool == EditorTool.None && (wide || state.sheet == null) && state.dialog == null
                Row {
                    // A zoomed image and the loupe stop at the panel
                    Box(Modifier.weight(1f).fillMaxHeight().then(if (wide) Modifier.clipToBounds() else Modifier)) {
                        ReadyEditor(
                            state = state,
                            images = images,
                            comparing = comparing,
                            viewState = viewState,
                            toolState = toolState,
                            pixels = pixels,
                            rulerState = rulerState,
                            editState = editState,
                            actions = actions,
                            wide = wide,
                            styleSheetHeight = styleSheetHeight,
                        )
                        if (wide) MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
                    }
                    ReadySheets(
                        state = state,
                        original = images?.original,
                        showHint = !hintDismissed,
                        onHintDismiss = { hintDismissed = true },
                        actions = actions,
                        snackbar = snackbar,
                        wide = wide,
                        onStyleSheetHeightChange = { styleSheetHeight = it },
                    )
                }
                ReadyDialogs(state, actions)
            }
        }
        val besidePanel = wide && ready != null && ready.crop == null
        if (!sheetHostsMessages && !besidePanel) MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** The image with its chrome, without the sheets. It may be narrower than the window, and all its places are its own. */
@Composable
private fun ReadyEditor(
    state: EditorUiState.Ready,
    images: EditorImages?,
    comparing: Boolean,
    viewState: CanvasViewState,
    toolState: CanvasToolState,
    pixels: EditorPixels,
    rulerState: RulerViewState,
    editState: CanvasEditState,
    actions: EditorActions,
    wide: Boolean,
    styleSheetHeight: Int,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val bars = WindowInsets.barsAndCutout
        val top = (if (wide) bars else WindowInsets.statusBars).getTop(density)
        val bottomInset =
            maxOf(WindowInsets.navigationBars.getBottom(density).toFloat(), with(density) { Sizes.bottomInset.toPx() })
        val chrome =
            if (wide) {
                WideChrome.of(
                    maxWidth - with(density) { bars.getLeft(density, direction).toDp() },
                    maxHeight - with(density) { top.toDp() },
                )
            } else {
                null
            }
        val margin = with(density) { Layout.screenMargin.toPx() }
        val width = with(density) { maxWidth.toPx() }
        val height = with(density) { maxHeight.toPx() }
        val area =
            if (wide) {
                Rect(
                    left = bars.getLeft(density, direction) + with(density) { SideToolbarSpace.toPx() },
                    top = top + with(density) { WideImageAreaTop.toPx() },
                    right = width - margin,
                    bottom = height - bottomInset - with(density) { WideImageAreaBottom.toPx() },
                )
            } else {
                Rect(
                    left = margin + WindowInsets.navigationBars.getLeft(density, direction),
                    top = top + with(density) { ImageAreaTop.toPx() },
                    right = width - margin - WindowInsets.navigationBars.getRight(density, direction),
                    bottom = height - bottomInset - with(density) { ImageAreaBottom.toPx() },
                )
            }
        // Null until the sheet has been measured. A panel covers none of the image
        val brushPreviewArea =
            when {
                state.sheet != EditorSheet.Style -> null
                wide -> area
                styleSheetHeight == 0 -> null
                else -> area.copy(top = top.toFloat(), bottom = minOf(area.bottom, height - styleSheetHeight).coerceAtLeast(top.toFloat()))
            }
        ReadyCanvas(
            state = state,
            images = images,
            comparing = comparing,
            area = area,
            brushPreviewArea = brushPreviewArea,
            loupeTop = top.toFloat(),
            viewState = viewState,
            toolState = toolState,
            pixels = pixels,
            rulerState = rulerState,
            editState = editState,
            actions = actions,
        )
        val fit = CanvasFit.of(area, outputSize(state.document.imageSize, state.document.transform))
        val matchAngle = liveMatchAngle(state, rulerState, viewState, fit)
        val onRulerReset = actions.ruler.onReset
        val chromeActions =
            actions.copy(
                ruler =
                    actions.ruler.copy(
                        onReset = {
                            rulerState.centre = viewState.screenToOutput(area.center, fit)
                            onRulerReset()
                        },
                    ),
            )
        ReadyChrome(
            state = state,
            comparing = comparing,
            viewState = viewState,
            rulerState = rulerState,
            editState = editState,
            matchAngle = matchAngle,
            actions = chromeActions,
            wide = chrome,
        )
    }
}

/** The canvas, the stroke or aim in progress, the ruler and the loupe over it. */
@Composable
private fun ReadyCanvas(
    state: EditorUiState.Ready,
    images: EditorImages?,
    comparing: Boolean,
    area: Rect,
    brushPreviewArea: Rect?,
    loupeTop: Float,
    viewState: CanvasViewState,
    toolState: CanvasToolState,
    pixels: EditorPixels,
    rulerState: RulerViewState,
    editState: CanvasEditState,
    actions: EditorActions,
) {
    val document = state.document
    val image = if (comparing) images?.original else images?.redacted
    val outputSize = outputSize(document.imageSize, document.transform)
    val fit = CanvasFit.of(area, outputSize)
    val density = LocalDensity.current.density
    // Compare shows the original alone, and the eyedropper and crop have the canvas to themselves
    val rulerShown = state.ruler.isOn && state.crop == null && !comparing && !state.pickingColour
    val matching = rulerShown && state.ruler.matchingAngle
    val tool =
        when {
            state.pickingColour -> CanvasTool.Eyedropper
            matching -> CanvasTool.MatchAngle
            state.crop != null -> CanvasTool.None
            state.tool == EditorTool.Brush -> CanvasTool.Brush
            state.tool == EditorTool.Select -> CanvasTool.Select
            state.tool == EditorTool.Pointer -> CanvasTool.Pointer
            else -> CanvasTool.View
        }
    LaunchedEffect(state.tool, state.selection.shape) {
        editState.polygon.clear()
        editState.clearDrag()
    }
    val rulerFrame = if (rulerShown && !matching) rulerFrame(state, fit, viewState, actions.ruler.onRotate) else null
    val targets =
        remember(document, state.snapToLayers) { if (state.snapToLayers) snapTargets(document, exclude = null) else SnapTargets.None }
    val lock: (List<Point>) -> List<Point> =
        if (rulerFrame == null) {
            { it }
        } else {
            { points -> lockToRuler(points, state, targets, viewState.screenScale(fit) / density).points }
        }
    val screenScale = viewState.screenScale(fit)
    val brushWidth = state.brush.imageWidth(document.imageSize)
    val outputToScreen = viewState.outputToScreenMatrix(fit)
    val previewAt =
        if (brushPreviewArea != null && brushPreviewShows(tool, busy = toolState.drawing || editState.dragging || comparing)) {
            val shown = outputToScreen.map(Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat()))
            brushPreviewCentre(
                free = brushPreviewArea,
                image = shown,
                markSize = brushWidth * screenScale,
                margin = Spacing.s16.value * density,
                chrome = area.top,
            )
        } else {
            null
        }
    val mark =
        previewAt?.let { at ->
            val reach = brushWidth * screenScale / 2 + (Strokes.overlayKeyline + Strokes.hairline).value * density
            Matrix(outputToScreen.values.copyOf()).apply { invert() }.map(Rect(at - Offset(reach, reach), at + Offset(reach, reach)))
        }
    // Blur and pixelate measure an area by its shorter side, as the renderer does, so the live area matches it on lift
    val drawnArea = editState.shownArea ?: editState.committedArea?.area
    val effectWidth =
        drawnArea
            ?.takeIf { tool == CanvasTool.Select }
            ?.let { RedactionStrength.referenceSize(LayerShape.Region(listOf(RegionPart(CombineOp.Add, it)))) }
            ?.takeIf { it > 0f } ?: brushWidth
    val paints = rememberBrushPaints(state, images, effectWidth, pixels, mark, screenScale)
    if (state.pickingColour) EyedropperSampling(document.imageSize, toolState, pixels, actions.onColourPick)
    val sourceToScreen = sourceToScreenMatrix(viewState, fit, document.imageSize, document.transform)
    val edits =
        if (tool == CanvasTool.Select || tool == CanvasTool.Pointer) {
            CanvasEdits(
                state = state,
                editState = editState,
                viewScale = screenScale / density,
                density = density,
                sourceToScreen = sourceToScreen,
                actions = actions,
                image = images?.redacted,
            )
        } else {
            null
        }
    if (tool != CanvasTool.None) {
        val reach = with(LocalDensity.current) { Sizes.touchTarget.toPx() / 2 }
        val maxExcluded = with(LocalDensity.current) { MaxExcludedHeight.toPx() }
        BackGestureExclusions {
            val output = Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat())
            listOf(imageExclusion(viewState.outputToScreenMatrix(fit).map(output), area, reach, maxExcluded))
        }
    }
    ViewTurnTicks(state.hapticTickOnSnap, viewState)
    EditorCanvas(
        image = image,
        imageSize = document.imageSize,
        transform = document.transform,
        area = area,
        viewState = viewState,
        toolState = toolState,
        tool = tool,
        brush = state.brush,
        livePaint = paints.live,
        onStrokeDraw = actions.onStrokeDrawn,
        onAimLift = { toolState.pendingPick = it },
        rulerState = rulerState,
        ruler = rulerFrame,
        lock = lock,
        onMatchFinish = actions.ruler.onMatchAngleFinish,
        edits = edits,
        editState = editState,
        modifier = Modifier.fillMaxSize(),
    )
    if (!comparing && !state.pickingColour) {
        EditOverlay(
            document = document,
            selection = state.selection,
            editState = editState,
            images = images,
            areaPaint = paints.live,
            sourceToScreen = sourceToScreen,
            outputToScreen = viewState.outputToScreenMatrix(fit),
            outputSize = outputSize,
            screenScale = screenScale,
            density = density,
        )
        GuideTicks(state.hapticTickOnSnap, editState.guides)
    }
    if (previewAt != null) {
        val centre = viewState.screenToSource(previewAt, fit, document.imageSize, document.transform)
        BrushSizePreview(
            centre = centre,
            look = StrokeLook(brushWidth, state.brush.caps, paints.preview.resolve(listOf(centre), document.imageSize, document.transform)),
            sourceToScreen = sourceToScreen,
            screenScale = screenScale,
            outputSize = outputSize,
            outputToScreen = outputToScreen,
        )
    }
    val loupeShown = state.loupe && toolState.drawing && !state.pickingColour
    val raw = toolState.livePoints.toList()
    val locked = if (rulerFrame == null || raw.isEmpty()) null else lockToRuler(raw, state, targets, screenScale / density)
    if (rulerFrame != null) {
        RulerOverlay(
            rulerState = rulerState,
            frame = rulerFrame,
            toolState = toolState,
            locked = locked,
            sourceToScreen = sourceToScreen,
        )
        SnapTicks(state.hapticTickOnSnap, rulerState, locked)
    }
    if (matching) {
        rulerState.match?.let { drag ->
            MatchAngleOverlay(drag = drag, angle = liveMatchAngle(state, rulerState, viewState, fit)?.toFloat())
        }
    }
    LaunchedEffect(matching) { if (!matching) rulerState.cancelMatch() }
    val touch = toolState.touch ?: return
    if (state.pickingColour) {
        EyedropperLoupe(
            touch = touch,
            top = loupeTop,
            patch = toolState.patch,
            pixel = toolState.aimPixel,
            sourceToScreen = sourceToScreen,
            screenScale = screenScale,
        )
    } else if (loupeShown) {
        BrushLoupe(
            focus = locked?.finger?.let { sourceToScreen.map(Offset(it.x, it.y)) } ?: touch,
            top = loupeTop,
            brushScreenWidth = brushWidth * screenScale,
            drawScene = {
                drawScene(
                    image = image,
                    outputSize = outputSize,
                    imageSize = document.imageSize,
                    transform = document.transform,
                    fit = fit,
                    viewState = viewState,
                    toolState = toolState,
                    look = { points ->
                        StrokeLook(brushWidth, state.brush.caps, paints.live.resolveForLoupe(points), ruler = rulerFrame != null)
                    },
                    lock = lock,
                )
            },
        )
    }
}

/** The whole angle a match angle lift would set now, or null with no drag or points too close to measure. */
@Composable
private fun liveMatchAngle(
    state: EditorUiState.Ready,
    rulerState: RulerViewState,
    viewState: CanvasViewState,
    fit: CanvasFit,
): Int? {
    val drag = rulerState.match ?: return null
    val viewScale = viewState.screenScale(fit) / LocalDensity.current.density
    val document = state.document
    return matchRulerAngle(drag.from, drag.to, document.imageSize, document.transform, matchMinDistance(viewScale))
        ?.roundToInt()
        ?.rem(HALF_TURN)
}

/** The ruler's sizes and current angle for the canvas gestures. */
@Composable
private fun rulerFrame(
    state: EditorUiState.Ready,
    fit: CanvasFit,
    viewState: CanvasViewState,
    onRotate: (Float) -> Unit,
): RulerFrame {
    val density = LocalDensity.current
    return with(density) {
        RulerFrame(
            fit = fit,
            view = viewState,
            angle = state.ruler.angleDegrees,
            step = state.ruler.activeSnapStep,
            halfHeight = Sizes.bar.toPx() / 2,
            controlReach = Sizes.touchTarget.toPx() / 2,
            handleAlong = OneOffSizes.rulerHandleAlong.toPx(),
            onRotated = onRotate,
        )
    }
}

/** The stroke as the ruler draws it, with its ends snapped to other layers while snap to layers is on. */
private fun lockToRuler(
    points: List<Point>,
    state: EditorUiState.Ready,
    targets: SnapTargets,
    viewScale: Float,
): RulerStroke =
    rulerStroke(
        points = points,
        rulerDegrees = state.ruler.angleDegrees,
        imageSize = state.document.imageSize,
        transform = state.document.transform,
        targets = targets,
        tolerance = if (viewScale > 0f) SNAP_DISTANCE_DP / viewScale else 0f,
    )

/** A haptic tick when two fingers turn the view onto 0, read from [CanvasViewState.detentLandings]. */
@Composable
private fun ViewTurnTicks(
    enabled: Boolean,
    viewState: CanvasViewState,
) {
    val haptics = LocalHapticFeedback.current
    val currentEnabled by rememberUpdatedState(enabled)
    LaunchedEffect(viewState) {
        snapshotFlow { viewState.detentLandings }.drop(1).collect {
            if (currentEnabled) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
}

/**
 * The haptic tick of frames 6 and 18, driven from state: the twist's shown angle moving onto another step, or a
 * live bar end landing on a snap target it was not on.
 */
@Composable
private fun SnapTicks(
    enabled: Boolean,
    rulerState: RulerViewState,
    locked: RulerStroke?,
) {
    val haptics = LocalHapticFeedback.current
    val currentEnabled by rememberUpdatedState(enabled)
    val guides = locked?.guides.orEmpty()
    var lastGuides by remember { mutableStateOf(emptyList<Segment>()) }
    LaunchedEffect(guides) {
        // Leaving a target changes the guides too, but only landing on one ticks
        if (guides.any { it !in lastGuides } && currentEnabled) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        lastGuides = guides
    }
    LaunchedEffect(rulerState) {
        var previous: Float? = null
        snapshotFlow { rulerState.twist }.collect { twist ->
            val step = twist?.step
            if (twist == null || step == null) {
                previous = null
            } else if (!twist.turned) {
                // Before the slop the ruler keeps its unsnapped angle, so small moves under it must not tick
                previous = twist.from
            } else {
                if (previous != null && twist.shown != previous && currentEnabled) {
                    haptics.performHapticFeedback(
                        if (step < FINE_STEP) HapticFeedbackType.SegmentFrequentTick else HapticFeedbackType.SegmentTick,
                    )
                }
                previous = twist.shown
            }
        }
    }
}

/**
 * A patch reaches past the mark's box by its width over this on each side. So the mark can grow by a quarter octave
 * while the size slider moves, and the patch keeps showing until the next one lands.
 */
private const val PATCH_REACH = 8f

/** The paint a stroke in progress shows, and the one the brush size preview shows. */
private class BrushPaints(
    val live: LivePaint,
    val preview: LivePaint,
)

/**
 * The paints of a new stroke and of the brush size preview. Blur and pixelate need an effect image of the whole
 * preview, made off the main thread for the style and for the stroke width rounded to quarter octaves, so zooming does
 * not remake it on every frame. That takes hundreds of milliseconds, so the size preview also gets a patch round
 * [mark], its box in the output frame, which takes milliseconds. [screenScale] is screen pixels per source
 * pixel.
 */
@Composable
private fun rememberBrushPaints(
    state: EditorUiState.Ready,
    images: EditorImages?,
    brushWidth: Float,
    pixels: EditorPixels,
    mark: Rect?,
    screenScale: Float,
): BrushPaints {
    val style = state.newLayerStyle
    val stand = CensorkaTheme.colors.overlay.inkSoft
    val effectStyle = style.takeIf { it is RedactionStyle.Blur || it is RedactionStyle.Pixelate }
    val redacted = images?.redacted
    val outputWidth = outputSize(state.document.imageSize, state.document.transform).width
    val wanted =
        effectStyle?.let { kind ->
            redacted?.let { EffectInput(it, kind, quarterOctave(brushWidth), outputWidth, state.document.transform) }
        }
    // Whichever of the whole effect and the patch was asked for later is the one to show
    val generations = remember { intArrayOf(0) }
    val generation = remember(wanted) { ++generations[0] }
    val request = wanted?.let { EffectRequest(it, generation) }
    val currentRequest by rememberUpdatedState(request)
    var whole by remember { mutableStateOf<MadeEffect?>(null) }
    var patch by remember { mutableStateOf<MadeEffect?>(null) }
    // A new width or strength lets a started effect land, so the size preview follows a slider rather than waiting for
    // it to stop. A new preview or kind cancels it. Either way the last effect stays until the next one lands
    LaunchedEffect(pixels) {
        val finishes = sameSourceAsBefore()
        snapshotFlow { currentRequest }
            .latestRenders({ finishes(it?.input) }) { asked ->
                asked?.let { (input) ->
                    pixels
                        .brushEffect(
                            input.redacted,
                            input.style,
                            input.width,
                            input.previewScale,
                        )?.let { MadeEffect(it, input, asked.generation) }
                }
            }.collect { whole = it }
    }
    val frame = wanted?.frame
    val needed = mark?.let { wanted?.previewArea(it) }
    val reach = mark?.let { wanted?.previewArea(it.inflate(it.width / PATCH_REACH)) }
    val covered = patch?.takeIf { it.frame == frame && needed != null && it.area?.contains(needed) == true }
    val patchRequest =
        if (request == null || reach == null || whole?.generation == generation || covered?.generation == generation) {
            null
        } else {
            PatchRequest(request, reach, request.input.previewScale / screenScale)
        }
    val currentPatchRequest by rememberUpdatedState(patchRequest)
    LaunchedEffect(pixels) {
        val finishes = sameSourceAsBefore()
        snapshotFlow { currentPatchRequest }
            .latestRenders({ finishes(it?.request?.input) }) { asked ->
                asked?.let { (request, area, screenStep) ->
                    val input = request.input
                    pixels
                        .brushPatch(input.redacted, input.style, input.width, input.previewScale, area, screenStep)
                        ?.let { MadeEffect(it.image, input, request.generation, it.area) }
                }
            }.collect { made -> if (made != null) patch = made }
    }
    LaunchedEffect(wanted == null) { if (wanted == null) patch = null }
    val shownWhole = whole?.takeIf { it.frame == frame }
    // On a tie the whole effect wins, since it is exact and also covers strokes
    val shownPreview = listOfNotNull(shownWhole, covered).maxByOrNull { it.generation * 2 + if (it.area == null) 1 else 0 }
    return when (style) {
        is RedactionStyle.Solid -> {
            LivePaint.Fixed(StrokePaint.Solid(Color(OPAQUE or style.rgb))).let { BrushPaints(it, it) }
        }

        is RedactionStyle.Blur, is RedactionStyle.Pixelate -> {
            BrushPaints(
                LivePaint.Fixed(shownWhole?.paint() ?: StrokePaint.Pending(stand)),
                LivePaint.Fixed(shownPreview?.paint() ?: StrokePaint.Pending(stand)),
            )
        }

        RedactionStyle.SmartFill -> {
            LivePaint.SmartFill(images?.original, stand).let { BrushPaints(it, it) }
        }
    }
}

private data class EffectInput(
    val redacted: ImageBitmap,
    val style: RedactionStyle,
    val width: Float,
    val outputWidth: Int,
    val transform: ImageTransform,
) {
    /** What an effect made for this lines up with, though a later preview may hold newer edits. */
    val frame: EffectFrame get() = EffectFrame(transform, redacted.width, redacted.height)

    /** Preview pixels per output pixel. */
    val previewScale: Float get() = redacted.width / outputWidth.toFloat()

    fun sameSource(other: EffectInput?): Boolean = other != null && redacted === other.redacted && style.kind == other.style.kind

    /** The preview's pixels under [rect] in the output frame, or null when none are. */
    fun previewArea(rect: Rect): PixelRect? {
        val left = floor(rect.left * previewScale).toInt()
        val top = floor(rect.top * previewScale).toInt()
        val area =
            PixelRect(left, top, ceil(rect.right * previewScale).toInt() - left, ceil(rect.bottom * previewScale).toInt() - top)
                .intersect(PixelRect(0, 0, redacted.width, redacted.height))
        return area.takeUnless { it.isEmpty }
    }
}

private data class EffectRequest(
    val input: EffectInput,
    val generation: Int,
)

private data class PatchRequest(
    val request: EffectRequest,
    val area: PixelRect,
    val screenStep: Float,
)

/** Lets a running effect land when the next one differs only in width or strength, as [latestRenders] asks. */
private fun sameSourceAsBefore(): (EffectInput?) -> Boolean {
    var previous: EffectInput? = null
    return { next -> (previous?.sameSource(next) == true).also { previous = next } }
}

private data class EffectFrame(
    val transform: ImageTransform,
    val width: Int,
    val height: Int,
)

/**
 * A landed effect, kept without its preview so the old preview can go once a new one arrives. [area] is the patch it
 * covers in the preview's pixels, or null for the whole preview.
 */
private class MadeEffect(
    val image: ImageBitmap,
    val pixelated: Boolean,
    val frame: EffectFrame,
    val generation: Int,
    val area: PixelRect? = null,
) {
    constructor(image: ImageBitmap, input: EffectInput, generation: Int, area: PixelRect? = null) :
        this(image, input.style is RedactionStyle.Pixelate, input.frame, generation, area)

    fun paint(): StrokePaint.Effect =
        if (area == null) {
            StrokePaint.Effect(image, pixelated)
        } else {
            StrokePaint.Effect(image, pixelated, IntSize(frame.width, frame.height), IntRect(area.left, area.top, area.right, area.bottom))
        }
}

private fun quarterOctave(width: Float): Float = 2f.pow((log2(width.coerceAtLeast(1f)) * 4).roundToInt() / 4f)

private fun LivePaint.resolveForLoupe(points: List<Point>): StrokePaint =
    when (this) {
        is LivePaint.Fixed -> paint
        is LivePaint.SmartFill -> StrokePaint.Pending(fallback)
    }

/**
 * Reads the pixels around the eyedropper's aim, the latest aim winning, and picks once the finger has lifted and the
 * read for that pixel is in.
 */
@Composable
private fun EyedropperSampling(
    imageSize: ImageSize,
    toolState: CanvasToolState,
    pixels: EditorPixels,
    onColourPick: (Int) -> Unit,
) {
    val currentOnPick by rememberUpdatedState(onColourPick)
    LaunchedEffect(toolState, pixels, imageSize) {
        val reads = pixels.eyedropperReads()
        snapshotFlow { toolState.aimPixel }.filterNotNull().collectLatest { pixel ->
            if (toolState.patch?.centre == pixel) return@collectLatest
            val rect = ColourPatch.rectAround(pixel).intersect(PixelRect.of(imageSize))
            if (rect.isEmpty) return@collectLatest
            val read = reads.region(rect) ?: return@collectLatest
            if (read.width != rect.width || read.height != rect.height) return@collectLatest
            val bitmap = Bitmap.createBitmap(read.argb, read.width, read.height, Bitmap.Config.ARGB_8888).asImageBitmap()
            toolState.patch = ColourPatch(pixel, rect, read, bitmap)
        }
    }
    LaunchedEffect(toolState) {
        snapshotFlow { toolState.pendingPick to toolState.patch }.collect { (pick, patch) ->
            if (pick == null || patch == null || patch.centre != pick) return@collect
            val rgb = patch.rgbAt(pick) ?: return@collect
            toolState.resetPicking()
            currentOnPick(rgb)
        }
    }
    DisposableEffect(toolState) { onDispose { toolState.resetPicking() } }
}

@Composable
private fun ReadySheets(
    state: EditorUiState.Ready,
    original: ImageBitmap?,
    showHint: Boolean,
    onHintDismiss: () -> Unit,
    actions: EditorActions,
    snackbar: SnackbarHostState,
    wide: Boolean,
    onStyleSheetHeightChange: (Int) -> Unit,
) {
    // The eyedropper hides the sheet it came from without closing it, so the style step stays open. A panel covers none
    // of the image and stays
    if (wide || !state.pickingColour) {
        when (state.sheet ?: EditorSheet.Layers.takeIf { wide }) {
            EditorSheet.History -> {
                HistorySheet(state.history, actions.onHistoryStepClick, actions.onSheetDismiss, inPanel = wide)
            }

            EditorSheet.Layers -> {
                LayersSheet(
                    panel = state.layersPanel,
                    document = state.document,
                    original = original,
                    actions = actions.layers,
                    onTemplatesClick = actions.templates.onTemplatesClick,
                    onDismiss = actions.onSheetDismiss,
                    snackbar = snackbar,
                    inPanel = wide,
                )
            }

            EditorSheet.Templates -> {
                TemplatesSheet(
                    templates = state.templates,
                    imageSize = state.document.imageSize,
                    actions = actions.templates,
                    onDismiss = actions.onSheetDismiss,
                    snackbar = snackbar,
                    inPanel = wide,
                )
            }

            EditorSheet.Style, is EditorSheet.LayerStyle -> {
                state.styleSheet?.let { sheet ->
                    StyleSheet(
                        state = sheet,
                        recentColours = state.recentColours,
                        showHint = showHint,
                        actions = actions.style.copy(onHintDismiss = onHintDismiss, onDismiss = actions.onSheetDismiss),
                        modifier = Modifier.onSizeChanged { onStyleSheetHeightChange(it.height) },
                        inPanel = wide,
                    )
                }
            }

            else -> {
                Unit
            }
        }
    }
}

@Composable
private fun ReadyDialogs(
    state: EditorUiState.Ready,
    actions: EditorActions,
) {
    when (val dialog = state.dialog) {
        is EditorDialog.CloseConfirm -> {
            CloseConfirmDialog(dialog.layerCount, actions.onCloseConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.CustomColour -> {
            CustomColourDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.RulerAngle -> {
            RulerAngleDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.GrowStep -> {
            GrowStepDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.RenameLayer -> {
            RenameLayerDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.SaveTemplate -> {
            SaveTemplateDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.RenameTemplate -> {
            RenameTemplateDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        else -> {
            Unit
        }
    }
}

@Composable
private fun ReadyChrome(
    state: EditorUiState.Ready,
    comparing: Boolean,
    viewState: CanvasViewState,
    rulerState: RulerViewState,
    editState: CanvasEditState,
    matchAngle: Int?,
    actions: EditorActions,
    wide: WideChrome?,
) {
    val bars = WindowInsets.barsAndCutout
    val zoomChip: @Composable () -> Unit = {
        ZoomChip(zoomPercent = viewState.zoomPercent, rotation = viewState.rotationShown, onClick = viewState::reset)
    }
    val toolbar: @Composable () -> Unit = {
        EditorToolbar(
            tool = state.tool,
            newLayerStyle = state.newLayerStyle,
            onStyleClick = actions.onStyleClick,
            rulerOn = state.ruler.isOn,
            onRulerClick = actions.ruler.onToggle,
            onToolSelect = actions.onToolSelect,
            onCropClick = actions.crop.onCropClick,
            vertical = wide != null,
        )
    }
    Box(Modifier.fillMaxSize().then(if (wide != null) Modifier.windowInsetsPadding(bars.only(WindowInsetsSides.Left)) else Modifier)) {
        val top =
            if (wide != null) {
                Modifier.windowInsetsPadding(bars.only(WindowInsetsSides.Top)).padding(top = Spacing.s8)
            } else {
                Modifier.windowInsetsPadding(WindowInsets.statusBars)
            }
        Column(
            modifier =
                top.padding(
                    start = if (wide?.toolbarBesideBar == true) SideToolbarSpace else Layout.screenMargin,
                    end = Layout.screenMargin,
                ),
        ) {
            EditorTopBar(
                undo = state.history.undo,
                redo = state.history.redo,
                layerCount = if (wide == null) state.layerCount else null,
                onCloseClick = actions.onCloseClick,
                onUndoClick = actions.onUndoClick,
                // History opens whenever it has a row, even with nothing left to undo, so redo steps stay reachable
                onUndoLongClick = if (state.history.rows.isNotEmpty()) actions.onHistoryClick else null,
                onRedoClick = actions.onRedoClick,
                onLayersClick = actions.onLayersClick,
                onExportClick = actions.onExportClick,
                zoom = zoomChip.takeIf { wide?.zoomInBar == true },
            )
            Spacer(Modifier.height(ZoomChipTop - Sizes.controlLarge))
            ZoomRow(
                zoom = { if (wide?.zoomInBar != true) zoomChip() },
                pill = {
                    val twist = rulerState.twist
                    when {
                        comparing -> ComparePill()
                        twist != null -> SnapReadout(angle = twist.shown, snapped = twist.step != null && twist.turned)
                    }
                },
                // The image is centred right of the toolbar, also where the bar runs above the toolbar
                startInset = if (wide?.toolbarBesideBar == false) SideToolbarSpace - Layout.screenMargin else Spacing.s0,
            )
        }
        if (wide != null && !state.pickingColour) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .windowInsetsPadding(bars.only(WindowInsetsSides.Vertical))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Layout.screenMargin, vertical = Spacing.s8),
            ) { toolbar() }
        }
        val bottom =
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                        .union(WindowInsets(bottom = Sizes.bottomInset)),
                ).padding(start = if (wide != null) SideToolbarSpace - Layout.screenMargin else Spacing.s0)
        val strip =
            Modifier
                .padding(horizontal = Layout.screenMargin)
                .then(if (wide != null) Modifier.widthIn(max = Layout.editorContentWidth) else Modifier)
        if (state.pickingColour) {
            Box(bottom, contentAlignment = Alignment.Center) {
                EyedropperStrip(onCancel = actions.onColourPickCancel, modifier = strip)
            }
        } else {
            Column(
                modifier = bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OptionsGap),
            ) {
                val ruler = state.ruler
                if (ruler.isOn && ruler.matchingAngle) {
                    MatchAngleStrip(
                        liveAngle = matchAngle.takeIf { rulerState.match != null },
                        lift = ruler.matchAngleLift,
                        onCancel = actions.ruler.onMatchAngleCancel,
                        modifier = strip,
                    )
                }
                val selection = state.selection
                val layer = selection.layer?.takeIf { it.layer != null }
                val layerActions = layer?.let { actions.layers.forLayer(it.id) }
                if (layer != null && layerActions != null && layer.adjustOpen) {
                    AdjustPanel(layer, layerActions, strip)
                }
                // Frames 22 and 23 put the chip 6 above the options row, closer than the row is to the toolbar
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.s6),
                ) {
                    val review = state.templates.review
                    val offer = state.templates.offer
                    when {
                        comparing -> Unit
                        review != null -> TemplateReviewStrip(review, actions.templates, strip)
                        offer != null -> TemplateOfferStrip(offer, actions.templates, strip)
                    }
                    // Every tool's row pins the ruler button at its end, while match angle's strip has the way out
                    val rulerButton: (@Composable () -> Unit)? =
                        if (ruler.isOn && !ruler.matchingAngle) {
                            { RulerMenuButton(ruler.activeSnapStep, actions.ruler) }
                        } else {
                            null
                        }
                    when {
                        layer != null && layerActions != null -> {
                            LayerOptionsRow(
                                selection = layer,
                                actions = layerActions,
                                lockedDrag = editState.lockedDrag,
                                onLockedDragShow = { editState.lockedDrag = false },
                                end = rulerButton,
                            )
                        }

                        state.tool == EditorTool.Select -> {
                            SelectShapeRow(selection.shape, selection.squareForms, actions.selection.onShapeSelect, end = rulerButton)
                        }

                        state.tool == EditorTool.Pointer -> {
                            OptionsPlace(end = rulerButton) { padding -> PointerHint(Modifier.padding(padding)) }
                        }

                        // The row stays while compare is held, since the finger holding it is on its button
                        state.tool == EditorTool.None -> {
                            OptionsRow(end = rulerButton) { OriginalButton(comparing, actions.onCompareChange) }
                        }

                        else -> {
                            BrushOptionsRow(
                                snapToLayers = state.snapToLayers,
                                onSnapToLayersClick = actions.onSnapToLayersClick,
                                end = rulerButton,
                            )
                        }
                    }
                }
                if (wide == null) toolbar()
            }
        }
    }
}

@Composable
private fun FailedContent(
    text: String,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(Layout.screenMargin + Spacing.s16),
        verticalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.editor_failed_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onBack, modifier = Modifier.padding(top = Spacing.s16)) {
            Text(text = stringResource(R.string.action_back), style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}

private const val OPAQUE = 0xFF000000.toInt()

// Steps below this tick many times per turn, which Android's frequent tick is made for
private const val FINE_STEP = 5
private const val HALF_TURN = 180
