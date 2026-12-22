package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.RenderedArea
import moe.nikableh.censorka.domain.render.latestRenders
import moe.nikableh.censorka.render.LiveSource
import moe.nikableh.censorka.render.PreviewImages
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.previewMaxSide
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.currentWindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel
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
    previewRendering: PreviewRendering,
    leaveRequested: Boolean,
    onLeave: () -> Unit,
    onLeaveRequestConsume: () -> Unit,
    onOpenExport: () -> Unit,
    editorRequest: EditorRequest?,
    onEditorRequestConsume: () -> Unit,
    viewModel: EditorViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? EditorUiState.Ready
    val window = LocalWindowInfo.current.containerSize
    val maxSide = remember(window) { previewMaxSide(window.width, window.height) }

    val base by produceState<Bitmap?>(null, ready?.sourcePath, maxSide) {
        val path = ready?.sourcePath ?: return@produceState
        val decoded = previewRendering.decode(path, maxSide)
        if (decoded == null) viewModel.onImageUnreadable() else value = decoded
    }
    val imageSize = ready?.document?.imageSize
    // One sampler per image keeps smart fill medians across undo and redraws. It opens on first use, and a source that
    // does not open then fails that render or read, which reports the image unreadable
    val sourcePath = ready?.sourcePath
    val sampler =
        remember(sourcePath, imageSize) {
            if (sourcePath == null || imageSize == null) null else previewRendering.sampler(sourcePath, imageSize)
        }
    DisposableEffect(sampler) { onDispose { sampler?.close() } }
    // The last render stays on screen while the next one runs, so an undo never flashes an empty canvas. A slider
    // moving one layer, in the Change style sheet or on preview opacity, lets the running render land, so the canvas
    // follows it. Any other change cancels it, so a preview that an undo made out of date never lands
    val preview by produceState<PreviewImages?>(null, base, sampler) {
        val bitmap = base ?: return@produceState
        val source = sampler ?: return@produceState
        var previous: Document? = null
        snapshotFlow {
            (state as? EditorUiState.Ready)?.let { it.document to it.slidingLayer }
        }.filterNotNull()
            .distinctUntilChangedBy { it.first }
            .latestRenders({ (document, restyled) ->
                val restyle = restyled != null && previous?.without(restyled) == document.without(restyled)
                previous = document
                restyle
            }) { previewRendering.render(it.first, bitmap, source) }
            .collect { rendered -> if (rendered == null) viewModel.onImageUnreadable() else value = rendered }
    }
    // Crop turns and flips the image as it is before any transform, so one render lasts the whole session
    val cropping = ready?.crop != null
    val cropSource by produceState<ImageBitmap?>(null, base, sampler, ready?.document, cropping) {
        value = null
        if (!cropping) return@produceState
        val bitmap = base ?: return@produceState
        val source = sampler ?: return@produceState
        val document = ready?.document ?: return@produceState
        value = previewRendering.render(document.copy(transform = ImageTransform()), bitmap, source)?.redacted?.asImageBitmap()
    }
    val images =
        remember(preview, cropSource) {
            preview?.let {
                EditorImages(
                    it.original.asImageBitmap(),
                    it.redacted.asImageBitmap(),
                    it.document,
                    cropSource,
                )
            }
        }
    ReportDrawnWhen { images != null }
    var comparing by remember { mutableStateOf(false) }
    val viewState = remember { CanvasViewState() }
    val toolState = remember { CanvasToolState() }
    val rulerState = remember { RulerViewState() }
    val currentDocument by rememberUpdatedState(ready?.document)
    val currentSampler by rememberUpdatedState(sampler)
    val currentBase by rememberUpdatedState(base)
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
                        val source = currentSampler ?: return@EyedropperReads null
                        val area = previewRendering.region(document, source, rect, kept)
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
                    val source = liveSource(to, screenScale) ?: return null
                    val sampled = currentSampler ?: return null
                    return previewRendering.change(from, to, source, visible, sampled)?.toLivePatch(to.imageSize)
                }

                override suspend fun heldLook(
                    images: EditorImages,
                    to: Document,
                    held: LayerId,
                    visible: PixelRect,
                    screenScale: Float,
                    kept: HeldLook?,
                ): HeldLook? {
                    val source = liveSource(to, screenScale) ?: return null
                    val sampled = currentSampler ?: return null
                    return previewRendering.held(images.document, to, held, source, visible, sampled, kept?.render) {
                        it.toHeldLook(images, to, held, kept)
                    }
                }

                private fun liveSource(
                    document: Document,
                    screenScale: Float,
                ): LiveSource? {
                    val bitmap = currentBase ?: return null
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
        isBackEnabled = ready != null && !ready.closed,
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
        actions =
            remember(viewModel) {
                editorActions(
                    viewModel = viewModel,
                    onCompareChange = { comparing = it },
                    onLeave = { currentOnLeave() },
                )
            },
    )
}

/** Every editor callback bound to [viewModel]. The Compose tests drive the real ViewModel through it. */
internal fun editorActions(
    viewModel: EditorViewModel,
    onCompareChange: (Boolean) -> Unit,
    onLeave: () -> Unit,
): EditorActions =
    EditorActions(
        onCloseClick = viewModel::onCloseClicked,
        onExportClick = viewModel::onExportClicked,
        onUndoClick = viewModel::onUndoClicked,
        onRedoClick = viewModel::onRedoClicked,
        onHistoryClick = viewModel::onHistoryClicked,
        onHistoryStepClick = viewModel::onHistoryStepClicked,
        onSheetDismiss = viewModel::onSheetDismissed,
        brush =
            BrushOptionsActions(
                onNewLayerClick = viewModel::onNewLayerClicked,
                onLoupeClick = viewModel::onLoupeToggled,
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
                onToggle = viewModel::onRulerToggled,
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
                onLayersFrame = viewModel::onLayersFramed,
                onGroupMove = viewModel::onGroupMoved,
                onLayerReshape = viewModel::onLayerReshaped,
                onLayerRotate = viewModel::onLayerRotated,
                onCornerMark = viewModel::onCornerMarked,
            ),
        layers =
            LayerActions(
                onAdjustClick = viewModel::onLayerAdjustClicked,
                onGroupHiddenToggle = viewModel::onGroupHiddenToggled,
                onGroupDeleteClick = viewModel::onGroupDeleteClicked,
                onNudge = { viewModel.onLayerNudged(it) },
                onNudgeRepeat = { viewModel.onLayerNudged(it, continues = true) },
                onGrowClick = viewModel::onLayerGrowClicked,
                onShrinkClick = viewModel::onLayerShrinkClicked,
                onGrowStepClick = viewModel::onGrowStepClicked,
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
                onResetClick = viewModel::onCropResetClicked,
                onApplyClick = viewModel::onCropApplyClicked,
                onCancel = viewModel::onCropCancelled,
            ),
    )

private fun Document.without(id: LayerId): Document = copy(layers = layers.filterNot { it.id == id })
