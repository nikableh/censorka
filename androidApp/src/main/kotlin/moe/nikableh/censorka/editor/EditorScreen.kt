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
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StrokeTool
import moe.nikableh.censorka.domain.document.draw
import moe.nikableh.censorka.domain.document.drawStroke
import moe.nikableh.censorka.domain.document.strokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.matchMinDistance
import moe.nikableh.censorka.domain.geometry.matchRulerAngle
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.shownTurnToSource
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.render.rememberBuiltInFonts
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.PillToast
import moe.nikableh.censorka.ui.SideToolbarSpace
import moe.nikableh.censorka.ui.WideTopBarWidth
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.aboveAnchor
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.editor.EditorDialog
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.StylePick
import moe.nikableh.censorka.ui.pageBottom
import moe.nikableh.censorka.ui.sidesBeyond
import kotlin.math.roundToInt

/** The editor's two bitmaps in the output frame. [original] has no layers and shows while compare is held. */
class EditorImages(
    val original: ImageBitmap,
    val redacted: ImageBitmap,
    /** The document [redacted] shows, which trails the editor's own while a preview renders. */
    val document: Document,
    val cropSource: CropSource? = null,
)

/** What crop draws: the photo with its layers and no transform, which it turns and flips without a new render. */
class CropSource(
    val photo: ImageBitmap,
    /** The page that [corners] mark in the photo, flat, with its layers. */
    private val page: ImageBitmap? = null,
    private val corners: PageCorners? = null,
) {
    /** The image of a session with these [corners], or null while its page is not rendered yet. */
    fun imageFor(corners: PageCorners?): ImageBitmap? =
        when (corners) {
            null -> photo
            this.corners -> page
            else -> null
        }
}

/** Callbacks of the editor screen. */
data class EditorActions(
    val onCloseClick: () -> Unit = {},
    val onExportClick: () -> Unit = {},
    val onUndoClick: () -> Unit = {},
    val onRedoClick: () -> Unit = {},
    val onHistoryMoveShow: () -> Unit = {},
    val onHistoryClick: () -> Unit = {},
    val onHistoryStepClick: (Int) -> Unit = {},
    val onSheetDismiss: () -> Unit = {},
    val brush: BrushOptionsActions = BrushOptionsActions(),
    val onDialogDismiss: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
    val onCompareChange: (Boolean) -> Unit = {},
    /** Back from the failed state, where there is no draft to close. */
    val onLeave: () -> Unit = {},
    val onBrushStep: (larger: Boolean) -> Unit = {},
    val onStyleClick: () -> Unit = {},
    val onMagnifierClick: () -> Unit = {},
    /** A one finger stroke ended. Points are in source pixels, and the ruler is where it lies, or null with it off. */
    val onStrokeDrawn: (points: List<Point>, ruler: RulerPlace?) -> Unit = { _, _ -> },
    val style: StyleSheetActions = StyleSheetActions(),
    val onColourPick: (Int) -> Unit = {},
    /** A tap while a strength is picked, in source pixels, with dp per source pixel. */
    val onStrengthTap: (point: Point, viewScale: Float) -> Unit = { _, _ -> },
    val onPickCancel: () -> Unit = {},
    val onDialogTextChange: (String) -> Unit = {},
    val onDialogConfirm: () -> Unit = {},
    val ruler: RulerActions = RulerActions(),
    val onToolSelect: (EditorTool) -> Unit = {},
    val onLayersClick: () -> Unit = {},
    val selection: SelectionActions = SelectionActions(),
    val layers: LayerActions = LayerActions(),
    val crop: CropActions = CropActions(),
    val text: TextActions = TextActions(),
)

/** Callbacks of the Select tool and of gestures on layers, frames 8 to 10. Points are in source pixels, [viewScale] values in dp per source pixel. */
data class SelectionActions(
    val onSnapToLayersClick: () -> Unit = {},
    val onShapeSelect: (SelectionShape) -> Unit = {},
    /** An area was drawn out or a polygon closed. It becomes a region layer. */
    val onRegionDraw: (RegionPrimitive) -> Unit = {},
    val onImageTap: (point: Point, viewScale: Float) -> Unit = { _, _ -> },
    /** A move or resize ended. Called once per gesture. */
    val onLayerChange: (LayerId, LayerShape) -> Unit = { _, _ -> },
    /** A polygon's corners after [corner] was moved or added. Called once per gesture. */
    val onLayerReshape: (LayerId, List<Point>, corner: Int) -> Unit = { _, _, _ -> },
    /** The rotate handle, a dial or two fingers changed the layer this way. Called once per gesture. */
    val onLayerTransform: (LayerId, LayerTransform) -> Unit = { _, _ -> },
    /** A tap on a polygon's corner, which marks it for Remove corner. */
    val onCornerMark: (Int) -> Unit = {},
    /** A drag of the group ended this far from where it began, in source pixels. */
    val onGroupMove: (Point) -> Unit = {},
)

