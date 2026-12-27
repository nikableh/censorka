package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import moe.nikableh.censorka.di.EditorViewModelFactory
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.RenderedArea
import moe.nikableh.censorka.domain.render.latestRenders
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.render.LiveSource
import moe.nikableh.censorka.render.PreviewImages
import moe.nikableh.censorka.render.PreviewPage
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.previewMaxSide
import moe.nikableh.censorka.ui.IMAGES_ONLY
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.clipboardImageUri
import moe.nikableh.censorka.ui.currentWindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel
import moe.nikableh.censorka.ui.editor.ImageRequest
import moe.nikableh.censorka.ui.export.EditorRequest

/**
 * [leaveRequested] is set once a share arrives. The editor then leaves as back does and calls [onLeaveRequestConsume].
 * When the draft cannot be deleted it stays open and says so, as after back, and the share waits on the start screen.
 *
 * [editorRequest] is Show from Export. The editor applies it once it is ready and calls
 * [onEditorRequestConsume].
 */
@Composable
fun EditorRoute(
    draft: DraftId,
    previewRendering: PreviewRendering,
    fonts: AndroidFonts,
    leaveRequested: Boolean,
    onLeave: () -> Unit,
    onLeaveRequestConsume: () -> Unit,
    onOpenExport: () -> Unit,
    editorRequest: EditorRequest?,
    onEditorRequestConsume: () -> Unit,
    viewModel: EditorViewModel = assistedMetroViewModel<EditorViewModel, EditorViewModelFactory> { create(draft) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? EditorUiState.Ready
    val window = LocalWindowInfo.current.containerSize
    val maxSide = remember(window) { previewMaxSide(window.width, window.height) }

    val photo by produceState<Bitmap?>(null, ready?.files, maxSide) {
        val path = ready?.files?.sourcePath ?: return@produceState
        val decoded = previewRendering.decode(path, maxSide)
        if (decoded == null) viewModel.onImageUnreadable() else value = decoded
    }
    // One page per image keeps smart fill medians across undo and redraws. A source that does not open at full resolution
    // fails the first render or read that needs it, which reports the image unreadable
    val photoPage = rememberPage(previewRendering, photo, ready, corners = null)
    val corners = ready?.document?.corners
    val flatPage = rememberPage(previewRendering, photo, ready.takeIf { corners != null }, corners)
    val page = if (corners == null) photoPage else flatPage
    // The last render stays on screen while the next one runs, so an undo never flashes an empty canvas. A slider
    // moving one layer, in the Change style sheet or on preview opacity, lets the running render land, so the canvas
    // follows it. Any other change cancels it, so a preview that an undo made out of date never lands
    val preview by produceState<PreviewImages?>(null, page, ready?.fontsRevision) {
        val drawnOn = page ?: return@produceState
        var previous: Document? = null
        snapshotFlow {
            (state as? EditorUiState.Ready)?.let { it.document to it.slidingLayer }
        }.filterNotNull()
            // The page for these corners comes in a moment and starts this over
            .filter { drawnOn.holds(it.first) }
            .distinctUntilChangedBy { it.first }
            .latestRenders({ (document, restyled) ->
                val restyle = restyled != null && previous?.without(restyled) == document.without(restyled)
                previous = document
                restyle
            }) { previewRendering.render(it.first, drawnOn) }
            .collect { rendered -> if (rendered == null) viewModel.onImageUnreadable() else value = rendered }
    }
    AddedImageRequests(
        request = ready?.addImage?.request,
        onImagePick = viewModel::onImageChosen,
        onClipboardImageMissing = viewModel::onClipboardImageMissing,
        onRequestConsume = viewModel::onImageRequestHandled,
    )
    FontFileRequest(
        requested = ready?.textSheet?.fonts?.fileRequest == true,
        onFontPick = viewModel::onFontFileChosen,
        onRequestConsume = viewModel::onFontFileRequestHandled,
    )
    val cropSource = rememberCropSource(previewRendering, photo, photoPage, ready)
    // Wrapped once, so the layer thumbnails that show it are not drawn again for every preview
    val original = remember(preview?.original) { preview?.original?.asImageBitmap() }
    val images =
        remember(preview, original, cropSource) {
            preview?.let { shown ->
                original?.let { EditorImages(it, shown.redacted.asImageBitmap(), shown.document, cropSource) }
            }
        }
    ReportDrawnWhen { images != null }
    var comparing by remember { mutableStateOf(false) }
    val viewState = remember { CanvasViewState() }
    val toolState = remember { CanvasToolState() }
    val rulerState = remember { RulerViewState() }
    val currentDocument by rememberUpdatedState(ready?.document)
    val currentPage by rememberUpdatedState(page)
    val pixels =
        remember(previewRendering, viewModel) {
            object : EditorPixels {
                // Kept, so renders while a finger moves do not shrink the preview again
                private var liveSource: LiveSource? = null

                override fun eyedropperReads(): EyedropperReads {
                    // Small reads are cheap, so only a render that grew over a blur or pixelate layer is kept
                    var kept: RenderedArea? = null
                    return EyedropperReads { rect ->
                        val document = currentDocument ?: return@EyedropperReads null
                        val drawnOn = currentPage?.takeIf { it.holds(document) } ?: return@EyedropperReads null
                        val area = previewRendering.region(document, drawnOn.sampler, rect, kept)
                        if (area == null) {
                            viewModel.onImageUnreadable()
                            return@EyedropperReads null
                        }
                        if (area.grown) kept = area
                        area.cut(rect)
                    }
                }

                override suspend fun brushPatch(
                    redacted: ImageBitmap,
                    style: RedactionStyle,
                    reference: Float,
                    previewScale: Float,
                    area: PixelRect,
                    screenStep: Float,
                ): EffectPatch? =
                    previewRendering
                        .brushPatch(redacted.asAndroidBitmap(), style, reference, previewScale, area, screenStep)
                        ?.let { EffectPatch(it.bitmap.asImageBitmap(), it.area) }

                override suspend fun livePatch(
                    from: Document,
                    to: Document,
                    visible: PixelRect,
                    screenScale: Float,
                ): LivePatch? {
                    val drawnOn = currentPage?.takeIf { it.holds(to) } ?: return null
                    val source = liveSource(drawnOn, to, screenScale)
                    return previewRendering.change(from, to, source, visible, drawnOn.sampler)?.toLivePatch(to.imageSize)
                }

                override suspend fun heldLook(
                    images: EditorImages,
                    to: Document,
                    held: LayerId,
                    visible: PixelRect,
                    screenScale: Float,
                    kept: HeldLook?,
                ): HeldLook? {
                    val drawnOn = currentPage?.takeIf { it.holds(to) } ?: return null
                    val source = liveSource(drawnOn, to, screenScale)
                    return previewRendering.held(images.document, to, held, source, visible, drawnOn.sampler, kept?.render) {
                        it.toHeldLook(images, to, held, kept)
                    }
                }

                private fun liveSource(
                    page: PreviewPage,
                    document: Document,
                    screenScale: Float,
                ): LiveSource {
                    val bitmap = page.bitmap
                    val scale = LiveSource.scaleFor(screenScale * document.imageSize.width / bitmap.width)
                    val source = liveSource?.takeIf { it.base === bitmap && it.scale == scale } ?: LiveSource(bitmap, scale)
                    liveSource = source
                    return source
                }
            }
        }

    val layout = currentWindowLayout()
    val currentLayout by rememberUpdatedState(layout)

    // Leaving always goes through the ViewModel, which keeps or deletes the draft first
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = state == EditorUiState.Loading || ready?.closed == false,
        onBackCompleted = {
            // Back while the image waits for a pick, match angle waits or crop is open leaves that mode, as its Cancel does. A
            // bottom sheet takes back itself, and a side panel goes back to the layers here
            val current = viewModel.uiState.value as? EditorUiState.Ready
            when {
                current?.pick != null -> {
                    viewModel.onPickCancelled()
                }

                current?.ruler?.matchingAngle == true -> {
                    viewModel.onMatchAngleCancelled()
                }

                current?.crop != null && current.dialog == null -> {
                    viewModel.onCropCancelled()
                }

                currentLayout == WindowLayout.Wide && current?.sheet.let { it != null && it != EditorSheet.Layers } -> {
                    viewModel.onSheetDismissed()
                }

                current?.typing != null -> {
                    viewModel.onTypingDone()
                }

                else -> {
                    viewModel.onCloseClicked()
                }
            }
        },
    )
    val currentOnLeave by rememberUpdatedState(onLeave)
    LaunchedEffect(ready?.closed) {
        if (ready?.closed == true) {
            viewModel.onClosedHandled()
            currentOnLeave()
        }
    }
    val currentOnOpenExport by rememberUpdatedState(onOpenExport)
    LaunchedEffect(ready?.openExport) {
        if (ready?.openExport == true) {
            viewModel.onExportOpened()
            currentOnOpenExport()
        }
    }
    val currentOnEditorRequestConsume by rememberUpdatedState(onEditorRequestConsume)
    LaunchedEffect(editorRequest, ready != null) {
        if (editorRequest == null || ready == null) return@LaunchedEffect
        when (editorRequest) {
            EditorRequest.ShowHiddenLayers -> viewModel.onShowHiddenLayersRequested()
        }
        currentOnEditorRequestConsume()
    }
    val currentOnLeaveRequestConsume by rememberUpdatedState(onLeaveRequestConsume)
    LaunchedEffect(leaveRequested, state::class) {
        if (!leaveRequested) return@LaunchedEffect
        when (state) {
            is EditorUiState.Ready -> viewModel.onCloseClicked()

            // Nothing to export on the failure screen, so it leaves the way its Back button does
            is EditorUiState.Failed -> currentOnLeave()

            EditorUiState.Loading -> return@LaunchedEffect
        }
        currentOnLeaveRequestConsume()
    }

    EditorScreen(
        state = state,
        images = images,
        comparing = comparing,
        viewState = viewState,
        toolState = toolState,
        pixels = pixels,
        rulerState = rulerState,
        layout = layout,
        layerPictures = key(ready?.fontsRevision) { rememberLayerPictures(previewRendering, ready) },
        fonts = fonts,
        actions =
            remember(viewModel) {
                editorActions(
                    viewModel = viewModel,
                    viewState = viewState,
                    onCompareChange = { comparing = it },
                    onLeave = { currentOnLeave() },
                )
            },
    )
}

