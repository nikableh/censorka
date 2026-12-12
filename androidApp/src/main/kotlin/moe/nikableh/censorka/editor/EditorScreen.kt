package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import moe.nikableh.censorka.R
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
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.SelectionCombine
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
    val onBrushOptionsClick: () -> Unit = {},
    val onStyleClick: () -> Unit = {},
    /** A one finger stroke ended. Points are in source pixels, [viewScale] in dp per source pixel. */
    val onStrokeDrawn: (points: List<Point>, viewScale: Float) -> Unit = { _, _ -> },
    val brush: BrushSheetActions = BrushSheetActions(),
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
    val onCombineSelect: (SelectionCombine) -> Unit = {},
    val onSelectionDraw: (RegionPrimitive) -> Unit = {},
    val onSelectionChange: (List<RegionPart>) -> Unit = {},
    val onFillClick: () -> Unit = {},
    val onImageTap: (point: Point, viewScale: Float) -> Unit = { _, _ -> },
    val onImageLongPress: (point: Point, viewScale: Float) -> Unit = { _, _ -> },
    /** A move or resize ended. Called once per gesture. */
    val onLayerChange: (LayerId, LayerShape) -> Unit = { _, _ -> },
)

/** Callbacks on layers from the options row, the adjust panel, the layers sheet and its row menu, frames 10, 11, 19 and 20. */
data class LayerActions(
    val onStyleClick: (LayerId) -> Unit = {},
    val onAdjustClick: () -> Unit = {},
    /** Pixels in the image as shown. */
    val onNudge: (Point) -> Unit = {},
    val onGrowClick: () -> Unit = {},
    val onShrinkClick: () -> Unit = {},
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
        onOpacityChange = { onOpacityChange(id, it) },
    )

/** Callbacks of the ruler, frames 5 to 7, 37, 38 and 45. */
data class RulerActions(
    val onToggle: () -> Unit = {},
    /** A twist or handle drag ended at this angle. */
    val onRotate: (Float) -> Unit = {},
    val onAngleClick: () -> Unit = {},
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

    /** Reads nothing, for previews. */
    object None : EditorPixels {
        override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

        override suspend fun brushEffect(
            redacted: ImageBitmap,
            style: RedactionStyle,
            strokeWidth: Float,
            previewScale: Float,
        ): ImageBitmap? = null
    }
}

// Where frame 2 puts the chrome, measured from the top and bottom insets rather than the screen edges.
private val ZoomChipTop = Layout.editorZoomChipY - Layout.editorTopBarY
private val ComparePillTop = ZoomChipTop + Sizes.control + Spacing.s20
private val ImageAreaTop = ZoomChipTop + Sizes.control + Spacing.s8
private val OptionsGap = Layout.editorToolbarY - Layout.editorOptionsY - Sizes.control
private val ImageAreaBottom = Sizes.bar + OptionsGap + Sizes.control + Spacing.s8

