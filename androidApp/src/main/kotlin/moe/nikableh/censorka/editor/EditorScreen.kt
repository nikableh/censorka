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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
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
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** The editor's two bitmaps in the output frame. [original] has no layers and shows while compare is held. */
class EditorImages(
    val original: ImageBitmap,
    val redacted: ImageBitmap,
)

/** Callbacks of the editor screen. */
data class EditorActions(
    val onCloseClick: () -> Unit = {},
    val onUndoClick: () -> Unit = {},
    val onRedoClick: () -> Unit = {},
    val onHistoryClick: () -> Unit = {},
    val onHistoryStepClick: (Int) -> Unit = {},
    val onSheetDismiss: () -> Unit = {},
    val onSnapToLayersClick: () -> Unit = {},
    val onCloseConfirm: () -> Unit = {},
    val onDialogDismiss: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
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
 * Frames 2 to 4, 16, 17, 31 to 36. One finger draws with the brush or aims the eyedropper, two move the view. The
 * selection, ruler, layers and crop tools draw as frame 2 does and stay inert until their milestones.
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
) {
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? EditorUiState.Ready
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    MessageEffect(message = ready?.userMessage, hostState = snackbar, onConsume = actions.onUserMessageShown)
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(CensorkaTheme.colors.canvas)) {
        when (state) {
            EditorUiState.Loading -> {
                Unit
            }

            is EditorUiState.Failed -> {
                FailedContent(text = state.reason.text(), onBack = actions.onLeave)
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
                    actions = actions,
                )
                ReadyChrome(state = state, comparing = comparing, viewState = viewState, actions = actions)
                ReadySheets(
                    state = state,
                    showHint = !hintDismissed,
                    onHintDismiss = { hintDismissed = true },
                    actions = actions,
                )
            }
        }
        MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** The canvas, the stroke or aim in progress and the loupe over it. */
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
    actions: EditorActions,
) {
    val document = state.document
    val image = if (comparing) images?.original else images?.redacted
    val outputSize = outputSize(document.imageSize, document.transform)
    val fit = CanvasFit.of(area, outputSize)
    val density = LocalDensity.current.density
    val tool =
        when {
            state.pickingColour -> CanvasTool.Eyedropper
            state.tool == EditorTool.Brush && state.crop == null && !comparing -> CanvasTool.Brush
            else -> CanvasTool.None
        }
    val livePaint = rememberLivePaint(state, images, fit, viewState, density, pixels)
    if (state.pickingColour) EyedropperSampling(document.imageSize, toolState, pixels, actions.onColourPick)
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
        modifier = Modifier.fillMaxSize(),
    )
    val touch = toolState.touch ?: return
    val screenScale = viewState.screenScale(fit)
    if (state.pickingColour) {
        EyedropperLoupe(
            touch = touch,
            top = loupeTop,
            patch = toolState.patch,
            pixel = toolState.aimPixel,
            sourceToScreen = sourceToScreenMatrix(viewState, fit, document.imageSize, document.transform),
            screenScale = screenScale,
        )
    } else if (state.loupe && toolState.drawing) {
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
                )
            },
        )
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
    showHint: Boolean,
    onHintDismiss: () -> Unit,
    actions: EditorActions,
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
                BrushOptionsRow(
                    brush = state.brush,
                    snapToLayers = state.snapToLayers,
                    onBrushOptionsClick = actions.onBrushOptionsClick,
                    onSnapToLayersClick = actions.onSnapToLayersClick,
                    modifier = Modifier.fillMaxWidth(),
                )
                EditorToolbar(tool = state.tool, newLayerStyle = state.newLayerStyle, onStyleClick = actions.onStyleClick)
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