/** Gets the image Open image or Paste image in the New layer menu asks for. */
@Composable
private fun AddedImageRequests(
    request: ImageRequest?,
    onImagePick: (String) -> Unit,
    onClipboardImageMissing: () -> Unit,
    onRequestConsume: () -> Unit,
) {
    val context = LocalContext.current
    val currentOnImagePick by rememberUpdatedState(onImagePick)
    val currentOnClipboardImageMissing by rememberUpdatedState(onClipboardImageMissing)
    val currentOnRequestConsume by rememberUpdatedState(onRequestConsume)
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) currentOnImagePick(uri.toString())
        }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(request, windowFocused) {
        when (request) {
            null -> {
                return@LaunchedEffect
            }

            ImageRequest.Pick -> {
                picker.launch(IMAGES_ONLY)
            }

            ImageRequest.Paste -> {
                // The sheet and its menu still have the focus as they close, and only the focused window reads the clipboard
                if (!windowFocused) return@LaunchedEffect
                val uri = context.clipboardImageUri()
                if (uri != null) currentOnImagePick(uri.toString()) else currentOnClipboardImageMissing()
            }
        }
        currentOnRequestConsume()
    }
}

/** Lets the user pick the file Add a font file asks for. */
@Composable
private fun FontFileRequest(
    requested: Boolean,
    onFontPick: (String) -> Unit,
    onRequestConsume: () -> Unit,
) {
    val currentOnFontPick by rememberUpdatedState(onFontPick)
    val currentOnRequestConsume by rememberUpdatedState(onRequestConsume)
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) currentOnFontPick(uri.toString())
        }
    LaunchedEffect(requested) {
        if (!requested) return@LaunchedEffect
        picker.launch(FONT_FILES)
        currentOnRequestConsume()
    }
}