/**
 * Frames 2 to 11, 16 to 20, 31 to 39 and 45. One finger draws with the brush, draws or edits the selection, moves a
 * selected layer, aims the eyedropper or measures match angle, two move the view or turn the ruler. A long press with
 * any tool selects the layer under the finger. Crop replaces the canvas and chrome with frame 12 until Apply or Cancel.
 * Frames 21 to 23, 40 and 41 offer, apply and manage templates.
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
) {
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? EditorUiState.Ready
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    MessageEffect(
        message = ready?.userMessage,
        hostState = snackbar,
        onConsume = actions.onUserMessageShown,
        onAction = actions.onUserMessageAction,
    )
    // These sheets are their own windows over this one and template messages arrive while they are open, so they host
    // the snackbar
    val sheetHostsMessages =
        ready != null && !ready.pickingColour && (ready.sheet == EditorSheet.Templates || ready.sheet == EditorSheet.Layers)
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(CensorkaTheme.colors.canvas)) {
        when (state) {
            EditorUiState.Loading -> {
                Unit
            }

            is EditorUiState.Failed -> {
                FailedContent(text = state.reason.text(), onBack = actions.onLeave)
            }

            is EditorUiState.Ready if state.crop != null -> {
                state.crop?.let { crop ->
                    CropContent(crop = crop, imageSize = state.document.imageSize, source = images?.cropSource, actions = actions.crop)
                }
                ReadySheets(
                    state = state,
                    original = images?.original,
                    showHint = !hintDismissed,
                    onHintDismiss = { hintDismissed = true },
                    actions = actions,
                    snackbar = snackbar,
                )
            }

            is EditorUiState.Ready -> {
                val density = LocalDensity.current
                val direction = LocalLayoutDirection.current
                val statusBar = WindowInsets.statusBars.getTop(density).toFloat()
                val top = statusBar + with(density) { ImageAreaTop.toPx() }
                val bottomInset =
                    maxOf(WindowInsets.navigationBars.getBottom(density).toFloat(), with(density) { Sizes.bottomInset.toPx() })
                val margin = with(density) { Layout.screenMargin.toPx() }
                val width = with(density) { maxWidth.toPx() }
                val height = with(density) { maxHeight.toPx() }
                val area =
                    Rect(
                        left = margin + WindowInsets.navigationBars.getLeft(density, direction),
                        top = top,
                        right = width - margin - WindowInsets.navigationBars.getRight(density, direction),
                        bottom = height - bottomInset - with(density) { ImageAreaBottom.toPx() },
                    )
                ReadyCanvas(
                    state = state,
                    images = images,
                    comparing = comparing,
                    area = area,
                    loupeTop = statusBar,
                    viewState = viewState,
                    toolState = toolState,
                    pixels = pixels,
                    rulerState = rulerState,
                    editState = editState,
                    actions = actions,
                )
                val matchAngle =
                    liveMatchAngle(
                        state,
                        rulerState,
                        viewState,
                        CanvasFit.of(area, outputSize(state.document.imageSize, state.document.transform)),
                    )
                ReadyChrome(
                    state = state,
                    comparing = comparing,
                    viewState = viewState,
                    rulerState = rulerState,
                    editState = editState,
                    matchAngle = matchAngle,
                    actions = actions,
                )
                ReadySheets(
                    state = state,
                    original = images?.original,
                    showHint = !hintDismissed,
                    onHintDismiss = { hintDismissed = true },
                    actions = actions,
                    snackbar = snackbar,
                )
            }
        }
        if (!sheetHostsMessages) MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** The canvas, the stroke or aim in progress, the ruler and the loupe over it. */
@Composable
private fun ReadyCanvas(
    state: EditorUiState.Ready,
    images: EditorImages?,
    comparing: Boolean,
    area: Rect,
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
            state.tool == EditorTool.Brush && state.crop == null && !comparing -> CanvasTool.Brush
            state.tool == EditorTool.Select && state.crop == null && !comparing -> CanvasTool.Select
            else -> CanvasTool.None
        }
    LaunchedEffect(state.tool, state.selection.shape, state.selection.combine) {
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
    val livePaint = rememberLivePaint(state, images, fit, viewState, density, pixels)
    if (state.pickingColour) EyedropperSampling(document.imageSize, toolState, pixels, actions.onColourPick)
    val screenScale = viewState.screenScale(fit)
    val sourceToScreen = sourceToScreenMatrix(viewState, fit, document.imageSize, document.transform)
    val edits =
        if (tool == CanvasTool.Brush || tool == CanvasTool.Select) {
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
    EditorCanvas(
        image = image,
        imageSize = document.imageSize,
        transform = document.transform,
        area = area,
        viewState = viewState,
        toolState = toolState,
        tool = tool,
        brush = state.brush,
        livePaint = livePaint,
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
            sourceToScreen = sourceToScreen,
            outputToScreen = viewState.outputToScreenMatrix(fit),
            outputSize = outputSize,
            screenScale = screenScale,
            density = density,
            showHandles = state.tool == EditorTool.Select,
        )
        GuideTicks(state.hapticTickOnSnap, editState.guides)
    }
    val loupeShown = state.loupe && toolState.drawing && !state.pickingColour
    if (rulerFrame != null) {
        val raw = toolState.livePoints.toList()
        val locked = if (raw.isEmpty()) null else lockToRuler(raw, state, targets, screenScale / density)
        RulerOverlay(
            rulerState = rulerState,
            frame = rulerFrame,
            toolState = toolState,
            locked = locked,
            sourceToScreen = sourceToScreen,
            showTouch = !loupeShown,
            onAngleClick = actions.ruler.onAngleClick,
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
            touch = touch,
            top = loupeTop,
            brushScreenWidth = state.brush.imageWidth(screenScale / density) * screenScale,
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
                        StrokeLook(
                            state.brush.imageWidth(screenScale / density),
                            state.brush.tip,
                            state.brush.caps,
                            livePaint.resolveForLoupe(points),
                        )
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
            controlGap = Spacing.s10.toPx(),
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
            if (twist != null && step != null && previous != null && twist.shown != previous && currentEnabled) {
                haptics.performHapticFeedback(
                    if (step <
                        FINE_STEP
                    ) {
                        HapticFeedbackType.SegmentFrequentTick
                    } else {
                        HapticFeedbackType.SegmentTick
                    },
                )
            }
            previous = twist?.shown
        }
    }
}