/** Callbacks on layers from the options row, the transform menu, the layers sheet and its row menu, frames 10, 11, 19 and 20. */
data class LayerActions(
    /** The three items of the New layer menu. */
    val onEmptyLayerClick: () -> Unit = {},
    val onOpenImageClick: () -> Unit = {},
    val onPasteImageClick: () -> Unit = {},
    val onClipboardChange: (hasImage: Boolean) -> Unit = {},
    val onStyleClick: () -> Unit = {},
    val transform: TransformActions = TransformActions(),
    /** Pixels in the image as shown. */
    val onNudge: (Point) -> Unit = {},
    /** A held arrow key repeats. */
    val onNudgeRepeat: (Point) -> Unit = {},
    val onRemoveCornerClick: () -> Unit = {},
    val onDuplicateClick: (LayerId) -> Unit = {},
    val onHiddenToggle: (LayerId) -> Unit = {},
    val onLockedToggle: (LayerId) -> Unit = {},
    val onDeleteClick: (LayerId) -> Unit = {},
    /** The eye and Delete for the layers selected together. */
    val onGroupHiddenToggle: () -> Unit = {},
    val onGroupDeleteClick: () -> Unit = {},
    /** A preview opacity slider moved, 0 to 1. */
    val onOpacityChange: (LayerId, Float) -> Unit = { _, _ -> },
    /** The preview opacity slider was released, which makes its moves one step. */
    val onOpacityRelease: (LayerId) -> Unit = {},
    val onRenameClick: (LayerId) -> Unit = {},
    /** Locate in a row's menu, which selects the layer and moves the view onto it. */
    val onLocateClick: (LayerId) -> Unit = {},
    /** The view has taken the locate request in [EditorUiState.Ready.locateLayer]. */
    val onLocated: () -> Unit = {},
    val onCheck: (LayerId) -> Unit = {},
    /** A tap on a row outside checking, which makes the layer current. */
    val onSelect: (LayerId) -> Unit = {},
    /** [index] counts from the bottom layer. */
    val onReorder: (LayerId, index: Int) -> Unit = { _, _ -> },
    val onPanelDeleteClick: () -> Unit = {},
    val onMergeDownClick: () -> Unit = {},
)

/** The options row callbacks for the layer [id]. */
fun LayerActions.forLayer(id: LayerId): LayerOptionsActions =
    LayerOptionsActions(
        onStyleClick = onStyleClick,
        onTransformClick = transform.onClick,
        onRemoveCornerClick = onRemoveCornerClick,
        onHiddenToggle = { onHiddenToggle(id) },
        onDeleteClick = { onDeleteClick(id) },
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
     * [area] of [redacted], in its pixels, under the blur or pixelate of [style] for a stroke [reference] source pixels
     * wide, which the brush size preview shows. [previewScale] is preview pixels per source pixel and [screenStep]
     * preview pixels per screen pixel, so the patch need not be finer than the screen. Null for solid and smart fill.
     */
    suspend fun brushPatch(
        redacted: ImageBitmap,
        style: RedactionStyle,
        reference: Float,
        previewScale: Float,
        area: PixelRect,
        screenStep: Float,
    ): EffectPatch?

    /**
     * The part of [visible], in source pixels, that [to] shows otherwise than [from], as the preview of [to] will show
     * it. [screenScale] is screen pixels per source pixel. Null when nothing there differs.
     */
    suspend fun livePatch(
        from: Document,
        to: Document,
        visible: PixelRect,
        screenScale: Float,
    ): LivePatch?

    /**
     * [to] over the preview in [images], taken apart round its layer [held], so the canvas can draw that layer itself.
     * [kept] is the last one, whose parts are used again where they still fit. Null when it cannot be made.
     */
    suspend fun heldLook(
        images: EditorImages,
        to: Document,
        held: LayerId,
        visible: PixelRect,
        screenScale: Float,
        kept: HeldLook?,
    ): HeldLook? = null

    /** Reads nothing, for previews. */
    object None : EditorPixels {
        override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

        override suspend fun brushPatch(
            redacted: ImageBitmap,
            style: RedactionStyle,
            reference: Float,
            previewScale: Float,
            area: PixelRect,
            screenStep: Float,
        ): EffectPatch? = null

        override suspend fun livePatch(
            from: Document,
            to: Document,
            visible: PixelRect,
            screenScale: Float,
        ): LivePatch? = null
    }
}

// Where frame 2 puts the chrome, measured from the top and bottom insets rather than the screen edges.
private val ZoomChipTop = Layout.editorZoomChipY - Layout.editorTopBarY
private val ImageAreaTop = ZoomChipTop + Sizes.control + Spacing.s8
private val ImageAreaBottom = PanelHeight + Spacing.s8

// A wide window has the zoom chip in the top bar and the toolbar at the left, so the image starts and ends closer
private val WideImageAreaTop = Spacing.s8 + Sizes.controlLarge + Spacing.s8
private val WideImageAreaBottom = BrushBarHeight + Spacing.s8

// With less than this between the zoom chip and the sheet, a restyled shape rises beside the chip and then behind the top bar
private val MinRestyleRoom = Sizes.controlLarge * 2

// The widest reading, at 1600% and turned past 100 degrees
private val ZoomChipRoom = Sizes.controlLarge * 3
private val CropRoom = Spacing.s8 + Sizes.control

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
            return WideChrome(toolbarBesideBar = beside, zoomInBar = barWidth >= WideTopBarWidth + ZoomChipRoom + CropRoom)
        }
    }
}

