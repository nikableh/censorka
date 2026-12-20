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
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.domain.render.RenderedArea
import moe.nikableh.censorka.domain.render.latestRenders
import moe.nikableh.censorka.render.PreviewImages
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.render.previewMaxSide
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.currentWindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel
import moe.nikableh.censorka.ui.export.EditorRequest
import moe.nikableh.censorka.ui.message.MessageKey

/**
 * [leaveRequested] is set while a share waits for the editor to leave. The editor then leaves as back does, and calls
 * [onLeaveRequestDrop] when the draft cannot be deleted.
 *
 * [editorRequest] is Show or Review from Export. The editor applies it once it is ready and calls
 * [onEditorRequestConsume].
 */
@Composable
fun EditorRoute(
    previewRendering: PreviewRendering,
    leaveRequested: Boolean,
    onLeave: () -> Unit,
    onLeaveRequestDrop: () -> Unit,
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
    // follows it. Any other change cancels it, because a committed stroke stays drawn only until the next preview arrives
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
    // A selected layer is dragged in Compose over the preview rendered without it, so the move shows at frame rate
    val draggable =
        ready
            ?.selection
            ?.layer
            ?.takeIf { it.edit == Availability.Available }
            ?.id
    // Keyed on the other layers, so restyling the selected layer does not render this again on every slider step
    val others =
        remember(ready?.document, draggable) {
            val document = ready?.document
            if (document == null || draggable == null) null else document.without(draggable)
        }
    val withoutLayer by produceState<Pair<LayerId, ImageBitmap>?>(null, base, sampler, others, draggable) {
        val bitmap = base ?: return@produceState
        val source = sampler ?: return@produceState
        val document = others ?: return@produceState
        val id = draggable ?: return@produceState
        val rendered = previewRendering.render(document, bitmap, source)
        value = rendered?.let { id to it.redacted.asImageBitmap() }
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
        remember(preview, withoutLayer, cropSource) {
            preview?.let {
                EditorImages(
                    it.original.asImageBitmap(),
                    it.redacted.asImageBitmap(),
                    withoutLayer?.second,
                    withoutLayer?.first,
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
    val pixels =
        remember(previewRendering, viewModel) {
            object : EditorPixels {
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

                override suspend fun effect(
                    redacted: ImageBitmap,
                    style: RedactionStyle,
                    reference: Float,
                    previewScale: Float,
                ): ImageBitmap? = previewRendering.effect(redacted.asAndroidBitmap(), style, reference, previewScale)?.asImageBitmap()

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

                override suspend fun layerPatch(
                    without: ImageBitmap,
                    layer: Layer,
                    shape: LayerShape,
                    imageSize: ImageSize,
                    transform: ImageTransform,
                    screenStep: Float,
                ): EffectPatch? =
                    previewRendering
                        .layerPatch(without.asAndroidBitmap(), layer, shape, imageSize, transform, screenStep)
                        ?.let { EffectPatch(it.bitmap.asImageBitmap(), it.area) }
            }
        }

    val layout = currentWindowLayout()
    val currentLayout by rememberUpdatedState(layout)

    // Leaving always goes through the ViewModel, which keeps or deletes the draft first
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = ready != null && !ready.closed,
        onBackCompleted = {
            // Back while the eyedropper aims, match angle waits or crop is open leaves that mode, as its Cancel does. A
            // bottom sheet takes back itself, and a side panel goes back to the layers here
            val current = viewModel.uiState.value as? EditorUiState.Ready
            when {
                current?.pickingColour == true -> {
                    viewModel.onColourPickCancelled()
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
            EditorRequest.ReviewTemplateLayers -> viewModel.onReviewTemplateLayersRequested()
        }
        currentOnEditorRequestConsume()
    }
    val currentOnLeaveRequestDrop by rememberUpdatedState(onLeaveRequestDrop)
    LaunchedEffect(leaveRequested, state::class) {
        if (!leaveRequested) return@LaunchedEffect
        when (state) {
            is EditorUiState.Ready -> viewModel.onCloseClicked()

            // Nothing to export on the failure screen, so it leaves the way its Back button does
            is EditorUiState.Failed -> currentOnLeave()

            EditorUiState.Loading -> Unit
        }
    }
    LaunchedEffect(leaveRequested, ready?.userMessage) {
        if (leaveRequested && ready?.userMessage?.key == MessageKey.DraftNotDeleted) currentOnLeaveRequestDrop()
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
        onSnapToLayersClick = viewModel::onSnapToLayersToggled,
        onLoupeClick = viewModel::onLoupeToggled,
        onDialogDismiss = viewModel::onDialogDismissed,
        onUserMessageShown = viewModel::onUserMessageShown,
        onUserMessageAction = viewModel::onUserMessageActionClicked,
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
                onWidthChange = viewModel::onLayerWidthChanged,
                onBrushSizeChange = viewModel::onBrushSizeChanged,
                onBrushCapsSelect = viewModel::onBrushCapsSelected,
                onCustomColourClick = viewModel::onCustomColourClicked,
                onEyedropperClick = viewModel::onEyedropperClicked,
            ),
        onColourPick = viewModel::onColourPicked,
        onColourPickCancel = viewModel::onColourPickCancelled,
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
                onShapeSelect = viewModel::onSelectionShapeSelected,
                onRegionDraw = viewModel::onRegionDrawn,
                onImageTap = viewModel::onImageTapped,
                onLayerChange = viewModel::onLayerChanged,
                onLayerReshape = viewModel::onLayerReshaped,
                onCornerMark = viewModel::onCornerMarked,
            ),
        layers =
            LayerActions(
                onStyleClick = viewModel::onLayerStyleClicked,
                onAdjustClick = viewModel::onLayerAdjustClicked,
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
                onReorder = viewModel::onLayerReordered,
                onCheckedDeleteClick = viewModel::onCheckedLayersDeleteClicked,
                onSaveTemplateClick = viewModel::onSaveTemplateClicked,
            ),
        templates =
            TemplateActions(
                onTemplatesClick = viewModel::onTemplatesClicked,
                onApplyClick = viewModel::onTemplateApplyClicked,
                onOfferDismiss = viewModel::onTemplateOfferDismissed,
                onReviewUndoClick = viewModel::onTemplateReviewUndoClicked,
                onReviewDoneClick = viewModel::onTemplateReviewDoneClicked,
                onRenameClick = viewModel::onTemplateRenameClicked,
                onDeleteClick = viewModel::onTemplateDeleteClicked,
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
                onRectChange = viewModel::onCropRectChanged,
                onResetClick = viewModel::onCropResetClicked,
                onApplyClick = viewModel::onCropApplyClicked,
                onCancel = viewModel::onCropCancelled,
            ),
    )

private fun Document.without(id: LayerId): Document = copy(layers = layers.filterNot { it.id == id })