// Many apps save a font as a file of no known type
private val FONT_FILES =
    arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")

/** A small copy of each image and text that is a layer, for the layers sheet. An image is decoded once while a layer shows it. */
@Composable
private fun rememberLayerPictures(
    rendering: PreviewRendering,
    ready: EditorUiState.Ready?,
): Map<LayerId, ImageBitmap> {
    val rows =
        ready
            ?.layersPanel
            ?.rows
            .orEmpty()
    val paths =
        rows
            .mapNotNull { row -> row.imagePath?.let { (row.layer.shape as LayerShape.Image).id to it } }
            .toMap()
    val images by produceState(emptyMap(), rendering, paths) {
        value = value.filterKeys { it in paths }
        for ((id, path) in paths - value.keys) {
            rendering.decode(path, THUMBNAIL_SIDE)?.let { value = value + (id to it.asImageBitmap()) }
        }
    }
    val texts = rows.mapNotNull { row -> (row.layer.shape as? LayerShape.Text)?.let { row.layer.id to it } }.toMap()
    val drawn by produceState(emptyMap<LayerId, Pair<LayerShape.Text, ImageBitmap>>(), rendering, texts) {
        value = value.filterKeys { it in texts }
        for ((id, text) in texts) {
            // A drag moves the box and leaves the picture as it is
            if (value[id]?.first?.framedBy(text.frame) != text) value = value + (id to (text to rendering.thumbnail(text, THUMBNAIL_SIDE)))
        }
    }
    return rows
        .mapNotNull { row ->
            val picture = (row.layer.shape as? LayerShape.Image)?.let { images[it.id] } ?: drawn[row.layer.id]?.second
            picture?.let { row.layer.id to it }
        }.toMap()
}