/**
 * Frames 2 to 11, 16 to 20, 31 to 39 and 45. One finger draws with the brush, draws an area with Select, moves a
 * selected layer, aims the eyedropper or measures match angle, or with the Hand pans. Two move the view or turn the
 * ruler. Only the pointer selects a layer, by a tap. [comparing] is the Original button or Space held, which shows the
 * original only while the Hand is picked and no sheet or dialog is open. Crop replaces the canvas and chrome with frame
 * 12 until Apply or Cancel.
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
    layerPictures: Map<LayerId, ImageBitmap> = emptyMap(),
    fonts: AndroidFonts = rememberBuiltInFonts(),
) {
    val wide = layout == WindowLayout.Wide
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? EditorUiState.Ready
    // The sheet is its own window, so the image under it learns its height from here
    var styleSheetHeight by remember { mutableIntStateOf(0) }
    var restyleSheetHeight by remember { mutableIntStateOf(0) }
    MessageEffect(
        message = ready?.userMessage,
        hostState = snackbar,
        onConsume = actions.onUserMessageShown,
    )
    // On a phone the layers sheet is its own window over this one and messages can arrive while it is open, so it hosts
    // the snackbar
    val sheetHostsMessages =
        !wide && ready != null && ready.pick == null && (ready.sheet == EditorSheet.Layers || ready.sheet == EditorSheet.Text)
    val keys = Modifier.editorKeys(ready, actions, onLockedEdit = { editState.refusedDrag = UnavailableReason.LayerLocked })
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .landsCoast(editState)
                .then(keys)
                .background(CensorkaTheme.colors.canvas),
    ) {
        when (state) {
            EditorUiState.Loading -> {
                Unit
            }

            is EditorUiState.Failed -> {
                FailedContent(text = state.reason.text(), onBack = actions.onLeave)
            }

            is EditorUiState.Ready if state.crop != null -> {
                val cropView = remember { CanvasViewState(minZoom = 1f) }
                state.crop?.let { crop ->
                    CropContent(
                        crop = crop,
                        source = images?.cropSource,
                        actions = actions.crop,
                        hapticTick = state.hapticTickOnSnap,
                        wide = wide,
                        view = cropView,
                    )
                }
                val dialogActions =
                    remember(actions, cropView) {
                        actions.copy(
                            onDialogConfirm = {
                                // A typed size makes a new frame, which a zoomed view could leave out of sight
                                cropView.reset()
                                actions.onDialogConfirm()
                            },
                        )
                    }
                ReadyDialogs(state, dialogActions)
            }

            is EditorUiState.Ready -> {
                // Derived, so a hold that never saw its release cannot leave the original on screen once a tool, sheet
                // or dialog takes over. A wide window keeps its sheet in the side panel beside a usable canvas
                val comparing =
                    comparing && state.tool == EditorTool.Hand && (wide || state.sheet == null) && state.dialog == null
                Row {
                    // A zoomed image and the magnifier stop at the panel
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
                            restyleSheetHeight = restyleSheetHeight,
                            fonts = fonts,
                        )
                        if (wide) {
                            val aboveBar = brushBarInsets.only(WindowInsetsSides.Bottom)
                            MessageHost(
                                hostState = snackbar,
                                modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(aboveBar),
                                bottomOffset = BrushBarHeight + Spacing.s8,
                            )
                        }
                    }
                    ReadySheets(
                        state = state,
                        original = images?.original,
                        layerPictures = layerPictures,
                        fonts = fonts,
                        actions = actions,
                        snackbar = snackbar,
                        wide = wide,
                        onStyleSheetHeightChange = { styleSheetHeight = it },
                        onRestyleSheetHeightChange = { restyleSheetHeight = it },
                    )
                }
                ReadyDialogs(state, actions)
            }
        }
        val besidePanel = wide && ready != null && ready.crop == null
        if (!sheetHostsMessages && !besidePanel) {
            MessageHost(
                hostState = snackbar,
                modifier =
                    Modifier
                        .align(
                            Alignment.BottomCenter,
                        ).windowInsetsPadding(panelInsets.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)),
                bottomOffset = PanelHeight + Spacing.s8,
            )
        }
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
    restyleSheetHeight: Int,
    fonts: AndroidFonts,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val top = (if (wide) WindowInsets.barsAndCutout else WindowInsets.statusBars).getTop(density)
        val leftInset = WindowInsets.sidesBeyond(Layout.screenMargin).getLeft(density, direction)
        val bottomInset = (if (wide) brushBarInsets else panelInsets).getBottom(density).toFloat()
        // A finger on the brush row's size slider
        var sizing by remember { mutableStateOf(false) }
        val chrome =
            if (wide) {
                WideChrome.of(
                    maxWidth - with(density) { leftInset.toDp() },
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
                    left = leftInset + with(density) { SideToolbarSpace.toPx() },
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
                sizing -> area
                state.sheet != EditorSheet.Style -> null
                wide -> area
                styleSheetHeight == 0 -> null
                else -> area.copy(top = top.toFloat(), bottom = minOf(area.bottom, height - styleSheetHeight).coerceAtLeast(top.toFloat()))
            }
        val fit = CanvasFit.of(area, outputSize(state.document.imageSize, state.document.transform))
        val glides = rememberCoroutineScope()
        val typingView = remember(viewState) { TypingView(viewState, glides) }
        LaunchedEffect(state.typing == null) { if (state.typing == null) typingView.goBack() }
        // Where the keyboard is going, so the caret is brought clear of it at once
        val keyboard = WindowInsets.imeAnimationTarget.getBottom(density)
        val ime = WindowInsets.ime
        val keyboardShown by remember(ime, density, bottomInset) { derivedStateOf { ime.getBottom(density) > bottomInset } }
        val typingArea =
            area.copy(
                bottom =
                    (
                        height -
                            maxOf(
                                keyboard.toFloat(),
                                bottomInset,
                            ) - with(density) { TypingBarHeight.toPx() }
                    ).coerceAtLeast(area.top + 1f),
            )
        ReadyCanvas(
            state = state,
            images = images,
            comparing = comparing,
            canvasSize = Size(width, height),
            area = area,
            brushPreviewArea = brushPreviewArea,
            sizing = sizing,
            magnifierTop = top.toFloat(),
            viewState = viewState,
            toolState = toolState,
            pixels = pixels,
            rulerState = rulerState,
            editState = editState,
            actions = actions,
            fonts = fonts,
            // Over a phone's sheet the view belongs to [RestyleViewEffect]
            typingArea = typingArea.takeIf { wide || state.sheet != EditorSheet.Text },
            onTypingReveal = { spot, zoomChange -> typingView.show(spot, fit, typingArea, zoomChange) },
        )
        LocateEffect(state, viewState, fit, area, actions.layers.onLocated)
        val restyleArea =
            // On a keyboard that is on its way out the sheet has not found its place
            if (!wide && restyleSheetHeight > 0 && !keyboardShown) {
                val bottom = height - restyleSheetHeight - with(density) { Spacing.s8.toPx() }
                val from = minOf(area.top, bottom - with(density) { MinRestyleRoom.toPx() }).coerceAtLeast(top.toFloat())
                area.copy(top = from, bottom = minOf(area.bottom, bottom).coerceAtLeast(from))
            } else {
                null
            }
        RestyleViewEffect(state, viewState, fit, restyleArea)
        val matchAngle = liveMatchAngle(state, rulerState, viewState, fit)
        val onRulerReset = actions.ruler.onReset
        val chromeActions =
            actions.copy(
                ruler =
                    actions.ruler.copy(
                        onReset = {
                            rulerState.centreInView(fit, viewState)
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
            onSizeHold = { sizing = it },
        )
    }
}

/**
 * Glides the view onto [EditorUiState.Ready.locateLayer], fitted by the part of it inside the image. A layer the crop
 * cuts away entirely leaves nothing to fit, so the view resets to the whole image.
 */