/**
 * The paint a new stroke shows while drawing. Blur and pixelate need an effect image of the whole preview, made off
 * the main thread for the style and for the stroke width rounded to quarter octaves, so zooming with a fixed size
 * brush does not remake it on every frame.
 */
@Composable
private fun rememberLivePaint(
    state: EditorUiState.Ready,
    images: EditorImages?,
    fit: CanvasFit,
    viewState: CanvasViewState,
    density: Float,
    pixels: EditorPixels,
): LivePaint {
    val style = state.newLayerStyle
    val stand = CensorkaTheme.colors.overlay.inkSoft
    val effectStyle = style.takeIf { it is RedactionStyle.Blur || it is RedactionStyle.Pixelate }
    val width = quarterOctave(state.brush.imageWidth(viewState.screenScale(fit) / density))
    val redacted = images?.redacted
    val outputWidth = outputSize(state.document.imageSize, state.document.transform).width
    val effect by produceState<ImageBitmap?>(null, redacted, effectStyle, width) {
        value = null
        if (redacted == null || effectStyle == null) return@produceState
        value = pixels.brushEffect(redacted, effectStyle, width, redacted.width / outputWidth.toFloat())
    }
    return when (style) {
        is RedactionStyle.Solid -> {
            LivePaint.Fixed(StrokePaint.Solid(Color(OPAQUE or style.rgb)))
        }

        is RedactionStyle.Blur, is RedactionStyle.Pixelate -> {
            LivePaint.Fixed(effect?.let { StrokePaint.Effect(it, style is RedactionStyle.Pixelate) } ?: StrokePaint.Pending(stand))
        }

        RedactionStyle.SmartFill -> {
            LivePaint.SmartFill(images?.original, stand)
        }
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
) {
    // The eyedropper hides the sheet it came from without closing it, so the style step stays open
    if (!state.pickingColour) {
        when (state.sheet) {
            EditorSheet.History -> {
                HistorySheet(state.history, actions.onHistoryStepClick, actions.onSheetDismiss)
            }

            EditorSheet.Brush -> {
                BrushSheet(state.brush, actions.brush.copy(onDismiss = actions.onSheetDismiss))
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
                )
            }

            EditorSheet.Templates -> {
                TemplatesSheet(
                    templates = state.templates,
                    imageSize = state.document.imageSize,
                    actions = actions.templates,
                    onDismiss = actions.onSheetDismiss,
                    snackbar = snackbar,
                )
            }

            EditorSheet.Style, is EditorSheet.LayerStyle -> {
                state.styleSheet?.let { sheet ->
                    StyleSheet(
                        state = sheet,
                        recentColours = state.recentColours,
                        showHint = showHint,
                        actions = actions.style.copy(onHintDismiss = onHintDismiss, onDismiss = actions.onSheetDismiss),
                    )
                }
            }

            else -> {
                Unit
            }
        }
    }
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
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = Layout.screenMargin),
        ) {
            EditorTopBar(
                undo = state.history.undo,
                redo = state.history.redo,
                layerCount = state.layerCount,
                comparing = comparing,
                onCloseClick = actions.onCloseClick,
                onUndoClick = actions.onUndoClick,
                // History opens whenever it has a row, even with nothing left to undo, so redo steps stay reachable
                onUndoLongClick = if (state.history.rows.isNotEmpty()) actions.onHistoryClick else null,
                onRedoClick = actions.onRedoClick,
                onCompareChange = actions.onCompareChange,
                onLayersClick = actions.onLayersClick,
                onExportClick = actions.onExportClick,
            )
            Spacer(Modifier.height(ZoomChipTop - Sizes.controlLarge))
            ZoomChip(
                zoomPercent = viewState.zoomPercent,
                rotation = viewState.rotationShown,
                onClick = viewState::reset,
            )
        }
        if (comparing) {
            ComparePill(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = ComparePillTop),
            )
        }
        val bottom =
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                        .union(WindowInsets(bottom = Sizes.bottomInset)),
                )
        if (state.pickingColour) {
            EyedropperStrip(onCancel = actions.onColourPickCancel, modifier = bottom.padding(horizontal = Layout.screenMargin))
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
                        modifier = Modifier.padding(horizontal = Layout.screenMargin),
                    )
                }
                val selection = state.selection
                val layer = selection.layer?.takeIf { it.layer != null }
                val layerActions = layer?.let { actions.layers.forLayer(it.id) }
                if (layer != null && layerActions != null && layer.adjustOpen) {
                    AdjustPanel(layer, layerActions, Modifier.padding(horizontal = Layout.screenMargin))
                }
                // Frames 22 and 23 put the chip 6 above the options row, closer than the row is to the toolbar
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.s6),
                ) {
                    val review = state.templates.review
                    val offer = state.templates.offer
                    val chip = Modifier.padding(horizontal = Layout.screenMargin)
                    when {
                        comparing -> Unit
                        review != null -> TemplateReviewStrip(review, actions.templates, chip)
                        offer != null -> TemplateOfferStrip(offer, actions.templates, chip)
                    }
                    when {
                        layer != null && layerActions != null -> {
                            LayerOptionsRow(
                                selection = layer,
                                actions = layerActions,
                                lockedDrag = editState.lockedDrag,
                                onLockedDragShow = { editState.lockedDrag = false },
                            )
                        }

                        state.tool == EditorTool.Select && selection.parts.isNotEmpty() -> {
                            SelectEditRow(
                                selection = selection,
                                newLayerStyle = state.newLayerStyle,
                                onCombineSelect = actions.selection.onCombineSelect,
                                onFillClick = actions.selection.onFillClick,
                                onShapeSelect = actions.selection.onShapeSelect,
                            )
                        }

                        state.tool == EditorTool.Select -> {
                            SelectShapeRow(selection.shape, actions.selection.onShapeSelect)
                        }

                        else -> {
                            BrushOptionsRow(
                                brush = state.brush,
                                snapToLayers = state.snapToLayers,
                                onBrushOptionsClick = actions.onBrushOptionsClick,
                                onSnapToLayersClick = actions.onSnapToLayersClick,
                                modifier = Modifier.fillMaxWidth(),
                                ruler = if (ruler.isOn) RulerOptions(ruler.activeSnapStep, ruler.matchingAngle) else null,
                                rulerActions = actions.ruler,
                            )
                        }
                    }
                }
                EditorToolbar(
                    tool = state.tool,
                    newLayerStyle = state.newLayerStyle,
                    onStyleClick = actions.onStyleClick,
                    rulerOn = ruler.isOn,
                    onRulerClick = actions.ruler.onToggle,
                    onToolSelect = actions.onToolSelect,
                    onCropClick = actions.crop.onCropClick,
                )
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