// The layer row's 40 dp slot at up to 4 pixels a dp
private const val THUMBNAIL_SIDE = 160

/** The page of [corners] in the decoded [photo] of [ready], closed when either changes. Null until it is made. */
@Composable
private fun rememberPage(
    rendering: PreviewRendering,
    photo: Bitmap?,
    ready: EditorUiState.Ready?,
    corners: PageCorners?,
): PreviewPage? {
    val files = ready?.files
    val photoSize = ready?.document?.photoSize
    val page by produceState<PreviewPage?>(null, photo, files, photoSize, corners) {
        value = null
        if (photo == null || files == null || photoSize == null) return@produceState
        rendering.page(files, photo, photoSize, corners).use {
            value = it
            awaitCancellation()
        }
    }
    return page
}

/** Crop's pictures for the open session. One render of the photo lasts all of it, and one of the page until its corners change. */
@Composable
private fun rememberCropSource(
    rendering: PreviewRendering,
    photo: Bitmap?,
    photoPage: PreviewPage?,
    ready: EditorUiState.Ready?,
): CropSource? {
    val document = ready?.document?.takeIf { ready.crop != null }
    val corners = ready?.crop?.edit?.corners
    val whole by produceState<ImageBitmap?>(null, photoPage, document) {
        value = null
        if (photoPage == null || document == null) return@produceState
        value = rendering.render(document.withCorners(null).copy(transform = ImageTransform()), photoPage)?.redacted?.asImageBitmap()
    }
    val flat by produceState<Pair<PageCorners, ImageBitmap>?>(null, photo, document, corners) {
        if (photo == null || document == null || corners == null) return@produceState
        rendering.page(ready.files, photo, document.photoSize, corners).use { page ->
            val rendered = rendering.render(document.withCorners(corners).copy(transform = ImageTransform()), page)
            value = rendered?.let { corners to it.redacted.asImageBitmap() }
        }
    }
    return remember(whole, flat) { whole?.let { CropSource(it, flat?.second, flat?.first) } }
}