@Composable
private fun LocateEffect(
    state: EditorUiState.Ready,
    viewState: CanvasViewState,
    fit: CanvasFit,
    area: Rect,
    onConsume: () -> Unit,
) {
    // Clearing the request restarts the effect, so the glide runs in a scope that outlives it
    val glides = rememberCoroutineScope()
    val currentOnConsume by rememberUpdatedState(onConsume)
    val id = state.locateLayer
    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        val box = state.document.layer(id)?.let { state.document.boxInImage(it.shape) }
        currentOnConsume()
        if (box == null) {
            viewState.reset()
        } else {
            val target = viewState.focusTarget(box, fit, area)
            glides.launch { viewState.glideTo(target) }
        }
    }
}

/** The layer's box in output pixels, cut to the image, or null when none of it lies there. */
private fun Document.boxInImage(shape: LayerShape): Rect? {
    val output = outputSize(imageSize, transform)
    val bounds = shape.shownBounds(imageSize, transform) ?: return null
    return Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
        .intersect(Rect(0f, 0f, output.width.toFloat(), output.height.toFloat()))
        .takeUnless { it.isEmpty }
}

/**
 * Glides the shape or the text whose look changes into [area], the part of a phone's image that its sheet leaves free, and
 * turns the view upright, once each time the sheet is opened. [area] is null until the sheet has been measured. A text can
 * grow while its sheet is open, and then the view steps back.
 */
@Composable
private fun RestyleViewEffect(
    state: EditorUiState.Ready,
    viewState: CanvasViewState,
    fit: CanvasFit,
    area: Rect?,
) {
    val open = state.sheet == EditorSheet.LayerStyle || state.sheet == EditorSheet.Text
    // A pick from the image hides the sheet and brings it back, which is still the same opening
    var glided by remember(open) { mutableStateOf(false) }
    // A text being typed is not selected
    val shape =
        state.textSheet?.text ?: state.selection.layer
            ?.layer
            ?.shape
    val box = if (open && shape != null) state.document.boxInImage(shape) else null
    // Closing the sheet early lets the glide finish
    val glides = rememberCoroutineScope()
    LaunchedEffect(open, area, box) {
        if (area == null || box == null) return@LaunchedEffect
        // The sheet's height comes a frame after what changed it
        repeat(2) { withFrameNanos {} }
        val target = viewState.focusTarget(box, fit, area, rotation = 0f)
        if (glided) {
            if (state.sheet != EditorSheet.Text) return@LaunchedEffect
            // Once a slider rests, since a view that moves under it would hide what it does
            delay(TEXT_GROWN_MS)
            if (target.zoom >= viewState.zoom * FOCUS_FILL_SLACK) return@LaunchedEffect
        }
        glided = true
        glides.launch { viewState.glideTo(target) }
    }
}

private const val TEXT_GROWN_MS = 300L

/** A text may fill the free area to its edges before the view steps back. */
private const val FOCUS_FILL_SLACK = 0.8f

/** The canvas, the stroke or aim in progress, the ruler, the brush's outline under the finger and the magnifier over it. */
@Composable
private fun ReadyCanvas(
    state: EditorUiState.Ready,
    images: EditorImages?,
    comparing: Boolean,
    canvasSize: Size,
    area: Rect,
    brushPreviewArea: Rect?,
    sizing: Boolean,
    magnifierTop: Float,
    viewState: CanvasViewState,
    toolState: CanvasToolState,
    pixels: EditorPixels,
    rulerState: RulerViewState,
    editState: CanvasEditState,
    actions: EditorActions,
    fonts: AndroidFonts,
    typingArea: Rect?,
    onTypingReveal: (spot: Rect, zoomChange: Float) -> Unit,
) {
    val document = state.document
    val image = if (comparing) images?.original else images?.redacted
    val outputSize = outputSize(document.imageSize, document.transform)
    val fit = CanvasFit.of(area, outputSize)
    val density = LocalDensity.current.density
    // Compare shows the original alone, and the eyedropper and crop have the canvas to themselves
    val rulerShown = state.ruler.isOn && state.crop == null && !comparing && state.pick == null
    val matching = rulerShown && state.ruler.matchingAngle
    val tool =
        when {
            state.pick == StylePick.Colour -> CanvasTool.Eyedropper

            state.pick is StylePick.Strength -> CanvasTool.Tap

            matching -> CanvasTool.MatchAngle

            state.crop != null -> CanvasTool.None

            state.typing != null || state.tool == EditorTool.Text -> CanvasTool.Tap

            // A stroke or an erase the current layer would refuse is never drawn, and the options row says why
            state.tool == EditorTool.Brush -> if (state.draw.isAvailable) CanvasTool.Brush else CanvasTool.View

            state.tool == EditorTool.Select -> CanvasTool.Select

            state.tool == EditorTool.Pointer -> CanvasTool.Pointer

            // The Hand
            else -> CanvasTool.View
        }
    LaunchedEffect(state.tool, state.selection.shape) {
        editState.polygon.clear()
        editState.clearDrag()
    }
    if (rulerShown) LaunchedEffect(rulerState, outputSize) { rulerState.onShown(fit, viewState) }
    val rulerFrame = if (rulerShown && !matching) rulerFrame(state, fit, viewState, actions.ruler.onRotate) else null
    val screenScale = viewState.screenScale(fit)
    val brushWidth = state.brush.imageWidth(document.imageSize)
    val outputToScreen = viewState.outputToScreenMatrix(fit)
    val output = Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat())
    val previewAt =
        if (brushPreviewArea != null && brushPreviewShows(tool, busy = toolState.drawing || editState.dragging || comparing)) {
            brushPreviewCentre(
                free = brushPreviewArea,
                image = outputToScreen.map(output),
                markSize = brushWidth * screenScale,
                margin = Spacing.s16.value * density,
                chrome = area.top,
            )
        } else {
            null
        }
    // The part of the image the mark shows, in the output frame, which the patch reads
    val mark =
        previewAt?.let { at ->
            val reach = brushWidth * screenScale / 2 + (Strokes.overlayKeyline + Strokes.hairline).value * density
            val onScreen = Rect(at - Offset(reach, reach), at + Offset(reach, reach))
            val box = Matrix(outputToScreen.values.copyOf()).apply { invert() }.map(onScreen)
            brushSwatch(box, output)
        }
    val previewPaint = rememberBrushPreviewPaint(state, images, brushWidth, pixels, mark, screenScale)
    if (state.pick == StylePick.Colour) EyedropperSampling(document.imageSize, toolState, pixels, actions.onColourPick)
    val sourceToScreen = sourceToScreenMatrix(viewState, fit, document.imageSize, document.transform)
    val rulerPlace = rulerFrame?.let { rulerState.place(it, document.imageSize, document.transform) }
    val strokeTool =
        StrokeTool(
            brush = state.brush,
            style = state.newLayerStyle.takeUnless { state.erasing },
            ruler = rulerPlace?.let { StrokeTool.Ruler(state.ruler.angleDegrees, it) },
        )
    val livePoints = toolState.livePoints.toList()
    val liveArea = editState.shownArea
    val shown =
        shownDocument(
            recorded = document,
            live =
                when {
                    livePoints.isNotEmpty() -> document.drawStroke(livePoints, strokeTool, state.current)?.document
                    liveArea != null -> document.draw(state.areaShape(liveArea), state.current)?.document
                    else -> editState.layers.takeIf { it.isNotEmpty() }?.let(document::with)
                },
            editState = editState,
        )
    val liveLook =
        rememberLiveLook(
            images = images,
            target = shown.takeUnless { comparing || state.crop != null },
            held = state.heldLayer(shown),
            visible = visibleSource(canvasSize, sourceToScreen),
            screenScale = screenScale,
            pixels = pixels,
        )
    val edits =
        if (tool == CanvasTool.Select || tool == CanvasTool.Pointer) {
            CanvasEdits(
                state = state,
                editState = editState,
                viewScale = screenScale / density,
                density = density,
                sourceToScreen = sourceToScreen,
                actions = actions,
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
        liveLook = liveLook,
        onStrokeDraw = { points ->
            editState.committed = document.drawStroke(points, strokeTool, state.current)?.let { CommittedEdit(it.document, document) }
            actions.onStrokeDrawn(points, rulerPlace)
        },
        onAimLift = { toolState.pendingPick = it },
        rulerState = rulerState,
        ruler = rulerFrame,
        onMatchFinish = actions.ruler.onMatchAngleFinish,
        onTap = if (state.pick is StylePick.Strength) actions.onStrengthTap else actions.selection.onImageTap,
        edits = edits,
        editState = editState,
        modifier = Modifier.fillMaxSize(),
    )
    if (!comparing && state.pick == null) {
        EditOverlay(
            document = shown,
            selection = state.selection,
            editState = editState,
            sourceToScreen = sourceToScreen,
            screenScale = screenScale,
            density = density,
            typed = state.typing?.text,
        )
        GuideTicks(state.hapticTickOnSnap, editState.guides)
        state.typing?.let { typing ->
            key(typing.tapped) {
                TypingField(
                    typing = typing,
                    sheetOpen = state.sheet == EditorSheet.Text,
                    freeArea = typingArea,
                    font = fonts.set(typing.text.look),
                    sourceToScreen = sourceToScreen,
                    screenScale = screenScale,
                    actions = actions.text,
                    onReveal = onTypingReveal,
                )
            }
        }
    }
    if (previewAt != null && mark != null) {
        val sampled = outputToScreen.map(mark.center)
        val centre = viewState.screenToSource(sampled, fit, document.imageSize, document.transform)
        BrushSizePreview(
            centre = centre,
            shift = previewAt - sampled,
            look = StrokeLook(brushWidth, state.brush.caps, previewPaint),
            sourceToScreen = sourceToScreen,
            screenScale = screenScale,
            outputSize = outputSize,
            outputToScreen = outputToScreen,
            overChrome = !sizing,
            outlineOnly = state.erasing,
        )
    }
    val brushScreenWidth = brushWidth * screenScale
    val livePath = if (livePoints.isEmpty()) null else document.strokePath(livePoints, strokeTool)
    // Where the brush draws: under the finger, or on the ruler's edge while the finger is over the band
    val pen =
        if (rulerPlace == null || livePath == null) {
            toolState.touch
        } else {
            livePath.points.last().let { sourceToScreen.map(Offset(it.x, it.y)) }
        }
    val squareDegrees = livePath?.takeIf { it.caps == EndCaps.Flat }?.let { sourceToScreen.squareDegreesOnScreen(it.stampDegrees) }
    if (rulerFrame != null) {
        RulerOverlay(rulerState = rulerState, frame = rulerFrame, finger = toolState.touch, pen = pen)
        RulerTurnTicks(state.hapticTickOnSnap, rulerState)
    }
    if (matching) {
        rulerState.match?.let { drag ->
            MatchAngleOverlay(drag = drag, angle = liveMatchAngle(state, rulerState, viewState, fit)?.toFloat())
        }
    }
    LaunchedEffect(matching) { if (!matching) rulerState.cancelMatch() }
    val touch = toolState.touch ?: return
    if (state.pick == StylePick.Colour) {
        EyedropperMagnifier(
            touch = touch,
            top = magnifierTop,
            patch = toolState.patch,
            pixel = toolState.aimPixel,
            sourceToScreen = sourceToScreen,
            screenScale = screenScale,
        )
    } else if (toolState.drawing && pen != null) {
        BrushOutline(pen, brushScreenWidth, squareDegrees)
        if (state.magnifier && with(LocalDensity.current) { brushMagnifierShows(brushScreenWidth) }) {
            BrushMagnifier(
                focus = pen,
                top = magnifierTop,
                brushScreenWidth = brushScreenWidth,
                squareDegrees = squareDegrees,
                drawScene = {
                    drawScene(
                        image = image,
                        outputSize = outputSize,
                        imageSize = document.imageSize,
                        transform = document.transform,
                        fit = fit,
                        viewState = viewState,
                        liveLook = liveLook,
                    )
                },
            )
        }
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
            halfHeight = Sizes.rowTwoLine.toPx() / 2,
            controlReach = Sizes.touchTarget.toPx() / 2,
            handleAlong = OneOffSizes.rulerHandleAlong.toPx(),
            onRotated = onRotate,
        )
    }
}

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