/** Every editor callback bound to [viewModel]. The Compose tests drive the real ViewModel through it. */
internal fun editorActions(
    viewModel: EditorViewModel,
    viewState: CanvasViewState,
    onCompareChange: (Boolean) -> Unit,
    onLeave: () -> Unit,
): EditorActions =
    EditorActions(
        onCloseClick = viewModel::onCloseClicked,
        onExportClick = viewModel::onExportClicked,
        onUndoClick = viewModel::onUndoClicked,
        onRedoClick = viewModel::onRedoClicked,
        onHistoryMoveShow = viewModel::onHistoryMoveShown,
        onHistoryClick = viewModel::onHistoryClicked,
        onHistoryStepClick = viewModel::onHistoryStepClicked,
        onSheetDismiss = viewModel::onSheetDismissed,
        brush =
            BrushOptionsActions(
                onNewLayerClick = viewModel::onNewLayerClicked,
                onSizeChange = viewModel::onBrushSizeChanged,
                onSizeRelease = viewModel::onBrushSizeReleased,
                onSizeClick = viewModel::onBrushSizeClicked,
            ),
        onDialogDismiss = viewModel::onDialogDismissed,
        onUserMessageShown = viewModel::onUserMessageShown,
        onCompareChange = onCompareChange,
        onLeave = onLeave,
        onBrushStep = viewModel::onBrushStepped,
        onStyleClick = viewModel::onStyleClicked,
        onMagnifierClick = viewModel::onMagnifierToggled,
        onStrokeDrawn = viewModel::onStrokeDrawn,
        style =
            StyleSheetActions(
                onKindSelect = viewModel::onStyleKindSelected,
                onStrengthChange = viewModel::onStyleStrengthChanged,
                onColourSelect = viewModel::onStyleColourSelected,
                onBrushCapsSelect = viewModel::onBrushCapsSelected,
                onCustomColourClick = viewModel::onCustomColourClicked,
                onEyedropperClick = viewModel::onEyedropperClicked,
                onStrengthPickClick = viewModel::onStrengthPickClicked,
                onHintDismiss = viewModel::onStyleHintDismissed,
            ),
        onColourPick = viewModel::onColourPicked,
        onStrengthTap = viewModel::onStrengthTapped,
        onPickCancel = viewModel::onPickCancelled,
        onDialogTextChange = viewModel::onDialogTextChanged,
        onDialogConfirm = viewModel::onDialogConfirmed,
        ruler =
            RulerActions(
                onToggle = { viewModel.onRulerToggled(viewState.rotationDegrees) },
                onRotate = viewModel::onRulerRotated,
                onAngleClick = viewModel::onRulerAngleClicked,
                onReset = viewModel::onRulerReset,
                onSnapStepSelect = viewModel::onSnapStepSelected,
                onMatchAngleClick = viewModel::onMatchAngleClicked,
                onMatchAngleFinish = viewModel::onMatchAngleFinished,
                onMatchAngleCancel = viewModel::onMatchAngleCancelled,
            ),
        onToolSelect = viewModel::onToolSelected,
        onLayersClick = viewModel::onLayersClicked,
        selection =
            SelectionActions(
                onSnapToLayersClick = viewModel::onSnapToLayersToggled,
                onShapeSelect = viewModel::onSelectionShapeSelected,
                onRegionDraw = viewModel::onRegionDrawn,
                onImageTap = viewModel::onImageTapped,
                onLayerChange = viewModel::onLayerChanged,
                onGroupMove = viewModel::onGroupMoved,
                onLayerReshape = viewModel::onLayerReshaped,
                onLayerTransform = viewModel::onLayerTransformed,
                onCornerMark = viewModel::onCornerMarked,
            ),
        layers =
            LayerActions(
                onEmptyLayerClick = viewModel::onNewLayerClicked,
                onOpenImageClick = viewModel::onOpenImageClicked,
                onPasteImageClick = viewModel::onPasteImageClicked,
                onClipboardChange = viewModel::onClipboardChanged,
                onStyleClick = viewModel::onLayerStyleClicked,
                transform =
                    TransformActions(
                        onClick = viewModel::onTransformClicked,
                        onTabSelect = viewModel::onTransformTabSelected,
                        onLockToggle = viewModel::onTransformLockToggled,
                        onLinkToggle = viewModel::onTransformLinkToggled,
                        onStep = viewModel::onTransformStepped,
                        onResetClick = viewModel::onTransformResetClicked,
                    ),
                onGroupHiddenToggle = viewModel::onGroupHiddenToggled,
                onGroupDeleteClick = viewModel::onGroupDeleteClicked,
                onNudge = { viewModel.onLayerNudged(it) },
                onNudgeRepeat = { viewModel.onLayerNudged(it, continues = true) },
                onRemoveCornerClick = viewModel::onCornerRemoveClicked,
                onDuplicateClick = viewModel::onLayerDuplicateClicked,
                onHiddenToggle = viewModel::onLayerHiddenToggled,
                onLockedToggle = viewModel::onLayerLockedToggled,
                onDeleteClick = viewModel::onLayerDeleteClicked,
                onOpacityChange = viewModel::onLayerOpacityChanged,
                onOpacityRelease = viewModel::onLayerOpacityReleased,
                onRenameClick = viewModel::onLayerRenameClicked,
                onLocateClick = viewModel::onLayerLocateClicked,
                onLocated = viewModel::onLayerLocated,
                onCheck = viewModel::onLayerChecked,
                onSelect = viewModel::onLayerSelected,
                onReorder = viewModel::onLayerReordered,
                onPanelDeleteClick = viewModel::onPanelDeleteClicked,
                onMergeDownClick = viewModel::onMergeDownClicked,
            ),
        crop =
            CropActions(
                onCropClick = viewModel::onCropClicked,
                onTurnLeftClick = viewModel::onCropTurnLeftClicked,
                onTurnRightClick = viewModel::onCropTurnRightClicked,
                onFlipHorizontalClick = viewModel::onCropFlipHorizontalClicked,
                onFlipVerticalClick = viewModel::onCropFlipVerticalClicked,
                onStraightenChange = viewModel::onCropStraightenChanged,
                onAspectSelect = viewModel::onCropAspectSelected,
                onDrag = viewModel::onCropDragged,
                onSizeClick = viewModel::onCropSizeClicked,
                onSizeType = viewModel::onCropSizeTyped,
                onKeepRatioChange = viewModel::onCropRatioKept,
                onCornersClick = viewModel::onCropCornersClicked,
                onCornersDrag = viewModel::onCropCornersDragged,
                onCornersDoneClick = viewModel::onCropCornersDoneClicked,
                onResetClick = viewModel::onCropResetClicked,
                onApplyClick = viewModel::onCropApplyClicked,
                onCancel = viewModel::onCropCancelled,
            ),
        text =
            TextActions(
                onWordsType = viewModel::onWordsTyped,
                onWordsRefuse = viewModel::onWordsRefused,
                onTypingDone = viewModel::onTypingDone,
                onSettingsClick = viewModel::onTextSettingsClicked,
                onTabSelect = viewModel::onTextTabSelected,
                onLookChange = viewModel::onTextLookChanged,
                onSizeChange = viewModel::onTextSizeChanged,
                fonts =
                    FontActions(
                        onOpen = viewModel::onFontsClicked,
                        onClose = viewModel::onFontsClosed,
                        onSourceSelect = viewModel::onFontSourceSelected,
                        onSelect = viewModel::onFontSelected,
                        onCondensedBlackSelect = viewModel::onCondensedBlackSelected,
                        onAddClick = viewModel::onAddFontClicked,
                        onRemoveClick = viewModel::onRemoveFontClicked,
                    ),
            ),
    )

private fun Document.without(id: LayerId): Document = copy(layers = layers.filterNot { it.id == id })