/** Frame 6's haptic tick, driven from state: the twist's shown angle moving onto another step. */
@Composable
private fun RulerTurnTicks(
    enabled: Boolean,
    rulerState: RulerViewState,
) {
    val haptics = LocalHapticFeedback.current
    val currentEnabled by rememberUpdatedState(enabled)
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
    layerPictures: Map<LayerId, ImageBitmap>,
    fonts: AndroidFonts,
    actions: EditorActions,
    snackbar: SnackbarHostState,
    wide: Boolean,
    onStyleSheetHeightChange: (Int) -> Unit,
    onRestyleSheetHeightChange: (Int) -> Unit,
) {
    // A pick from the image hides the sheet it came from without closing it, so the style step stays open. A panel covers none
    // of the image and stays
    if (wide || state.pick == null) {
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
                    newLayer = state.newLayer,
                    addImage = state.addImage,
                    layerPictures = layerPictures,
                    onDismiss = actions.onSheetDismiss,
                    snackbar = snackbar,
                    inPanel = wide,
                )
            }

            EditorSheet.Style, EditorSheet.LayerStyle -> {
                state.styleSheet?.let { sheet ->
                    val currentOnRestyleHeight by rememberUpdatedState(onRestyleSheetHeightChange)
                    DisposableEffect(Unit) { onDispose { currentOnRestyleHeight(0) } }
                    StyleSheet(
                        state = sheet,
                        recentColours = state.recentColours,
                        showHint = state.showStyleHint,
                        actions = actions.style.copy(onDismiss = actions.onSheetDismiss),
                        modifier = Modifier.onSizeChanged { onStyleSheetHeightChange(it.height) },
                        inPanel = wide,
                        onTallestHeightChange = onRestyleSheetHeightChange,
                    )
                }
            }

            EditorSheet.Text -> {
                state.textSheet?.let { sheet ->
                    val currentOnRestyleHeight by rememberUpdatedState(onRestyleSheetHeightChange)
                    DisposableEffect(Unit) { onDispose { currentOnRestyleHeight(0) } }
                    TextSheet(
                        state = sheet,
                        recentColours = state.recentColours,
                        fonts = fonts,
                        actions = actions.text,
                        colours =
                            ColourActions(
                                onSelect = actions.style.onColourSelect,
                                onCustomClick = actions.style.onCustomColourClick,
                                onEyedropperClick = actions.style.onEyedropperClick,
                            ),
                        onDismiss = actions.onSheetDismiss,
                        modifier = Modifier.onSizeChanged { onRestyleSheetHeightChange(it.height) },
                        snackbar = snackbar.takeUnless { wide },
                        inPanel = wide,
                    )
                }
            }

            null -> {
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
        is EditorDialog.CustomColour -> {
            CustomColourDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.RulerAngle -> {
            RulerAngleDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.BrushSize -> {
            BrushSizeDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.CropSize -> {
            CropSizeDialog(
                dialog = dialog,
                onType = actions.crop.onSizeType,
                onKeepRatioChange = actions.crop.onKeepRatioChange,
                onConfirm = actions.onDialogConfirm,
                onDismiss = actions.onDialogDismiss,
            )
        }

        is EditorDialog.RenameLayer -> {
            RenameLayerDialog(dialog, actions.onDialogTextChange, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        is EditorDialog.RemoveFont -> {
            RemoveFontDialog(dialog.font, actions.onDialogConfirm, actions.onDialogDismiss)
        }

        null -> {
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
    onSizeHold: (Boolean) -> Unit,
) {
    val bars = WindowInsets.barsAndCutout
    // A pick from the image and match angle put a strip in place of the tools
    val picking = state.pick != null || (state.ruler.isOn && state.ruler.matchingAngle)
    val zoomChip: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            ZoomChip(zoomPercent = viewState.zoomPercent, rotation = viewState.rotationShown, onClick = viewState::reset)
            if (!picking) CropButton(actions.crop.onCropClick)
        }
    }
    val left = WindowInsets.sidesBeyond(Layout.screenMargin).only(WindowInsetsSides.Left)
    Box(Modifier.fillMaxSize().then(if (wide != null) Modifier.windowInsetsPadding(left) else Modifier)) {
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
                    // The transform menu has the angle on its tab
                    val turn = editState.turn.takeIf { state.selection.layer?.transform == null }
                    when {
                        // A phone's pressed Original button stands on this line and says the same
                        comparing && wide != null -> ComparePill()

                        twist != null -> SnapReadout(angle = twist.shown, snapped = twist.step != null && twist.turned)

                        // Counterclockwise on screen counts up, as ruler angles do
                        turn != null -> SnapReadout(angle = shownTurnToSource(turn.degrees, state.document.transform), snapped = false)
                    }
                },
                // The image is centred right of the toolbar, also where the bar runs above the toolbar
                startInset = if (wide?.toolbarBesideBar == false) SideToolbarSpace - Layout.screenMargin else Spacing.s0,
                end = {
                    when {
                        picking -> {
                            Unit
                        }

                        // It stays while compare is held, since the finger holding it is on it
                        state.tool == EditorTool.Hand -> {
                            if (wide == null) OriginalButton(comparing, actions.onCompareChange, pill = true)
                        }

                        state.tool == EditorTool.Brush && state.draw.isAvailable -> {
                            MagnifierButton(
                                state.magnifier,
                                actions.onMagnifierClick,
                            )
                        }
                    }
                },
            )
        }
        if (wide != null && state.pick == null) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .windowInsetsPadding(bars.only(WindowInsetsSides.Vertical))
                        .padding(horizontal = Layout.screenMargin, vertical = Spacing.s8),
            ) {
                SideToolbar(
                    tool = state.tool,
                    actions = actions.toolbar(),
                    erasing = state.erasing,
                    rulerOn = state.ruler.isOn,
                )
            }
        }
        if (wide == null) {
            // Under the top bar at most, where a short window scrolls the transform menu
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = Sizes.controlLarge + Spacing.s8),
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (state.typing != null) {
                    PanelSurface {
                        val insets =
                            WindowInsets.ime
                                .union(
                                    WindowInsets.navigationBars,
                                ).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                        TypingBar(actions.text, Modifier.windowInsetsPadding(insets).padding(vertical = Spacing.s8))
                    }
                    return@Box
                }
                HistoryToastAnchor(state, actions) { EditorPanel(state, rulerState, editState, matchAngle, actions, onSizeHold) }
            }
        } else {
            FloatingOptions(
                state = state,
                comparing = comparing,
                rulerState = rulerState,
                editState = editState,
                matchAngle = matchAngle,
                actions = actions,
                onSizeHold = onSizeHold,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private fun EditorActions.toolbar(): ToolbarActions =
    ToolbarActions(
        onToolSelect = onToolSelect,
        onRulerClick = ruler.onToggle,
    )

/** Names an undo or redo in a toast above [content], as the start screen's Paste image does with its reason. */
@Composable
private fun HistoryToastAnchor(
    state: EditorUiState.Ready,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        content()
        PillToast(
            request = state.historyMove,
            text = { it.text() },
            onShow = actions.onHistoryMoveShow,
            modifier = Modifier.aboveAnchor(Spacing.s12).padding(horizontal = Layout.screenMargin),
        )
    }
}

/** The docked panel of a phone, with what the picked tool, match angle or a pick for the style sheet shows. */
@Composable
private fun EditorPanel(
    state: EditorUiState.Ready,
    rulerState: RulerViewState,
    editState: CanvasEditState,
    matchAngle: Int?,
    actions: EditorActions,
    onSizeHold: (Boolean) -> Unit,
) {
    DockedPanel {
        state.pick?.let { pick ->
            PickStrip(pick, actions.onPickCancel, docked = true)
            return@DockedPanel
        }
        val ruler = state.ruler
        val matching = ruler.isOn && ruler.matchingAngle
        val transformed = state.selection.layer?.takeIf { it.transform != null && !matching }
        PanelRows(
            options =
                when {
                    matching -> {
                        {
                            MatchAngleStrip(
                                liveAngle = matchAngle.takeIf { rulerState.match != null },
                                lift = ruler.matchAngleLift,
                                onCancel = actions.ruler.onMatchAngleCancel,
                                docked = true,
                            )
                        }
                    }

                    // The Hand has nothing of its own here, so without the ruler the panel is the tools alone
                    state.tool == EditorTool.Hand && !ruler.isOn -> {
                        null
                    }

                    else -> {
                        {
                            val end = rulerMenu(state, actions, raised = false)
                            when (state.tool) {
                                EditorTool.Hand -> {
                                    OptionsRow(end = end) {}
                                }

                                EditorTool.Brush -> {
                                    BrushOptions(state, actions, onSizeHold, end)
                                }

                                EditorTool.Text -> {
                                    TextHint(end, docked = true)
                                }

                                EditorTool.Select, EditorTool.Pointer -> {
                                    LayerToolOptions(state, editState, actions, end, docked = true)
                                }
                            }
                        }
                    }
                },
            transform = transformed?.let { layer -> { TransformControls(state, layer, editState, actions) } },
        ) {
            DockedToolbar(
                tool = state.tool,
                actions = actions.toolbar(),
                erasing = state.erasing,
                rulerOn = ruler.isOn,
            )
        }
    }
}

@Composable
private fun BrushOptions(
    state: EditorUiState.Ready,
    actions: EditorActions,
    onSizeHold: (Boolean) -> Unit,
    end: (@Composable () -> Unit)?,
) {
    BrushOptionsRow(
        brush = state.brush,
        imageSize = state.document.imageSize,
        draw = state.draw,
        actions = actions.brush,
        onSizeHold = onSizeHold,
        options = {
            OptionsButton(state.newLayerStyle.takeUnless { state.erasing }, actions.onStyleClick)
        },
        erasing = state.erasing,
        end = end,
    )
}

/** What the brush's bar keeps clear at the bottom of a wide window: the margin it has at its sides, above any navigation bar. */
private val brushBarInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.add(WindowInsets(bottom = Layout.screenMargin))

/** What floats at the bottom of a wide window: match angle's strip, the transform menu, and the options row or the brush's bar. */
@Composable
private fun FloatingOptions(
    state: EditorUiState.Ready,
    comparing: Boolean,
    rulerState: RulerViewState,
    editState: CanvasEditState,
    matchAngle: Int?,
    actions: EditorActions,
    onSizeHold: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.typing != null) {
        val above = brushBarInsets.union(WindowInsets.ime.add(WindowInsets(bottom = Spacing.s8)))
        BrushBar(
            modifier.windowInsetsPadding(above.only(WindowInsetsSides.Bottom)).padding(start = SideToolbarSpace, end = Layout.screenMargin),
        ) {
            TypingBar(actions.text)
        }
        return
    }
    val hasBar = state.tool == EditorTool.Brush && state.pick == null
    val insets = if (hasBar) brushBarInsets else WindowInsets.pageBottom
    val bottom =
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))
            .padding(start = SideToolbarSpace - Layout.screenMargin)
    val strip = Modifier.padding(horizontal = Layout.screenMargin).widthIn(max = Layout.editorContentWidth)
    HistoryToastAnchor(state, actions, bottom) {
        state.pick?.let { pick ->
            PickStrip(pick, actions.onPickCancel, strip)
            return@HistoryToastAnchor
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.s12),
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
            state.selection.layer?.takeIf { it.transform != null }?.let { layer ->
                TransformCard(state, layer, editState, actions, strip)
            }
            val end = rulerMenu(state, actions, raised = !hasBar)
            when (state.tool) {
                // The row stays while compare is held, since the finger holding it is on its button
                EditorTool.Hand -> {
                    OptionsRow(end = end) { OriginalButton(comparing, actions.onCompareChange) }
                }

                EditorTool.Brush -> {
                    BrushBar(Modifier.padding(horizontal = Layout.screenMargin)) { BrushOptions(state, actions, onSizeHold, end) }
                }

                EditorTool.Text -> {
                    TextHint(end, docked = false)
                }

                EditorTool.Select, EditorTool.Pointer -> {
                    LayerToolOptions(state, editState, actions, end, docked = false)
                }
            }
        }
    }
}

/** The ruler menu's button that every tool's row pins at its end, or null while match angle's strip has the way out. */
private fun rulerMenu(
    state: EditorUiState.Ready,
    actions: EditorActions,
    raised: Boolean,
): (@Composable () -> Unit)? {
    val ruler = state.ruler
    if (!ruler.isOn || ruler.matchingAngle) return null
    return { RulerMenuButton(ruler.activeSnapStep, actions.ruler, raised = raised) }
}

/**
 * The options of Select and the pointer: the selected layer's or group's, the four shapes or the pointer's hint. These two
 * tools snap to layers, so the switch for it stands at the row's end, before the ruler menu's button in [rulerMenu].
 */
@Composable
private fun LayerToolOptions(
    state: EditorUiState.Ready,
    editState: CanvasEditState,
    actions: EditorActions,
    rulerMenu: (@Composable () -> Unit)?,
    docked: Boolean,
) {
    val selection = state.selection
    // The buttons' touch areas meet, which leaves 4 dp between their edges
    val end: @Composable () -> Unit = {
        Row {
            ToggleChip(
                icon = R.drawable.ic_magnet,
                label = stringResource(R.string.settings_snap_to_layers),
                on = state.snapToLayers,
                onClick = actions.selection.onSnapToLayersClick,
                raised = !docked,
            )
            rulerMenu?.invoke()
        }
    }
    val layer = selection.layer?.takeIf { it.layer != null }
    when {
        layer != null -> {
            LayerOptionsRow(
                selection = layer,
                actions = actions.layers.forLayer(layer.id).copy(onTextSettingsClick = actions.text.onSettingsClick),
                refusedDrag = editState.refusedDrag,
                onRefusedDragShow = { editState.refusedDrag = null },
                end = end,
            )
        }

        selection.group.isNotEmpty() -> {
            GroupOptionsRow(
                count = selection.group.size,
                hidden = selection.groupHidden,
                onHiddenToggle = actions.layers.onGroupHiddenToggle,
                onDeleteClick = actions.layers.onGroupDeleteClick,
                end = end,
            )
        }

        state.tool == EditorTool.Select -> {
            SelectShapeRow(
                shape = selection.shape,
                squareForms = selection.squareForms,
                onSelect = actions.selection.onShapeSelect,
                end = {
                    Row {
                        OptionsButton(state.newLayerStyle, actions.onStyleClick, raised = !docked)
                        end()
                    }
                },
            )
        }

        else -> {
            OptionsPlace(end = end) { padding -> ToolHint(stringResource(R.string.editor_pointer_hint), Modifier.padding(padding), docked) }
        }
    }
}

@Composable
private fun TextHint(
    end: (@Composable () -> Unit)?,
    docked: Boolean,
) = OptionsPlace(end = end) { padding -> ToolHint(stringResource(R.string.text_hint), Modifier.padding(padding), docked) }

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

// Steps below this tick many times per turn, which Android's frequent tick is made for
private const val FINE_STEP = 5
private const val HALF_TURN = 180
