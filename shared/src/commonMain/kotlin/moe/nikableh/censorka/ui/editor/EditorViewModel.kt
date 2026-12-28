package moe.nikableh.censorka.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.data.font.AddFontResult
import moe.nikableh.censorka.data.font.FontFailure
import moe.nikableh.censorka.data.font.FontShelf
import moe.nikableh.censorka.data.image.AddResult
import moe.nikableh.censorka.data.image.ImageAdder
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Drawn
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.PaintTarget
import moe.nikableh.censorka.domain.document.RecentColours
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StrokeTool
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextSize
import moe.nikableh.censorka.domain.document.area
import moe.nikableh.censorka.domain.document.currentWithout
import moe.nikableh.censorka.domain.document.draw
import moe.nikableh.censorka.domain.document.drawStroke
import moe.nikableh.censorka.domain.document.eraseRefusal
import moe.nikableh.censorka.domain.document.mergeRefusal
import moe.nikableh.censorka.domain.document.paintTarget
import moe.nikableh.censorka.domain.document.resolve
import moe.nikableh.censorka.domain.document.styles
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.HIT_SLOP_DP
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.MATCH_MIN_DISTANCE_DP
import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
import moe.nikableh.censorka.domain.geometry.MIN_POLYGON_CORNERS
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.PageGrab
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.RulerPlace
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.TransformTab
import moe.nikableh.censorka.domain.geometry.box
import moe.nikableh.censorka.domain.geometry.changeOf
import moe.nikableh.censorka.domain.geometry.clockwiseTurn
import moe.nikableh.censorka.domain.geometry.halfTurnRange
import moe.nikableh.censorka.domain.geometry.hasArea
import moe.nikableh.censorka.domain.geometry.hasStrengthToPick
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.geometry.isFinite
import moe.nikableh.censorka.domain.geometry.isValidRegion
import moe.nikableh.censorka.domain.geometry.keepsRatio
import moe.nikableh.censorka.domain.geometry.matchMinDistance
import moe.nikableh.censorka.domain.geometry.matchRulerAngle
import moe.nikableh.censorka.domain.geometry.normalizeRulerAngle
import moe.nikableh.censorka.domain.geometry.ownAngle
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.geometry.placedText
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.geometry.reachable
import moe.nikableh.censorka.domain.geometry.removeCorner
import moe.nikableh.censorka.domain.geometry.restyled
import moe.nikableh.censorka.domain.geometry.retyped
import moe.nikableh.censorka.domain.geometry.shownDeltaToSource
import moe.nikableh.censorka.domain.geometry.singlePolygon
import moe.nikableh.censorka.domain.geometry.sized
import moe.nikableh.censorka.domain.geometry.snapRulerAngle
import moe.nikableh.censorka.domain.geometry.stepped
import moe.nikableh.censorka.domain.geometry.strengthAt
import moe.nikableh.censorka.domain.geometry.transformed
import moe.nikableh.censorka.domain.geometry.translated
import moe.nikableh.censorka.domain.geometry.translationTo
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryMove
import moe.nikableh.censorka.domain.history.TransformRun
import moe.nikableh.censorka.domain.history.transformRun
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.FontWeights
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.message.toMessageKey
import kotlin.math.roundToInt

/**
 * The editor. Every committed change goes through [History] and is handed to the [Autosaver]. Gestures in progress
 * stay in the app, which calls one method when a gesture ends.
 */
@AssistedInject
class EditorViewModel(
    @Assisted private val draftId: DraftId,
    private val drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val settings: SettingsRepository,
    private val images: ImageAdder,
    private val texts: TextPainter,
    private val fonts: FontShelf,
) : ViewModel() {
    private val session = MutableStateFlow<Session>(Session.NotLoaded)
    private val controls = MutableStateFlow(Controls())

    /** The latest Settings, for the style sheet's memory. Live while the screen collects [uiState]. */
    private val currentSettings: StateFlow<Settings?> =
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val uiState: StateFlow<EditorUiState> =
        combine(
            combine(session.onStart { load() }, autosaver.draft(draftId), ::Pair),
            controls,
            currentSettings.filterNotNull(),
            autosaver.lastWriteFailed,
        ) { (session, live), controls, settings, writeFailed ->
            when (session) {
                Session.NotLoaded -> {
                    EditorUiState.Loading
                }

                is Session.Failed -> {
                    EditorUiState.Failed(session.reason)
                }

                // Once leaving, the draft in memory goes away, waits on the start screen or becomes the next image's, so
                // the last one shown stays
                is Session.Open -> {
                    readyState(
                        live.takeUnless {
                            controls.leaving
                        } ?: session.draft,
                        controls,
                        settings,
                        writeFailed,
                    )
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUiState.Loading)

    // Closing and leaving

    /**
     * The back arrow, system back and a share that arrives. It never asks. A draft that stays has its last write through
     * first, so a kill right after still restores the last step. While crop is open, system back should call [onCropCancelled] instead, and
     * this still leaves the image, so a share waiting for it is not stuck. While the draft loads, it leaves once that is done.
     */
    fun onCloseClicked() {
        if (controls.value.leaving) return
        if (session.value == Session.NotLoaded) {
            controls.update { it.copy(closeOnceLoaded = true) }
            return
        }
        // A style sheet can stay open beside the image, and its choices go to Settings as it closes
        leaveSheet()
        if (openDraft() == null) return
        controls.update { it.copy(closing = true) }
        viewModelScope.launch {
            // A failed last write is already on screen, and the draft in memory still restores in this process
            if (autosaver.leave(draftId)) {
                controls.update { it.copy(closing = false, closed = true, left = true) }
            } else {
                controls.update {
                    it.copy(closing = false, userMessage = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky))
                }
            }
        }
    }

    fun onClosedHandled() {
        controls.update { it.copy(closed = false) }
    }

    // Export

    /**
     * Export in the top bar. A held opacity slider records its step first, so Export sees it. Export reads the draft in
     * memory, which already holds every committed step. Nothing happens during crop, whose controls replace the top bar.
     */
    fun onExportClicked() {
        if (!canEdit() || controls.value.crop != null) return
        leaveSheet()
        controls.update { it.copy(openExport = true, dialog = null) }
    }

    fun onExportOpened() {
        controls.update { it.copy(openExport = false) }
    }

    /**
     * Show on Export's hidden layer warning, frame 13. Every hidden layer becomes visible as one step. The editor applies
     * it, since it is the only writer of the document.
     */
    fun onShowHiddenLayersRequested() {
        if (controls.value.crop != null) return
        changeHistory { history ->
            val hidden = history.document.layers.filter { it.hidden }
            if (hidden.isEmpty()) {
                history
            } else {
                val shown = hidden.fold(history.document) { document, layer -> document.updateLayer(layer.id) { it.copy(hidden = false) } }
                history.record(HistoryLabel.ShowHiddenLayers(hidden.size), shown)
            }
        }
    }

    /** The app could not decode the draft's copy of the source for the preview. */
    fun onImageUnreadable() {
        // Back deletes the copy of an image with no edit, maybe before its first preview is decoded
        if (controls.value.leaving) return
        session.value = Session.Failed(EditorLoadFailure.ImageUnreadable)
    }

    // History

    fun onUndoClicked() = stepInHistory({ it.undoMove }) { it.undo() }

    fun onRedoClicked() = stepInHistory({ it.redoMove }) { it.redo() }

    fun onHistoryMoveShown() {
        controls.update { it.copy(historyMove = null) }
    }

    /** A long press on Undo. */
    fun onHistoryClicked() = openSheet(EditorSheet.History)

    fun onHistoryStepClicked(index: Int) {
        moveInHistory { it.jumpTo(index) }
    }

    // Toolbar

    /**
     * A tap on the picked Brush switches it to the eraser, and the next one back. On the picked Pointer it closes the
     * transform menu, and on any other picked tool it does nothing.
     * Another tool keeps the current layer, while the transform menu and polygon corners, which only Pointer shows, close.
     * So does the style sheet for a tool that draws nothing.
     * Brush always starts as the brush.
     */
    fun onToolSelected(tool: EditorTool) {
        commitTyping()
        leaveStyleSheetFor(tool)
        controls.update {
            when {
                tool != it.tool -> it.copy(tool = tool, erasing = false, transformFrom = null, cornerEdit = null)
                tool == EditorTool.Brush -> it.copy(erasing = !it.erasing)
                tool == EditorTool.Pointer -> it.copy(transformFrom = null)
                else -> it
            }
        }
        leaveUnselectedStyle()
    }

    /**
     * The first time the ruler comes on it lies level on screen, so it takes the view's turn of [viewDegrees] clockwise
     * as its angle, without snapping. After that it keeps its angle on the image.
     */
    fun onRulerToggled(viewDegrees: Float) {
        controls.update {
            val angle = if (it.rulerOpened) it.ruler.angleDegrees else normalizeRulerAngle(viewDegrees)
            it.copy(ruler = it.ruler.copy(isOn = !it.ruler.isOn, angleDegrees = angle).leavingMatch(), rulerOpened = true)
        }
    }

    /**
     * Opens frame 12 on the document's transform. The open sheet closes, and the transform menu, match angle and the
     * eyedropper end, since the crop has the canvas to itself.
     */
    fun onCropClicked() {
        if (!canEdit() || controls.value.crop != null) return
        leaveSheet()
        val document = openDraft()?.history?.document ?: return
        controls.update {
            it.copy(
                crop = CropState(CropEdit.from(document)),
                transformFrom = null,
                ruler = it.ruler.leavingMatch(),
                pick = null,
                dialog = null,
            )
        }
    }

    /** The style button of the brush and shape rows, and the eraser's options button. The other tools have neither. */
    fun onStyleClicked() {
        if (controls.value.tool.draws) openSheet(EditorSheet.Style)
    }

    /** Change style on the selected shape. Refused as [LayerSelection.restyle] says. */
    fun onLayerStyleClicked() {
        if (controls.value.restyle != null) return
        val layer = pointerLayer()?.let(::editableLayer) ?: return
        val region = layer.shape as? LayerShape.Region ?: return
        openSheet(EditorSheet.LayerStyle, Restyle(layer.id, styleMemory().remember(region.style)))
    }

    fun onLayersClicked() = openSheet(EditorSheet.Layers)

    fun onSheetDismissed() {
        val open = controls.value
        if (open.sheet == EditorSheet.Text && open.typing != null) controls.update { it.withoutSheet() } else leaveSheet()
    }

    fun onSnapToLayersToggled() {
        val shown = (uiState.value as? EditorUiState.Ready)?.snapToLayers ?: return
        controls.update { it.copy(snapToLayers = !shown) }
    }

    // The magnifier applies to every image, so Settings keep it at once. A failed write still turns it for this editor
    fun onMagnifierToggled() {
        val magnifier = !((uiState.value as? EditorUiState.Ready)?.magnifier ?: return)
        controls.update { it.copy(magnifier = magnifier) }
        writeSettings { it.copy(magnifier = magnifier) }
    }

    // Brush, from the options row, the keys and the Redaction style sheet. Each changes the brush or the eraser, whichever
    // is on. Settings get both when that sheet closes, or at once for a change made outside it.

    /** A size slider moved. Clamped to [Brush]'s limits. */
    fun onBrushSizeChanged(percent: Float) = editBrush { it.copy(sizePercent = Brush.coerceSize(percent)) }

    /** The size slider was released, which keeps its size once rather than on every move. */
    fun onBrushSizeReleased() = keepBrush()

    /** The size beside the slider opens a dialog to type another. */
    fun onBrushSizeClicked() {
        val imageSize = openDraft()?.history?.document?.imageSize ?: return
        val width = (activeBrush() ?: return).imageWidth(imageSize).roundToInt()
        controls.update { it.copy(dialog = EditorDialog.BrushSize(it.erasing, Brush.imageWidths(imageSize), "$width")) }
    }

    /** The `[` and `]` keys. */
    fun onBrushStepped(larger: Boolean) {
        val imageSize = openDraft()?.history?.document?.imageSize ?: return
        editBrush { it.stepped(larger, imageSize) }
        keepBrush()
    }

    fun onBrushCapsSelected(caps: EndCaps) {
        editBrush { it.copy(caps = caps) }
        keepBrush()
    }

    // Style, frames 3 and 32 to 34. These change the open sheet's style: the one the next stroke or shape gets, which
    // Settings get when the sheet closes, or the selected shape's, which is one step of history.

    fun onStyleKindSelected(kind: StyleKind) = editStyle { style, memory -> if (style.kind == kind) style else memory.styleOf(kind) }

    /** Slider position from 0 to 1, see [moe.nikableh.censorka.domain.document.Strength]. Only blur and pixelate have one. */
    fun onStyleStrengthChanged(strength: Float) = editStyle { style, _ -> style.withStrength(strength) }

    // The hint goes for every image, so Settings keep it at once. A failed write still hides it in this editor
    fun onStyleHintDismissed() {
        controls.update { it.copy(styleHintDismissed = true) }
        writeSettings { it.copy(styleHintDismissed = true) }
    }

    /** A swatch in the colour row. [rgb] is opaque 0xRRGGBB. The row's own colours do not join the recent ones. */
    fun onStyleColourSelected(rgb: Int) {
        val tab = controls.value.textTab
        if (sheetText() !=
            null
        ) {
            editText { it.copy(look = it.look.withColour(tab, rgb and RGB)) }
        } else {
            editStyle { _, _ ->
                RedactionStyle.Solid(rgb and RGB)
            }
        }
    }

    /** The colour the open sheet changes, or null with no such sheet open. */
    private fun sheetColour(): Int? =
        sheetText()?.look?.colourOf(controls.value.textTab)
            ?: editableStyle()?.let { (it as? RedactionStyle.Solid)?.rgb ?: sheetMemory().rgb }

    /** The plus in the colour row opens frame 33 on the sheet's colour. */
    fun onCustomColourClicked() {
        val rgb = sheetColour() ?: return
        controls.update { it.copy(dialog = customColourDialog(rgb)) }
    }

    /** Frame 34. The sheet stays open underneath and comes back on pick or cancel. */
    fun onEyedropperClicked() {
        if (sheetColour() == null) return
        controls.update { it.copy(pick = StylePick.Colour) }
    }

    /** The eyedropper lifted on a pixel. The colour goes to the sheet's target and to the recent colours. */
    fun onColourPicked(rgb: Int) {
        if (controls.value.pick != StylePick.Colour) return
        controls.update { it.copy(pick = null) }
        applyNewColour(rgb)
    }

    /** The pick button by the strength slider. The sheet stays open underneath, as for the eyedropper. */
    fun onStrengthPickClicked() {
        if (editableStyle() == null || shownDocument()?.let(::hasStrengthToPick) != true) return
        controls.update { it.copy(pick = StylePick.Strength()) }
    }

    /**
     * A tap at [point] in source image pixels while a strength is picked, with [viewScale] dp per image pixel. The
     * sheet's style becomes the blur or pixelate that [strengthAt] finds there. With none there the tap changes nothing,
     * and the pick waits for another.
     */
    fun onStrengthTapped(
        point: Point,
        viewScale: Float,
    ) {
        if (controls.value.pick !is StylePick.Strength) return
        val document = tappableDocument(point) ?: return
        val picked = strengthAt(document, point, hitSlop(viewScale))
        controls.update {
            it.copy(pick = if (picked == null) StylePick.Strength(unavailable(UnavailableReason.NoStrengthThere)) else null)
        }
        if (picked != null) editStyle { _, _ -> picked }
    }

    fun onPickCancelled() {
        controls.update { it.copy(pick = null) }
    }

    // Drawing

    /**
     * A brush stroke or an erase ended. Points are in source image pixels. The brush's size turns into image pixels by the
     * image's shorter side. A brush stroke goes into the current layer as [paintTarget] says, and one it refuses, as
     * [EditorUiState.Ready.draw] says, records nothing. Neither does a stroke that lies whole off the image as shown, while
     * one that crosses its edge keeps every point, for when a crop is undone. An erase goes into the current layer the same
     * way, unless [eraseRefusal] says why not. [ruler] is where the ruler lay under the stroke, null with it off, and holds
     * both off its band as [strokePath] says.
     */
    fun onStrokeDrawn(
        points: List<Point>,
        ruler: RulerPlace?,
    ) {
        if (points.isEmpty() || points.any { !it.isFinite }) return
        val ready = uiState.value as? EditorUiState.Ready ?: return
        if (controls.value.crop != null || controls.value.ruler.matchingAngle) return
        val tool =
            StrokeTool(
                brush = activeBrush() ?: ready.brush,
                style = if (controls.value.erasing) null else controls.value.newLayerStyle ?: ready.newLayerStyle,
                ruler = ruler?.let { StrokeTool.Ruler(controls.value.ruler.angleDegrees, it) },
            )
        addDrawn({ drawStroke(points, tool, it) }) {
            when {
                tool.style == null -> HistoryLabel.Erase(it.layer.ref)
                it.joined -> HistoryLabel.AddToStroke(it.layer.ref)
                else -> HistoryLabel.AddStroke(it.layer.ref)
            }
        }
    }

    /** Makes a new empty layer just above the current one, and current. Refused while the current layer is empty already. */
    fun onNewLayerClicked() {
        val document = openDraft()?.history?.document ?: return
        val current = document.resolve(controls.value.current) as? CurrentLayer.Existing ?: return
        makeCurrent(CurrentLayer.Pending(below = current.id))
    }

    // An added image, from the New layer menu

    fun onOpenImageClicked() = requestImage(ImageRequest.Pick)

    /** The sheet closes first, since the app reads the clipboard only once its own window has the focus. */
    fun onPasteImageClicked() {
        leaveSheet()
        requestImage(ImageRequest.Paste)
    }

    private fun requestImage(request: ImageRequest) {
        if (canEdit()) controls.update { if (it.addingImage) it else it.copy(imageRequest = request) }
    }

    fun onImageRequestHandled() {
        controls.update { it.copy(imageRequest = null) }
    }

    fun onClipboardChanged(hasImage: Boolean) {
        controls.update { it.copy(clipboardHasImage = hasImage) }
    }

    /** The clipboard said it held an image, and had none the app may read. */
    fun onClipboardImageMissing() = showFailure(MessageKey.ImageNotOpened)

    /**
     * The picker or the clipboard gave a content URI. The draft gets a copy, which becomes a layer of its own size over the
     * middle of the photo, just above the current one, as one step. The layer is current and Pointer is picked, as after
     * [onRegionDrawn].
     */
    fun onImageChosen(uri: String) {
        if (controls.value.addingImage) return
        controls.update { it.copy(addingImage = true) }
        viewModelScope.launch {
            try {
                // The process may have died behind the picker, and then the draft is still loading
                if (uiState.first { it !is EditorUiState.Loading } is EditorUiState.Ready) addImage(uri)
            } finally {
                controls.update { it.copy(addingImage = false) }
            }
        }
    }

    private suspend fun addImage(uri: String) {
        when (val result = images.add(draftId, uri)) {
            is AddResult.Failed -> {
                showFailure(result.reason.toMessageKey())
            }

            is AddResult.Added -> {
                if (addDrawn({ draw(placedImage(result.id, result.size), it) }) { HistoryLabel.AddImage(it.layer.ref) }) {
                    leaveSheet()
                    controls.update { it.copy(tool = EditorTool.Pointer, erasing = false, checked = emptySet()) }
                } else {
                    images.drop(draftId, result)
                }
            }
        }
    }

    /**
     * Picks the shape the next drag draws. A second tap on the picked Rectangle or Ellipse switches it to Square or
     * Circle and a third back, and each of the two keeps its form while another shape is picked.
     */
    fun onSelectionShapeSelected(shape: SelectionShape) {
        controls.update {
            when {
                it.selectionShape != shape -> {
                    it.copy(selectionShape = shape)
                }

                shape.hasSquareForm -> {
                    it.copy(
                        squareForms =
                            if (shape in
                                it.squareForms
                            ) {
                                it.squareForms - shape
                            } else {
                                it.squareForms + shape
                            },
                    )
                }

                else -> {
                    it
                }
            }
        }
    }

    /**
     * An area drag, or a closed polygon, ended. The primitive is in source image pixels and becomes one region layer
     * in the new layer style just above the current layer, as one step, and the new layer is current and Pointer is
     * picked, so it can be moved or resized at once. A primitive with
     * no area, like a drag that never moved, or one that lies whole off the image as shown adds nothing. [moe.nikableh.censorka.domain.geometry.drawnPrimitive] and
     * [moe.nikableh.censorka.domain.geometry.snapCorner] build and snap it in the app.
     */
    fun onRegionDrawn(primitive: RegionPrimitive) {
        if (!canEdit() || !primitive.hasArea()) return
        if (controls.value.crop != null || controls.value.ruler.matchingAngle) return
        val style = currentNewLayerStyle() ?: return
        val region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)), style)
        val added =
            addDrawn({ draw(region, it) }) {
                HistoryLabel.AddRegion(it.layer.ref, primitive.selectionShape, primitive.square)
            }
        if (added) {
            leaveStyleSheetFor(EditorTool.Pointer)
            controls.update { it.copy(tool = EditorTool.Pointer, erasing = false, checked = emptySet()) }
        }
    }

    // Ruler, frames 5 to 7, 37, 38 and 45

    /**
     * A twist or a handle drag on the ruler ended. The angle is snapped to [RulerState.activeSnapStep] here too, so
     * the app may pass the raw angle or the one its live ruler showed.
     */
    fun onRulerRotated(degrees: Float) {
        if (!degrees.isFinite()) return
        val shown = readyRuler() ?: return
        val ruler = controls.value.ruler
        if (!ruler.isOn || ruler.matchingAngle) return
        val step = (controls.value.snapStepDegrees ?: shown.snapStepDegrees).takeIf { ruler.angleSnap }
        val angle = if (step != null) snapRulerAngle(degrees, step) else normalizeRulerAngle(degrees)
        controls.update { it.copy(ruler = it.ruler.copy(angleDegrees = angle)) }
    }

    /** Reset ruler in the ruler menu lays the ruler level on the image. The app puts it back in the middle of the view. */
    fun onRulerReset() {
        controls.update { it.copy(ruler = it.ruler.copy(angleDegrees = 0f).leavingMatch()) }
    }

    fun onRulerAngleClicked() {
        controls.update {
            it.copy(
                dialog = EditorDialog.RulerAngle((it.ruler.angleDegrees.roundToInt() % 360).toString(), Availability.Available),
            )
        }
    }

    /**
     * Null is Off in the snap step menu, which turns angle snap off for the open image. A step turns it back on and
     * writes Settings. Neither moves the ruler. A step outside [SnapSteps.all] does nothing.
     */
    fun onSnapStepSelected(degrees: Int?) {
        if (degrees == null) {
            controls.update { it.copy(ruler = it.ruler.copy(angleSnap = false)) }
            return
        }
        if (degrees !in SnapSteps.all) return
        controls.update { it.copy(ruler = it.ruler.copy(angleSnap = true), snapStepDegrees = degrees) }
        writeSettings { it.copy(snapStepDegrees = degrees) }
    }

    /** Match angle in the ruler menu opens frame 38. The ruler keeps its angle until a lift sets a new one. */
    fun onMatchAngleClicked() {
        if (!controls.value.ruler.isOn) return
        controls.update { it.copy(ruler = it.ruler.copy(matchingAngle = true, matchAngleLift = Availability.Available)) }
    }

    /**
     * The finger lifted in match angle mode. [from] is where it went down and [to] where it lifted, in source image
     * pixels, and [viewScale] is dp per image pixel. The ruler takes the angle of that line as
     * shown on the image, exactly and without snapping, and the mode ends. Points closer than
     * [MATCH_MIN_DISTANCE_DP] on screen set nothing and keep the mode open, with the reason in
     * [RulerState.matchAngleLift].
     */
    fun onMatchAngleFinished(
        from: Point,
        to: Point,
        viewScale: Float,
    ) {
        if (!controls.value.ruler.matchingAngle || !from.isFinite || !to.isFinite) return
        val document = openDraft()?.history?.document ?: return
        val angle = matchRulerAngle(from, to, document.imageSize, document.transform, matchMinDistance(viewScale))
        controls.update {
            it.copy(
                ruler =
                    if (angle == null) {
                        it.ruler.copy(matchAngleLift = unavailable(UnavailableReason.MatchAnglePointsTooClose))
                    } else {
                        it.ruler.copy(angleDegrees = angle).leavingMatch()
                    },
            )
        }
    }

    /** Cancel in frame 38 leaves the ruler as it was. */
    fun onMatchAngleCancelled() {
        controls.update { it.copy(ruler = it.ruler.leavingMatch()) }
    }

    // Layers on the image, frames 10 and 19

    /**
     * A tap on the image at [point] in source image pixels, with [viewScale] dp per image pixel. With Pointer it makes
     * the topmost visible layer within [HIT_SLOP_DP] of the finger current, locked ones too. A tap that hits nothing
     * deselects the current layer, which stays current. Either one ends a group. A tap on the selected layer, when it is an unlocked polygon,
     * switches between its box handles and its corners, and one on the selected layer when it is a text opens its words. With
     * Text it opens the words of a text, or starts a new one. While words are typed it only ends that. Other tools ignore taps.
     */
    fun onImageTapped(
        point: Point,
        viewScale: Float,
    ) {
        val document = tappableDocument(point) ?: return
        val hit = hitTest(document, point, hitSlop(viewScale))
        val text = hit?.let(document::layer)?.takeIf { it.shape is LayerShape.Text }
        when {
            controls.value.typing != null -> commitTyping()
            controls.value.tool == EditorTool.Text -> if (text == null) startText(document, point) else openWords(text, point)
            controls.value.tool != EditorTool.Pointer -> Unit
            text != null && hit == pointerLayer() -> openWords(text, point)
            else -> pickLayer(document, hit)
        }
    }

    private fun pickLayer(
        document: Document,
        hit: LayerId?,
    ) {
        if (hit == null) {
            controls.update { it.withNothingSelected(document) }
        } else if (hit == pointerLayer() && document.layer(hit)?.cornersEditable() == true) {
            controls.update { it.copy(cornerEdit = if (it.cornerEdit == null) CornerEdit() else null) }
        } else {
            onLayerSelected(hit)
        }
        leaveUnselectedStyle()
    }

    // Typing on the image

    private fun startText(
        document: Document,
        point: Point,
    ) {
        val settings = currentSettings.value ?: return
        val look = controls.value.textLook ?: settings.textLook
        val size = TextSize.pixels(controls.value.textSize ?: settings.textSize, document.imageSize)
        val text = document.placedText("", look, size, texts.measure("", look), point)
        val drawn = document.draw(text, controls.value.current) ?: return
        startTyping(Typing(drawn.layer.id, isNew = true, text, point))
    }

    private fun openWords(
        layer: Layer,
        point: Point,
    ) {
        val text = layer.shape as? LayerShape.Text ?: return
        if (layer.locked) {
            controls.update { it.copy(userMessage = UserMessage(MessageKey.TextLocked)) }
        } else {
            startTyping(Typing(layer.id, isNew = false, text, point))
        }
    }

    /** The keyboard has the bottom of the screen, so the open sheet closes, as the transform menu does. */
    private fun startTyping(typing: Typing) {
        leaveSheet()
        controls.update { it.copy(typing = typing, transformFrom = null, cornerEdit = null, checked = emptySet()) }
    }

    /** The field holds [words] after a key, a paste or a suggestion. */
    fun onWordsTyped(words: String) {
        controls.update {
            val typing = it.typing ?: return@update it
            if (words == typing.text.words) return@update it
            it.copy(typing = typing.copy(text = typing.text.retyped(words, texts.measure(words, typing.text.look))))
        }
    }

    /** The field refused letters past [TextLook.MAX_WORDS]. */
    fun onWordsRefused() {
        controls.update { it.copy(userMessage = UserMessage(MessageKey.TextFull)) }
    }

    /** Done, back, or the app going to the background, where it may be killed. */
    fun onTypingDone() = commitTyping()

    /**
     * Ends typing as one step. The text is selected with Pointer then. One left with no letters goes away, and a new one
     * leaves no step and keeps Text picked.
     */
    private fun commitTyping() {
        val typing = controls.value.typing ?: return
        controls.update { it.copy(typing = null) }
        if (typing.text.words.isBlank()) {
            controls.update { if (it.sheet == EditorSheet.Text) it.withoutSheet() else it }
            if (!typing.isNew) editableLayer(typing.layerId)?.let { deleteLayers(listOf(it)) }
            return
        }
        recordHistory { history ->
            val typed = typing.applyTo(history.document, controls.value.current)
            val layer = typed.layer(typing.layerId)
            when {
                layer == null || typed == history.document -> history
                typing.isNew -> history.record(HistoryLabel.AddText(layer.ref), typed)
                else -> history.record(HistoryLabel.EditText(layer.ref), typed)
            }
        }
        select(typing.layerId)
        controls.update {
            // A side panel stays open on the text that was typed
            val retext = if (it.sheet == EditorSheet.Text) Retext(typing.layerId) else null
            it.copy(tool = EditorTool.Pointer, erasing = false, retext = retext)
        }
        rememberText(typing.text)
    }

    // The Text sheet

    /** Over the keyboard, where the sheet changes the text being typed as a part of that step, or in the selected text's row. */
    fun onTextSettingsClicked() {
        if (controls.value.typing != null) {
            controls.update { it.copy(sheet = EditorSheet.Text) }
            return
        }
        val layer = pointerLayer()?.let(::editableLayer)?.takeIf { it.shape is LayerShape.Text } ?: return
        openSheet(EditorSheet.Text)
        controls.update { it.copy(retext = Retext(layer.id)) }
    }

    fun onTextTabSelected(tab: TextTab) {
        controls.update { it.copy(textTab = tab) }
    }

    /** A setting of the sheet's text changed. Its box follows about its middle. */
    fun onTextLookChanged(look: TextLook) = editText { it.restyled(look, it.size, texts.measure(it.words, look)) }

    fun onTextSizeChanged(percent: Float) {
        val imageSize = openDraft()?.history?.document?.imageSize ?: return
        val size = TextSize.pixels(TextSize.coerce(percent), imageSize)
        editText { it.restyled(it.look, size, it.box) }
    }

    // The list of fonts

    /** The Typeface row. The list opens on the fonts the text's own is from. */
    fun onFontsClicked() {
        val text = sheetText() ?: return
        controls.update { it.copy(fontList = FontListState(text.look.font.source)) }
        viewModelScope.launch {
            val added = fonts.added()
            updateFonts { it.copy(added = added) }
        }
        viewModelScope.launch {
            val phone = fonts.phone(text.words).sortedByDescending { it.covers }
            updateFonts { it.copy(phone = phone) }
        }
    }

    fun onFontsClosed() {
        controls.update { it.copy(fontList = null) }
    }

    fun onFontSourceSelected(source: FontSource) = updateFonts { it.copy(source = source) }

    fun onFontSelected(font: TextFont) {
        val look = sheetText()?.look ?: return
        texts.traits(font)?.let { onTextLookChanged(look.setIn(font, it)) }
    }

    /** The row of the list that is Roboto Flex at a weight and a width of its own. */
    fun onCondensedBlackSelected() {
        sheetText()?.let { onTextLookChanged(it.look.condensedBlack()) }
    }

    fun onAddFontClicked() = updateFonts { if (it.adding) it else it.copy(fileRequest = true) }

    fun onFontFileRequestHandled() = updateFonts { it.copy(fileRequest = false) }

    /** The picker gave a content URI. The font is copied for every image, and the open sheet's text is set in it. */
    fun onFontFileChosen(uri: String) {
        if (controls.value.fontList?.adding == true) return
        controls.update {
            // The last file's refusal says nothing about this one
            val stale = FontFailure.entries.any { reason -> it.userMessage?.key == reason.toMessageKey() }
            it.copy(fontList = it.fontList?.copy(adding = true), userMessage = if (stale) null else it.userMessage)
        }
        viewModelScope.launch {
            try {
                when (val result = fonts.add(uri)) {
                    is AddFontResult.Failed -> showFailure(result.reason.toMessageKey())
                    is AddFontResult.Added -> showAdded(result.font)
                }
            } finally {
                updateFonts { it.copy(adding = false) }
            }
        }
    }

    private suspend fun showAdded(font: TextFont.Added) {
        val added = fonts.added()
        controls.update { it.copy(fontsRevision = it.fontsRevision + 1, fontList = it.fontList?.copy(added = added)) }
        onFontSelected(font)
    }

    fun onRemoveFontClicked(font: TextFont.Added) {
        if (controls.value.fontList != null) controls.update { it.copy(dialog = EditorDialog.RemoveFont(font)) }
    }

    private fun removeFont(font: TextFont.Added) {
        viewModelScope.launch {
            if (!fonts.remove(font)) showFailure(MessageKey.FontNotRemoved)
            val added = fonts.added()
            controls.update { it.copy(fontsRevision = it.fontsRevision + 1, fontList = it.fontList?.copy(added = added)) }
        }
    }

    private fun updateFonts(change: (FontListState) -> FontListState) {
        controls.update { it.copy(fontList = it.fontList?.let(change)) }
    }

    /** The text the open sheet changes, or null with another sheet open or none. */
    private fun sheetText(): LayerShape.Text? =
        controls.value.let { open ->
            when {
                open.sheet != EditorSheet.Text -> null
                open.typing != null -> open.typing.text
                else -> open.retext?.let { shownDocument()?.layer(it.layerId)?.shape as? LayerShape.Text }
            }
        }

    private fun editText(change: (LayerShape.Text) -> LayerShape.Text) {
        val text = sheetText() ?: return
        val next = change(text)
        if (next == text) return
        controls.update {
            if (it.typing != null) it.copy(typing = it.typing.copy(text = next)) else it.copy(retext = it.retext?.copy(text = next))
        }
    }

    /** The next text starts with what the last one had. */
    private fun rememberText(text: LayerShape.Text) {
        val imageSize = openDraft()?.history?.document?.imageSize ?: return
        val size = TextSize.percent(text.size, imageSize)
        val settings = currentSettings.value
        val known = controls.value
        if (text.look == (known.textLook ?: settings?.textLook) && size == (known.textSize ?: settings?.textSize)) return
        controls.update { it.copy(textLook = text.look, textSize = size) }
        writeSettings { it.copy(textLook = text.look, textSize = size) }
    }

    /** Makes the layer [id] current and selects it alone, from a tap on its row or on the image. A tap never changes the tool. */
    fun onLayerSelected(id: LayerId) {
        if (openDraft()?.history?.document?.layer(id) == null) return
        select(id)
    }

    /**
     * A move or resize gesture on a layer ended with [shape] in source image pixels, as the app showed it live. A
     * shape that is the old one moved records Move, anything else Resize. A locked layer, a shape of the other kind
     * and a shape with no area are ignored, and [LayerSelection.edit] says why for the locked one.
     */
    fun onLayerChanged(
        id: LayerId,
        shape: LayerShape,
    ) {
        val layer = editableLayer(id) ?: return
        if (!shape.isKeepable() || shape::class != layer.shape::class) return
        val label = if (layer.shape.translationTo(shape) != null) HistoryLabel.Move(listOf(layer.ref)) else HistoryLabel.Resize(layer.ref)
        changeHistory { it.record(label, it.document.updateLayer(id) { old -> old.copy(shape = shape) }) }
    }

    /**
     * A drag of the rotate handle or of a dial, or two fingers on the layer, ended with [change]. The app drew the same
     * change of the same shape live, so nothing moves on lift. A locked layer and a change of nothing are ignored.
     */
    fun onLayerTransformed(
        id: LayerId,
        change: LayerTransform,
    ) {
        val layer = editableLayer(id) ?: return
        val moves = change.delta != Point.Zero
        val scales = change.scale != 1f || change.stretch != null
        val turns = halfTurnRange(change.degrees) != 0f
        val label =
            when {
                !scales && !turns -> HistoryLabel.Move(listOf(layer.ref))
                !moves && !turns -> HistoryLabel.Resize(layer.ref)
                !moves && !scales -> HistoryLabel.Rotate(layer.ref, change.degrees)
                else -> HistoryLabel.Transform(layer.ref, change.degrees)
            }
        recordShape(layer, label, layer.shape.transformed(change))
    }

    /**
     * A corner drag on a polygon layer ended with [points] as its corners, in source image pixels, as the app showed
     * them live, and [corner] the one it moved or added, which becomes the marked corner. Records Reshape. A locked
     * layer, a layer that is not one polygon and corners with no area are ignored.
     */
    fun onLayerReshaped(
        id: LayerId,
        points: List<Point>,
        corner: Int,
    ) {
        val layer = editableLayer(id) ?: return
        val region = layer.shape as? LayerShape.Region ?: return
        val polygon = region.singlePolygon() ?: return
        val shape = polygonRegion(points, region.style)
        if (polygon.points == points || !shape.isKeepable()) return
        changeHistory { it.record(HistoryLabel.Reshape(layer.ref), it.document.updateLayer(id) { old -> old.copy(shape = shape) }) }
        markCorner(id, corner)
    }

    /** A tap on corner [index] of the current polygon while its corners show marks it for Remove corner. */
    fun onCornerMarked(index: Int) {
        val id = pointerLayer() ?: return
        markCorner(id, index)
    }

    /**
     * Remove corner takes the marked corner off the current polygon, as one Reshape step, and leaves no corner marked.
     * It refuses with no corner marked and at 3 corners, as [LayerSelection.removeCorner] says.
     */
    fun onCornerRemoveClicked() {
        val marked = controls.value.cornerEdit?.marked ?: return
        val layer = pointerLayer()?.let(::editableLayer) ?: return
        val region = layer.shape as? LayerShape.Region ?: return
        val polygon = region.singlePolygon() ?: return
        val rest = removeCorner(polygon.points, marked) ?: return
        changeHistory {
            it.record(
                HistoryLabel.Reshape(layer.ref),
                it.document.updateLayer(layer.id) { old -> old.copy(shape = polygonRegion(rest, region.style)) },
            )
        }
        controls.update { it.copy(cornerEdit = it.cornerEdit?.copy(marked = null)) }
    }

    private fun markCorner(
        id: LayerId,
        index: Int,
    ) {
        if (pointerLayer() != id) return
        val corners =
            openDraft()
                ?.history
                ?.document
                ?.layer(id)
                ?.shape
                ?.singlePolygon()
                ?.points ?: return
        if (index !in corners.indices) return
        controls.update { if (it.cornerEdit != null) it.copy(cornerEdit = CornerEdit(marked = index)) else it }
    }

    /** Opens or closes frame 19's transform menu for the current layer. Reset goes back to the step it opened on. */
    fun onTransformClicked() {
        if (pointerLayer() == null) return
        val step = openDraft()?.history?.current ?: return
        controls.update { it.copy(transformFrom = if (it.transformFrom == null) step else null) }
    }

    fun onTransformTabSelected(tab: TransformTab) {
        controls.update { it.copy(transformTab = tab) }
    }

    /** Locks [control] for fingers on the image, or lets them change it again. It holds for every layer of the open image. */
    fun onTransformLockToggled(control: TransformControl) {
        controls.update { it.copy(locks = if (control in it.locks) it.locks - control else it.locks + control) }
    }

    /**
     * Links the width and height of the current layer, so a resize keeps its proportions, or lets each change on its own.
     * It holds for this layer until the image is closed.
     */
    fun onTransformLinkToggled() {
        val layer = pointerLayer()?.let { openDraft()?.history?.document?.layer(it) } ?: return
        controls.update { it.copy(links = it.links + (layer.id to !it.linked(layer))) }
    }

    /**
     * A key of the transform menu took the value of [tab] [steps] steps up, or down when negative. A step is a pixel to
     * the right or down, a pixel of the layer's width or height, or a tenth of a degree clockwise. Each press is one undo
     * step.
     */
    fun onTransformStepped(
        tab: TransformTab,
        steps: Int,
    ) {
        val layer = pointerLayer()?.let(::editableLayer) ?: return
        val history = openDraft()?.history ?: return
        when (tab) {
            TransformTab.X -> {
                onLayerNudged(Point(steps.toFloat(), 0f))
            }

            TransformTab.Y -> {
                onLayerNudged(Point(0f, steps.toFloat()))
            }

            TransformTab.Size, TransformTab.Width, TransformTab.Height, TransformTab.Angle -> {
                onLayerTransformed(layer.id, controls.value.stepChange(history, layer, tab, steps))
            }
        }
    }

    /** Reset in the transform menu puts back the place, size and angle of when it opened, as one step. Locks stay. */
    fun onTransformResetClicked() {
        val layer = pointerLayer()?.let(::editableLayer) ?: return
        val run = openDraft()?.history?.let { controls.value.transformRun(it, layer) } ?: return
        recordShape(layer, HistoryLabel.Transform(layer.ref, -run.degrees), run.start)
    }

    /**
     * A drag of the group ended [delta] source image pixels from where it began, as the app showed it live. It is one
     * step for all of its layers.
     */
    fun onGroupMoved(delta: Point) {
        val group = group()
        if (group.isEmpty() || !delta.isFinite || delta == Point.Zero) return
        moveLayers(group, delta, continues = false)
    }

    /**
     * The group's eye, as one step that keeps the group selected. With every layer hidden it shows them all, and
     * otherwise it hides the ones that show, as [SelectionState.groupHidden] draws it.
     */
    fun onGroupHiddenToggled() {
        val group = group()
        if (group.isEmpty()) return
        val hide = group.any { !it.hidden }
        val changed = group.filter { it.hidden != hide }
        changeHistory { history ->
            val next = changed.fold(history.document) { document, layer -> document.updateLayer(layer.id) { it.copy(hidden = hide) } }
            history.record(HistoryLabel.SetHidden(changed.refs(), hidden = hide), next)
        }
    }

    fun onGroupDeleteClicked() {
        val group = group()
        if (group.isNotEmpty()) deleteLayers(group)
    }

    /**
     * An arrow of the transform menu moved the current layer, or an arrow key that or the group, by [delta] pixels in the
     * image as shown, after flips, turns and straighten, so Left moves it left on screen while the view is not turned.
     * Each nudge is one step. One that [continues] a held arrow key grows the key's step instead.
     */
    fun onLayerNudged(
        delta: Point,
        continues: Boolean = false,
    ) {
        val document = openDraft()?.history?.document ?: return
        val layers = group().ifEmpty { listOfNotNull(pointerLayer()?.let(::editableLayer)) }
        if (layers.isEmpty() || !delta.isFinite) return
        moveLayers(layers, shownDeltaToSource(delta, document.imageSize, document.transform), continues)
    }

    /** Moves [layers] by [delta] source pixels as one step, or not at all when one of them cannot go there. */
    private fun moveLayers(
        layers: List<Layer>,
        delta: Point,
        continues: Boolean,
    ) {
        val moved = layers.map { it.copy(shape = it.shape.translated(delta)) }
        if (moved.any { !it.shape.isFinite() }) return
        val label = HistoryLabel.Move(layers.refs())
        changeHistory {
            val next = moved.fold(it.document) { document, layer -> document.updateLayer(layer.id) { layer } }
            val held = continues && it.steps[it.current].label == label
            (if (held) it.undo() else it).record(label, next)
        }
    }

    /**
     * The copy goes just above the layer and is current, as every new layer is. An undo restores the id counter, so a
     * current layer an undo took away could otherwise name the copy.
     */
    fun onLayerDuplicateClicked(id: LayerId) {
        if (!canEdit()) return
        val source = openDraft()?.history?.document?.layer(id) ?: return
        var copy: LayerId? = null
        changeHistory { history ->
            val (document, layer) = history.document.duplicate(id) ?: return@changeHistory history
            copy = layer.id
            history.record(HistoryLabel.Duplicate(source.ref, layer.ref), document)
        }
        copy?.let { makeCurrent(CurrentLayer.Existing(it)) }
    }

    fun onLayerHiddenToggled(id: LayerId) {
        changeLayer(id) { layer -> HistoryLabel.SetHidden(listOf(layer.ref), !layer.hidden) to layer.copy(hidden = !layer.hidden) }
    }

    fun onLayerLockedToggled(id: LayerId) {
        changeLayer(id) { layer -> HistoryLabel.SetLocked(layer.ref, !layer.locked) to layer.copy(locked = !layer.locked) }
    }

    /** A locked layer refuses, as [LayerRow.delete] and [LayerSelection.delete] say. */
    fun onLayerDeleteClicked(id: LayerId) {
        val layer = editableLayer(id) ?: return
        deleteLayers(listOf(layer))
    }

    /**
     * A preview opacity slider moved to [opacity] from 0 to 1. The canvas shows it at once, and
     * [onLayerOpacityReleased] records it as one step. Only the editor draws it, and export stays fully opaque. Works
     * on locked layers.
     */
    fun onLayerOpacityChanged(
        id: LayerId,
        opacity: Float,
    ) {
        if (!canEdit() || !opacity.isFinite() || openDraft()?.history?.document?.layer(id) == null) return
        controls.update { it.copy(opacityDrag = OpacityDrag(id, opacity.coerceIn(0f, 1f))) }
    }

    /** The preview opacity slider of the layer [id] was released or left. Records where it moved to as one step. */
    fun onLayerOpacityReleased(id: LayerId) {
        if (controls.value.opacityDrag?.layerId == id) changeHistory { it }
    }

    /** Opens frame 39 on the layer's own name, empty for a default name. */
    fun onLayerRenameClicked(id: LayerId) {
        if (!canEdit()) return
        val layer = openDraft()?.history?.document?.layer(id) ?: return
        controls.update { it.copy(dialog = EditorDialog.RenameLayer(id, layer.ref, layer.name.orEmpty())) }
    }

    // Layers panel, frames 11 and 20

    /**
     * Locate in a row's menu: makes the layer current, picks Pointer, closes the sheet so the canvas shows, and asks
     * the app through [EditorUiState.Ready.locateLayer] to move the view onto it.
     */
    fun onLayerLocateClicked(id: LayerId) {
        val current = controls.value
        if (current.leaving || current.crop != null) return
        if (openDraft()?.history?.document?.layer(id) == null) return
        leaveSheet()
        select(id)
        controls.update { it.copy(tool = EditorTool.Pointer, locateLayer = id) }
    }

    fun onLayerLocated() {
        controls.update { it.copy(locateLayer = null) }
    }

    /** Ticks or unticks a row's check box. With Pointer the checked layers are a group on the image too. */
    fun onLayerChecked(id: LayerId) {
        controls.update { if (id in it.checked) it.copy(checked = it.checked - id) else it.copy(checked = it.checked + id) }
    }

    /**
     * A drag reorder ended. [index] is the new place in the bottom-first [Document.layers], so a row dropped at
     * position `row` of the top-first panel list goes to `layers.lastIndex - row`. Works on locked layers.
     */
    fun onLayerReordered(
        id: LayerId,
        index: Int,
    ) {
        if (!canEdit()) return
        val layer = openDraft()?.history?.document?.layer(id) ?: return
        changeHistory { it.record(HistoryLabel.Reorder(layer.ref), it.document.moveLayer(id, index)) }
    }

    /**
     * Delete in the panel: every checked row, or the current layer with none checked, as one step. Refused as
     * [LayersPanelState.delete] says. A new empty layer only goes, since the document does not have it.
     */
    fun onPanelDeleteClicked() {
        if (!canEdit()) return
        val document = openDraft()?.history?.document ?: return
        val controls = controls.value
        val current = document.resolve(controls.current)
        if (panelDelete(document, controls.checked, current) != Availability.Available) return
        val checked = document.layers.filter { it.id in controls.checked }
        if (checked.isEmpty() && current is CurrentLayer.Pending) {
            makeCurrent(CurrentLayer.Existing(current.below ?: document.layers.last().id))
        } else {
            deleteLayers(checked.ifEmpty { document.layers.filter { CurrentLayer.Existing(it.id) == current } })
        }
    }

    /** Merge down in the panel, as one step. The merged layer is current. Refused as [LayersPanelState.merge] says. */
    fun onMergeDownClicked() {
        if (!canEdit()) return
        val document = openDraft()?.history?.document ?: return
        val current = document.resolve(controls.value.current)
        if (document.mergeRefusal(current) != null) return
        val upper = document.layer((current as CurrentLayer.Existing).id) ?: return
        val into = document.layers[document.layers.indexOf(upper) - 1].id
        changeHistory { history ->
            val (merged, layer) = history.document.mergeDown(upper.id) ?: return@changeHistory history
            history.record(HistoryLabel.MergeDown(upper.ref, layer.ref), merged)
        }
        makeCurrent(CurrentLayer.Existing(into))
    }

    // Crop, frame 12. Nothing here is history until Apply.

    fun onCropTurnLeftClicked() = editCrop { it.turnedLeft() }

    fun onCropTurnRightClicked() = editCrop { it.turnedRight() }

    /** Mirrors the image left to right as shown. */
    fun onCropFlipHorizontalClicked() = editCrop { it.flippedHorizontally() }

    /** Mirrors the image top to bottom as shown. */
    fun onCropFlipVerticalClicked() = editCrop { it.flippedVertically() }

    /**
     * The straighten ruler, in degrees clockwise, clamped to 45 either way. The app may call it during the drag,
     * since nothing is recorded until Apply. The crop shrinks to stay inside the turned image.
     */
    fun onCropStraightenChanged(degrees: Float) = editCrop { it.straightened(degrees) }

    fun onCropAspectSelected(aspect: AspectPreset) = editCrop { it.withAspect(aspect) }

    /** A crop frame drag ended after [delta] in the pixels of [CropState.rect], as [CropEdit.dragged] drew it live. */
    fun onCropDragged(
        grab: CropGrab,
        delta: Point,
    ) = editCrop { it.dragged(grab, delta) }

    /** The size under the title opens a dialog to type another. In the Corners step the corners alone give the size. */
    fun onCropSizeClicked() {
        controls.update { state ->
            val crop = state.crop?.takeIf { it.placing == null } ?: return@update state
            state.copy(dialog = EditorDialog.CropSize(crop.edit))
        }
    }

    fun onCropSizeTyped(
        side: SizeSide,
        text: String,
    ) = editCropSize { it.typed(side, text) }

    /** The Keep ratio switch. It lasts as long as the dialog. */
    fun onCropRatioKept(keep: Boolean) = editCropSize { it.keepingRatio(keep) }

    /** Opens the Corners step, frame 12d, on the page the session shows, or on the photo's own corners. */
    fun onCropCornersClicked() = updateCrop { it.copy(placing = it.edit.corners ?: PageCorners.whole(it.edit.photoSize)) }

    /** A drag in the Corners step ended after [delta] in photo pixels, as [PageCorners.dragged] drew it live. */
    fun onCropCornersDragged(
        grab: PageGrab,
        delta: Point,
    ) = updateCrop { it.copy(placing = it.placing?.dragged(grab, delta, it.edit.photoSize)) }

    /** Goes back to crop with the page flattened, or as it was when the corners have not changed. */
    fun onCropCornersDoneClicked() = updateCrop { it.copy(edit = it.placing?.let(it.edit::withCorners) ?: it.edit, placing = null) }

    /**
     * Back to the photo as opened: no corners, crop, straighten, turns or flips, and Free. Apply still records it. In the
     * Corners step only its corners go back to the photo's own.
     */
    fun onCropResetClicked() =
        updateCrop {
            if (it.placing == null) CropState(it.edit.reset()) else it.copy(placing = PageCorners.whole(it.edit.photoSize))
        }

    /** Records the session as one Crop step and closes it. Layers stay over the same places of the photo. */
    fun onCropApplyClicked() {
        val crop = controls.value.crop ?: return
        if (!canEdit() || crop.placing != null) return
        controls.update { it.copy(crop = null) }
        changeHistory { it.record(HistoryLabel.Crop, it.document.withCorners(crop.edit.corners).copy(transform = crop.transform)) }
    }

    /** Leaves the Corners step without a change, or drops the session outside it. System back does the same. */
    fun onCropCancelled() {
        controls.update { it.copy(crop = it.crop?.takeIf { crop -> crop.placing != null }?.copy(placing = null)) }
    }

    // Dialogs and messages

    fun onDialogTextChanged(text: String) {
        controls.update { state -> (state.dialog as? EditorDialog.TextDialog)?.let { state.copy(dialog = it.withText(text)) } ?: state }
    }

    fun onDialogConfirmed() {
        when (val dialog = controls.value.dialog) {
            is EditorDialog.CustomColour -> {
                if (!dialog.confirm.isAvailable) return
                val rgb = dialog.typedRgb()
                controls.update { it.copy(dialog = null) }
                applyNewColour(rgb)
            }

            is EditorDialog.RulerAngle -> {
                if (!dialog.confirm.isAvailable) return
                val angle = dialog.text.trim().toInt()
                controls.update { it.copy(dialog = null, ruler = it.ruler.copy(angleDegrees = angle.toFloat())) }
            }

            is EditorDialog.BrushSize -> {
                if (!dialog.confirm.isAvailable) return
                val width = dialog.text.trim().toInt()
                val imageSize = openDraft()?.history?.document?.imageSize ?: return
                controls.update { it.copy(dialog = null) }
                editBrush { it.withImageWidth(width, imageSize) }
                keepBrush()
            }

            is EditorDialog.CropSize -> {
                val size = dialog.size?.takeIf { dialog.confirm.isAvailable } ?: return
                controls.update { it.copy(dialog = null) }
                editCrop { it.sized(size) }
            }

            is EditorDialog.RenameLayer -> {
                if (!dialog.confirm.isAvailable) return
                val name = dialog.text.trim().ifEmpty { null }
                controls.update { it.copy(dialog = null) }
                changeLayer(dialog.layerId) { layer -> HistoryLabel.Rename(layer.ref, name) to layer.copy(name = name) }
            }

            is EditorDialog.RemoveFont -> {
                controls.update { it.copy(dialog = null) }
                removeFont(dialog.font)
            }

            null -> {
                Unit
            }
        }
    }

    fun onDialogDismissed() {
        controls.update { it.copy(dialog = null) }
    }

    /** The message went away, by timing out or a dismiss. */
    fun onUserMessageShown() {
        controls.update {
            if (it.userMessage != null) it.copy(userMessage = null) else it.copy(saveFailureShown = true)
        }
    }

    private suspend fun load() {
        if (session.value != Session.NotLoaded) return
        val draft = autosaver.load(draftId)
        if (draft != null) readFonts(draft.history.document)
        session.value =
            when {
                draft != null -> Session.Open(draft)
                drafts.reread(draftId) is StoredDraft.Damaged -> Session.Failed(EditorLoadFailure.DraftDamaged)
                else -> Session.Failed(EditorLoadFailure.DraftNotFound)
            }
        if (controls.value.closeOnceLoaded) onCloseClicked()
    }

    /** Reads the fonts of the texts and of the next one before the first of them is drawn, and says which one is gone. */
    private suspend fun readFonts(document: Document) {
        val used = document.layers.mapNotNull { (it.shape as? LayerShape.Text)?.look?.font }.distinct()
        val gone = used.filterNot { fonts.has(it) }.firstNotNullOfOrNull { it.name }
        fonts.has(
            settings.settings
                .first()
                .textLook.font,
        )
        if (gone != null) {
            controls.update { it.copy(userMessage = UserMessage(MessageKey.FontGone, listOf(gone))) }
        }
    }

    /** The draft in memory, which Export also changes, or the editor's last one once it is leaving the image. */
    private fun openDraft(): Draft? =
        (session.value as? Session.Open)?.let { open ->
            if (controls.value.leaving) open.draft else autosaver.current(draftId) ?: open.draft
        }

    private fun readyRuler(): RulerState? = (uiState.value as? EditorUiState.Ready)?.ruler

    private fun canEdit(): Boolean = !controls.value.leaving && openDraft() != null

    /** Taps on the image do nothing while crop is open or match angle waits for its points. */
    private fun tappableDocument(point: Point): Document? {
        val controls = controls.value
        if (!canEdit() || !point.isFinite || controls.crop != null || controls.ruler.matchingAngle) return null
        return shownDocument()
    }

    /** The document as the screen shows it, with the changes [commitOpenChanges] would record. */
    private fun shownDocument(): Document? = openDraft()?.history?.document?.let(controls.value::shown)

    private fun hitSlop(viewScale: Float): Float = if (viewScale.isFinite() && viewScale > 0f) HIT_SLOP_DP / viewScale else 0f

    /**
     * The transform menu, the corner marks and deselecting belong to one layer, so they end when another becomes current. The
     * layer that is current already stays as it is, as after a stroke into it or a delete of another one.
     */
    private fun makeCurrent(current: CurrentLayer) {
        controls.update {
            if (it.current == current) it else it.copy(current = current, deselected = false, transformFrom = null, cornerEdit = null)
        }
    }

    /** The user picked the layer [id], so Pointer selects it even when it was current already. */
    private fun select(id: LayerId) {
        makeCurrent(CurrentLayer.Existing(id))
        controls.update { it.copy(deselected = false, checked = emptySet()) }
    }

    /** Deletes [layers], bottom first, as one step. When the current layer goes, one next to it becomes current. */
    private fun deleteLayers(layers: List<Layer>) {
        val ids = layers.mapTo(mutableSetOf()) { it.id }
        val next = openDraft()?.history?.document?.currentWithout(ids, controls.value.current) ?: return
        changeHistory { it.record(HistoryLabel.DeleteLayers(layers.refs()), it.document.removeLayers(ids)) }
        makeCurrent(next)
    }

    /** The current layer while Pointer edits it, as [SelectionState.layer] shows it. */
    private fun pointerLayer(): LayerId? = openDraft()?.history?.document?.let(controls.value::selected)

    /** The layers [SelectionState.group] names, or none when nothing can be edited. */
    private fun group(): List<Layer> =
        if (canEdit()) {
            openDraft()
                ?.history
                ?.document
                ?.let(controls.value::group)
                .orEmpty()
        } else {
            emptyList()
        }

    /** Records what [draw] makes of the document and the current layer as one step, and makes its layer current. False for nothing. */
    private fun addDrawn(
        draw: Document.(CurrentLayer) -> Drawn?,
        label: (Drawn) -> HistoryLabel,
    ): Boolean {
        var added: LayerId? = null
        changeHistory { history ->
            val drawn = history.document.draw(controls.value.current) ?: return@changeHistory history
            added = drawn.layer.id
            history.record(label(drawn), drawn.document)
        }
        added?.let { makeCurrent(CurrentLayer.Existing(it)) }
        return added != null
    }

    /** Only an unlocked layer that is one polygon has corners to edit. */
    private fun Layer.cornersEditable(): Boolean = !locked && shape.singlePolygon() != null

    /**
     * The layer when a lock does not stop it from changing shape or going away, as the screen shows it, so an edit made
     * beside an open Change style sheet keeps the new style.
     */
    private fun editableLayer(id: LayerId): Layer? = if (canEdit()) shownDocument()?.layer(id)?.takeUnless { it.locked } else null

    /** One step on one layer, for the changes a lock does not refuse. */
    private fun changeLayer(
        id: LayerId,
        change: (Layer) -> Pair<HistoryLabel, Layer>,
    ) {
        if (!canEdit()) return
        changeHistory { history ->
            val layer = history.document.layer(id) ?: return@changeHistory history
            val (label, changed) = change(layer)
            history.record(label, history.document.updateLayer(id) { changed })
        }
    }

    private fun recordShape(
        layer: Layer,
        label: HistoryLabel,
        shape: LayerShape,
    ) = changeHistory { it.record(label, it.document.updateLayer(layer.id) { old -> old.copy(shape = shape) }) }

    /**
     * Records words being typed, an open Change style sheet and a moving opacity slider first, so they land below the step [change] makes.
     * False when history stays as it was.
     */
    private fun changeHistory(change: (History) -> History): Boolean {
        if (controls.value.leaving) return false
        commitOpenChanges()
        return recordHistory(change)
    }

    private fun commitOpenChanges() {
        commitTyping()
        val restyle = controls.value.restyle?.takeIf { it.style != null }
        val retext = controls.value.retext?.takeIf { it.text != null }
        val drag = controls.value.opacityDrag
        if (restyle == null && retext == null && drag == null) return
        controls.update { it.copy(restyle = it.restyle?.copy(style = null), retext = it.retext?.copy(text = null), opacityDrag = null) }
        recordHistory { history ->
            val layer = retext?.let { history.document.layer(it.layerId) } ?: return@recordHistory history
            val changed = retext.applyTo(history.document)
            if (changed == history.document) history else history.record(HistoryLabel.ChangeStyle(layer.ref), changed)
        }
        recordHistory { history ->
            val layer = restyle?.let { history.document.layer(it.layerId) } ?: return@recordHistory history
            history.record(HistoryLabel.ChangeStyle(layer.ref), restyle.applyTo(history.document))
        }
        recordHistory { history ->
            val layer = drag?.let { history.document.layer(it.layerId) } ?: return@recordHistory history
            history.record(HistoryLabel.PreviewOpacity(layer.ref, drag.opacity), drag.applyTo(history.document))
        }
    }

    private fun recordHistory(change: (History) -> History): Boolean {
        // A write submitted now could land after the delete and leave a draft.json with no source
        if (controls.value.leaving) return false
        val draft = openDraft() ?: return false
        val history = change(draft.history)
        if (history == draft.history) return false
        // Applied to the latest draft, so a choice Export wrote meanwhile stays
        val updated = autosaver.update(draftId) { it.copy(history = history) } ?: return false
        session.value = Session.Open(updated)
        // A checked layer that an undo or delete took away stays unchecked when a redo brings it back
        controls.update {
            val checked = it.checked.filterTo(mutableSetOf()) { id -> history.document.layer(id) != null }
            val withChecked =
                (
                    if (checked.size ==
                        it.checked.size
                    ) {
                        it
                    } else {
                        it.copy(checked = checked)
                    }
                ).followingSteps(draft.history, history).forgettingLinks(history.document)
            // The current layer comes back on a redo, and then selected with its box
            val gone = history.document.resolve(it.current) != it.current
            if (gone) withChecked.copy(deselected = false, cornerEdit = null) else withChecked
        }
        // Once a write has succeeded, the next failure is news again
        if (!autosaver.lastWriteFailed.value) controls.update { it.copy(saveFailureShown = false) }
        leaveUnselectedStyle()
        return true
    }

    /** Undo, redo and history jumps, which wait while crop or typing is open, as [HistoryState.undo] says then. */
    private fun moveInHistory(change: (History) -> History): Boolean =
        controls.value.crop == null && controls.value.typing == null && changeHistory(change)

    /** An undo or redo, which says what [move] names once it is done. */
    private fun stepInHistory(
        move: (History) -> HistoryMove?,
        change: (History) -> History,
    ) {
        var moved: HistoryMove? = null
        val done =
            moveInHistory { history ->
                moved = move(history)
                change(history)
            }
        if (done) controls.update { it.copy(historyMove = moved) }
    }

    private fun editCrop(change: (CropEdit) -> CropEdit) = updateCrop { it.copy(edit = change(it.edit)) }

    private fun updateCrop(change: (CropState) -> CropState) {
        if (controls.value.leaving) return
        controls.update { it.copy(crop = it.crop?.let(change)) }
    }

    private fun editCropSize(change: (EditorDialog.CropSize) -> EditorDialog.CropSize) {
        controls.update { state -> (state.dialog as? EditorDialog.CropSize)?.let { state.copy(dialog = change(it)) } ?: state }
    }

    private fun showFailure(key: MessageKey) {
        controls.update { it.copy(userMessage = UserMessage(key, kind = MessageKind.Sticky)) }
    }

    private fun openSheet(
        sheet: EditorSheet,
        restyle: Restyle? = null,
    ) {
        if (controls.value.crop != null) return
        leaveSheet()
        val opened = if (sheet == EditorSheet.Style) currentNewLayerStyle() else null
        val memory = opened?.let { styleMemory().remember(it) }
        controls.update { it.copy(sheet = sheet, restyle = restyle, styleMemory = memory ?: it.styleMemory) }
    }

    /**
     * Closes the open sheet. The new layer style, the colour and strengths a style sheet keeps, and the brush go to
     * Settings once here rather than on every slider move. A Change style sheet records its one step instead.
     */
    private fun leaveSheet() {
        val closing = controls.value
        sheetText()?.let(::rememberText)
        commitOpenChanges()
        if (closing.sheet == EditorSheet.Style) {
            val style = closing.newLayerStyle
            val memory = closing.styleMemory
            if (style != null || closing.changedBrush || memory != null) {
                writeSettings { settings ->
                    val remembered = memory?.writeTo(settings) ?: settings
                    closing.brushTo(remembered).copy(defaultStyle = style ?: remembered.defaultStyle)
                }
            }
        }
        controls.update {
            it.withoutSheet()
        }
    }

    /** A wide window's style panel stays open while its user picks another tool, so it goes with the last one that draws. */
    private fun leaveStyleSheetFor(tool: EditorTool) {
        if (controls.value.sheet == EditorSheet.Style && !tool.draws) leaveSheet()
    }

    /** A wide window's Change style panel stays open beside the image, so it goes when its shape is no longer the one to edit. */
    private fun leaveUnselectedStyle() {
        val id = controls.value.let { it.restyle?.layerId ?: it.retext?.layerId } ?: return
        if (pointerLayer() != id || editableLayer(id) == null) leaveSheet()
    }

    private fun writeSettings(change: (Settings) -> Settings) {
        viewModelScope.launch {
            if (!settings.update(change)) {
                controls.update { it.copy(userMessage = UserMessage(MessageKey.SettingsNotSaved)) }
            }
        }
    }

    /** Null in the controls follows Settings until a style sheet opens. */
    private fun styleMemory(): StyleMemory = controls.value.styleMemory ?: currentSettings.value?.let(StyleMemory::of) ?: StyleMemory()

    /** What switching kinds in the open sheet goes back to. A Change style sheet keeps its own, so the next stroke does not get it. */
    private fun sheetMemory(): StyleMemory = controls.value.restyle?.memory ?: styleMemory()

    private fun currentNewLayerStyle(): RedactionStyle? =
        controls.value.newLayerStyle ?: (uiState.value as? EditorUiState.Ready)?.newLayerStyle

    /** The brush or the eraser, whichever is on. Null until Settings are read. */
    private fun activeBrush(): Brush? = currentSettings.value?.let(controls.value::activeBrush)

    /** The eraser keeps its size to itself and shares the caps. */
    private fun editBrush(change: (Brush) -> Brush) {
        val settings = currentSettings.value ?: return
        controls.update {
            val changed = change(it.activeBrush(settings))
            if (it.erasing) {
                it.copy(eraserSize = changed.sizePercent, brush = (it.brush ?: settings.defaultBrush).copy(caps = changed.caps))
            } else {
                it.copy(brush = changed)
            }
        }
    }

    private fun keepBrush() {
        val shown = controls.value
        if (shown.sheet != EditorSheet.Style && shown.changedBrush) writeSettings(shown::brushTo)
    }

    /** The style the open sheet changes, or null with no style sheet open. */
    private fun editableStyle(): RedactionStyle? =
        when (controls.value.sheet) {
            EditorSheet.Style -> currentNewLayerStyle()
            EditorSheet.LayerStyle -> shownDocument()?.let { controls.value.restyle?.styleIn(it) }
            else -> null
        }

    private fun editStyle(change: (RedactionStyle, StyleMemory) -> RedactionStyle) {
        val style = editableStyle() ?: return
        val memory = sheetMemory()
        val next = change(style, memory)
        if (next == style) return
        controls.update {
            if (it.restyle != null) {
                it.copy(restyle = it.restyle.copy(memory = memory.remember(next), style = next))
            } else {
                it.copy(newLayerStyle = next, styleMemory = memory.remember(next))
            }
        }
    }

    /** A custom or picked colour: the sheet's style turns solid in it, and it joins the recent colours. */
    private fun applyNewColour(rgb: Int) {
        if (sheetColour() == null) return
        val colour = rgb and RGB
        onStyleColourSelected(colour)
        val current = controls.value.recentColours ?: (uiState.value as? EditorUiState.Ready)?.recentColours ?: emptyList()
        val recents = RecentColours.add(current, colour)
        if (recents == current) return
        controls.update { it.copy(recentColours = recents) }
        writeSettings { it.copy(recentColours = recents) }
    }

    private fun readyState(
        draft: Draft,
        controls: Controls,
        settings: Settings,
        writeFailed: Boolean,
    ): EditorUiState.Ready {
        val history = draft.history
        val files = drafts.files(draftId)
        val document = controls.shown(history.document)
        val layers = document.layers
        val newLayerStyle = controls.newLayerStyle ?: settings.defaultStyle
        val brush = controls.activeBrush(settings)
        val sheet = controls.sheet
        val sheetStyle = if (sheet == EditorSheet.Style) newLayerStyle else controls.restyle?.styleIn(document)
        val checked = controls.checked.filterTo(mutableSetOf()) { id -> layers.any { it.id == id } }
        val current = document.resolve(controls.typing?.let { CurrentLayer.Existing(it.layerId) } ?: controls.current)
        val pending = current as? CurrentLayer.Pending
        return EditorUiState.Ready(
            document = document,
            files = files,
            tool = controls.tool,
            erasing = controls.erasing,
            newLayerStyle = newLayerStyle,
            brush = brush,
            ruler = controls.ruler.copy(snapStepDegrees = controls.snapStepDegrees ?: settings.snapStepDegrees),
            snapToLayers = controls.snapToLayers ?: settings.snapToLayers,
            current = current,
            draw = controls.draw(document, current),
            newLayer = if (pending != null) unavailable(UnavailableReason.LayerStillEmpty) else Availability.Available,
            addImage =
                AddImageState(
                    open = if (controls.addingImage) unavailable(UnavailableReason.ImageOpening) else Availability.Available,
                    paste =
                        when {
                            controls.addingImage -> unavailable(UnavailableReason.ImageOpening)
                            controls.clipboardHasImage -> Availability.Available
                            else -> unavailable(UnavailableReason.ClipboardHasNoImage)
                        },
                    request = controls.imageRequest,
                ),
            selection = controls.selection(document, history),
            typing = controls.typing?.let { TypingState(it.text, it.tapped) },
            textSheet =
                (controls.typing?.text ?: controls.retext?.let { document.layer(it.layerId)?.shape as? LayerShape.Text })
                    ?.takeIf { sheet == EditorSheet.Text }
                    ?.let { controls.textSheet(it, document) },
            fontsRevision = controls.fontsRevision,
            layersPanel =
                LayersPanelState(
                    rows =
                        layers.asReversed().map {
                            LayerRow(
                                layer = it,
                                delete = it.lockable(),
                                current = it.id == (current as? CurrentLayer.Existing)?.id,
                                imagePath = (it.shape as? LayerShape.Image)?.let { image -> files.imagePath(image.id) },
                            )
                        },
                    checked = checked,
                    delete = panelDelete(document, checked, current),
                    merge = document.mergeRefusal(current)?.let(::unavailable) ?: Availability.Available,
                    pending = pending?.let { PendingRow(pendingRef(document), pendingRowIndex(layers, it.below)) },
                ),
            crop = controls.crop,
            pick = controls.pick.takeIf { sheet != null },
            styleSheet =
                if (sheetStyle != null) {
                    StyleSheetState(
                        style = sheetStyle,
                        brush = brush,
                        target = if (controls.restyle != null) StyleTarget.Shapes else controls.styleTarget,
                        strengthPick =
                            if (hasStrengthToPick(document)) {
                                Availability.Available
                            } else {
                                unavailable(UnavailableReason.NoStrengthOnImage)
                            },
                    )
                } else {
                    null
                },
            showStyleHint = !(controls.styleHintDismissed || settings.styleHintDismissed),
            recentColours = controls.recentColours ?: settings.recentColours,
            history =
                history.toHistoryState().let {
                    when {
                        controls.crop != null -> {
                            it.copy(undo = unavailable(UnavailableReason.CropOpen), redo = unavailable(UnavailableReason.CropOpen))
                        }

                        controls.typing != null -> {
                            it.copy(undo = unavailable(UnavailableReason.TypingOpen), redo = unavailable(UnavailableReason.TypingOpen))
                        }

                        // The sheet records first, and its step drops the steps redo could reach
                        controls.retext?.let { open -> open.applyTo(history.document) != history.document } == true ||
                            controls.restyle?.let { open -> open.styleIn(document) != open.styleIn(history.document) } == true -> {
                            it.copy(redo = unavailable(UnavailableReason.NothingToRedo))
                        }

                        else -> {
                            it
                        }
                    }
                },
            sheet = sheet,
            slidingLayer =
                controls.opacityDrag?.layerId
                    ?: controls.restyle?.takeIf { it.style != null }?.layerId
                    ?: controls.typing?.layerId
                    ?: controls.retext?.layerId,
            // A rename whose layer went away has nothing left to rename
            dialog = controls.dialog.takeUnless { dialog -> dialog is EditorDialog.RenameLayer && document.layer(dialog.layerId) == null },
            userMessage =
                controls.userMessage
                    ?: UserMessage(
                        MessageKey.DraftNotSaved,
                        kind = MessageKind.Sticky,
                    ).takeIf { writeFailed && !controls.saveFailureShown },
            historyMove = controls.historyMove,
            openExport = controls.openExport,
            // An undo or delete before the app moved the view leaves nothing to move to
            locateLayer = controls.locateLayer?.takeIf { document.layer(it) != null },
            magnifier = controls.magnifier ?: settings.magnifier,
            hapticTickOnSnap = settings.hapticTickOnSnap,
            closed = controls.closed,
        )
    }

    private fun Controls.textSheet(
        text: LayerShape.Text,
        document: Document,
    ): TextSheetState {
        val traits = texts.traits(text.look.font)
        return TextSheetState(
            text = text,
            tab = textTab,
            sizePercent = TextSize.percent(text.size, document.imageSize),
            fonts = fontList,
            traits = traits ?: texts.traits(TextFont.StandIn) ?: FontTraits(FontWeights.Steps(listOf(TextLook.REGULAR_WEIGHT))),
            fontGone = traits == null,
        )
    }

    private fun Controls.draw(
        document: Document,
        current: CurrentLayer,
    ): Availability {
        val refusal =
            if (erasing) document.eraseRefusal(current) else (document.paintTarget(current) as? PaintTarget.Refused)?.reason
        return refusal?.let(::unavailable) ?: Availability.Available
    }

    /** The transform menu of [layer], or null while it is closed. */
    private fun Controls.transformMenu(
        history: History,
        layer: Layer,
    ): TransformMenu? {
        val run = transformRun(history, layer) ?: return null
        val lockable = layer.lockable()
        val tab = shownTab(layer)

        fun reach(steps: Int): Availability =
            when {
                layer.locked || tab.control != TransformControl.Size -> lockable
                layer.shape.transformed(stepChange(history, layer, tab, steps)) != layer.shape -> Availability.Available
                steps < 0 -> unavailable(UnavailableReason.LayerAtMinimumSize)
                else -> unavailable(UnavailableReason.LayerOutOfRange)
            }
        return TransformMenu(
            tab = tab,
            tabs = TransformMenu.tabsFor(linked(layer)),
            degrees = shownAngle(history, layer),
            less = reach(-1),
            more = reach(1),
            reset = if (layer.locked || run.start != layer.shape) lockable else unavailable(UnavailableReason.NothingToReset),
        )
    }

    private fun Controls.selection(
        document: Document,
        history: History,
    ): SelectionState {
        val layer = selected(document)?.let(document::layer)
        val lockable = layer?.lockable() ?: Availability.Available
        val corners =
            layer
                ?.takeIf { cornerEdit != null && it.cornersEditable() }
                ?.shape
                ?.singlePolygon()
                ?.points
        // An undo can take away the corner the mark was on
        val marked = cornerEdit?.marked?.takeIf { corners != null && it in corners.indices }
        val remove =
            when {
                corners == null || marked == null -> unavailable(UnavailableReason.NoCornerMarked)
                corners.size <= MIN_POLYGON_CORNERS -> unavailable(UnavailableReason.PolygonAtMinimumCorners)
                removeCorner(corners, marked) == null -> unavailable(UnavailableReason.LayerHasNoArea)
                else -> Availability.Available
            }
        return SelectionState(
            shape = selectionShape,
            squareForms = squareForms,
            layer =
                layer?.let {
                    LayerSelection(
                        id = it.id,
                        edit = lockable,
                        delete = lockable,
                        locks = locks,
                        linked = linked(it),
                        transform = transformMenu(history, it),
                        corners = corners != null,
                        markedCorner = marked,
                        removeCorner = remove,
                        restyle = lockable.takeIf { _ -> it.shape is LayerShape.Region },
                        layer = it,
                    )
                },
            group = group(document).map(Layer::id),
            groupHidden = group(document).let { group -> group.isNotEmpty() && group.all(Layer::hidden) },
        )
    }

    /** The current polygon's corners show, and [marked] is the one Remove corner takes. */
    private data class CornerEdit(
        val marked: Int? = null,
    )

    private sealed interface Session {
        data object NotLoaded : Session

        data class Failed(
            val reason: EditorLoadFailure,
        ) : Session

        data class Open(
            val draft: Draft,
        ) : Session
    }

    /** Editor state that is not the draft. Settings fill the rest when the state is built. */
    private data class Controls(
        val tool: EditorTool = EditorTool.Hand,
        /** Brush erases. Only ever set while it is the tool. */
        val erasing: Boolean = false,
        /** Null follows Settings until the style sheet changes it. */
        val newLayerStyle: RedactionStyle? = null,
        /** Null follows Settings until the brush changes. */
        val brush: Brush? = null,
        /** Null follows Settings until the eraser's size changes. */
        val eraserSize: Float? = null,
        /** Null follows Settings until a colour is added. */
        val recentColours: List<Int>? = null,
        /**
         * The colour and strengths a style sheet last had, so switching kinds keeps them, also after a sheet is closed.
         * Null follows Settings until a style sheet opens.
         */
        val styleMemory: StyleMemory? = null,
        /** Set by "Got it", so the hint stays hidden if the write fails. */
        val styleHintDismissed: Boolean = false,
        /** A preview opacity slider being dragged, shown on the canvas and recorded on release. */
        val opacityDrag: OpacityDrag? = null,
        /** The words being typed on the image, shown there and recorded when typing ends. */
        val typing: Typing? = null,
        /** Set while [sheet] is [EditorSheet.LayerStyle]. */
        val restyle: Restyle? = null,
        /** Set while [sheet] is [EditorSheet.Text] and no words are typed. */
        val retext: Retext? = null,
        /** The tab the Text sheet is on, which it opens at again. */
        val textTab: TextTab = TextTab.Font,
        /** Null follows Settings until a text was typed or changed. */
        val textLook: TextLook? = null,
        val textSize: Float? = null,
        /** The list of fonts in the Text sheet, or null while it is closed. */
        val fontList: FontListState? = null,
        val fontsRevision: Int = 0,
        val ruler: RulerState = RulerState(),
        /** The ruler came on once, so it no longer takes the view's turn. */
        val rulerOpened: Boolean = false,
        /** Null follows Settings until the snap step menu picks a step, which keeps it if the write fails. */
        val snapStepDegrees: Int? = null,
        /** Null follows Settings until the toggle is used. */
        val snapToLayers: Boolean? = null,
        /** Null follows Settings until the magnifier button turns it, which keeps it if the write fails. */
        val magnifier: Boolean? = null,
        val selectionShape: SelectionShape = SelectionShape.Rectangle,
        val squareForms: Set<SelectionShape> = emptySet(),
        /** Read through [Document.resolve], since an undo may have taken the layer away. */
        val current: CurrentLayer = CurrentLayer.Pending(),
        /** A tap on nothing with Pointer let go of the current layer, which stays current for the other tools. */
        val deselected: Boolean = false,
        /** The history step the transform menu opened on, or null while it is closed. */
        val transformFrom: Int? = null,
        /** Read through [shownTab], since the current layer may not have it. */
        val transformTab: TransformTab = TransformTab.X,
        /** What fingers on the image leave as it is, for every layer until the image is closed. */
        val locks: Set<TransformControl> = emptySet(),
        /** The layers whose sides the user linked or unlinked. Read through [linked], which knows how the others start. */
        val links: Map<LayerId, Boolean> = emptyMap(),
        /** A second tap on the selected polygon shows its corners in place of the box handles. Null shows the box. */
        val cornerEdit: CornerEdit? = null,
        /** The rows checked in the layers panel, which with Pointer are also the [group] on the image. */
        val checked: Set<LayerId> = emptySet(),
        val crop: CropState? = null,
        val pick: StylePick? = null,
        val sheet: EditorSheet? = null,
        val dialog: EditorDialog? = null,
        val userMessage: UserMessage? = null,
        val historyMove: HistoryMove? = null,
        /** The current run of failed autosaves was reported and dismissed. */
        val saveFailureShown: Boolean = false,
        /** Back came while the draft was loading. */
        val closeOnceLoaded: Boolean = false,
        /** The close step is deleting the draft or waiting for its last write. History changes wait it out. */
        val closing: Boolean = false,
        val closed: Boolean = false,
        /**
         * The image was left, with its draft deleted or kept. Unlike [closed], never reset, so a
         * leaving editor never shows or changes the draft that is there now.
         */
        val left: Boolean = false,
        val openExport: Boolean = false,
        val locateLayer: LayerId? = null,
        val clipboardHasImage: Boolean = false,
        val imageRequest: ImageRequest? = null,
        /** An image is being copied into the draft. */
        val addingImage: Boolean = false,
    ) {
        val leaving: Boolean get() = closing || left

        private val pointing: Boolean get() = tool == EditorTool.Pointer && crop == null && typing == null

        /** [document] with the changes that are on screen and not recorded yet. */
        fun shown(document: Document): Document {
            val typed = typing?.applyTo(document, current) ?: retext?.applyTo(document) ?: document
            val restyled = restyle?.applyTo(typed) ?: typed
            return opacityDrag?.applyTo(restyled) ?: restyled
        }

        fun withoutSheet(): Controls =
            copy(
                sheet = null,
                restyle = null,
                retext = null,
                fontList = null,
                pick = null,
                dialog = dialog.takeUnless { it is EditorDialog.CustomColour || it is EditorDialog.RemoveFont },
            )

        /** The current layer while Pointer edits it, or null when it edits none. */
        fun selected(document: Document): LayerId? =
            (document.resolve(current) as? CurrentLayer.Existing)
                ?.id
                ?.takeIf { pointing && !deselected && group(document).isEmpty() }

        /**
         * The checked layers Pointer edits together, bottom first. Hidden ones belong, so the group's eye can show them
         * again. A locked one stays checked for the panel's Delete and is left out here, and a single one is no group.
         */
        fun group(document: Document): List<Layer> =
            document.layers
                .filter { pointing && it.id in checked && !it.locked }
                .takeIf { it.size > 1 }
                .orEmpty()

        /** After a tap on nothing. The layer that was current stays current for the other tools. */
        fun withNothingSelected(document: Document): Controls {
            val cleared = copy(checked = emptySet())
            // With nothing selected there is nothing to remember, so a layer a redo brings back shows
            return if (cleared.selected(document) ==
                null
            ) {
                cleared
            } else {
                cleared.copy(deselected = true, transformFrom = null, cornerEdit = null)
            }
        }

        /** What moves, resizes and turns did to [layer], as shown, since the transform menu opened, or null while it is closed. */
        fun transformRun(
            history: History,
            layer: Layer,
        ): TransformRun? = transformFrom?.let { history.transformRun(layer.id, it, layer.shape) }

        /** [TransformMenu.degrees] of [layer]. */
        fun shownAngle(
            history: History,
            layer: Layer,
        ): Float {
            val transform = history.document.transform
            return layer.shape.ownAngle(history.document.imageSize, transform)
                ?: halfTurnRange(clockwiseTurn(transformRun(history, layer)?.degrees ?: 0f, transform))
        }

        fun linked(layer: Layer): Boolean = links[layer.id] ?: layer.shape.keepsRatio()

        /** The tab whose dial and keys show for [layer]. */
        fun shownTab(layer: Layer): TransformTab {
            val sides = setOf(TransformTab.Width, TransformTab.Height)
            return when {
                linked(layer) -> if (transformTab in sides) TransformTab.Size else transformTab
                transformTab == TransformTab.Size -> TransformTab.Width
                else -> transformTab
            }
        }

        /** What a key of the transform menu does when it takes [tab]'s value [steps] steps up, as far as [layer] goes. */
        fun stepChange(
            history: History,
            layer: Layer,
            tab: TransformTab,
            steps: Int,
        ): LayerTransform {
            val document = history.document
            val by =
                if (tab == TransformTab.Angle) {
                    tab.stepped(from = shownAngle(history, layer), by = steps * ANGLE_STEP)
                } else {
                    layer.shape.reachable(tab, steps.toFloat(), document.imageSize, document.transform)
                }
            return layer.shape.changeOf(tab, by, document.imageSize, document.transform)
        }

        /** A step recorded after an undo past the one the menu opened on replaces that one, so Reset goes back to the step before it. */
        fun followingSteps(
            from: History,
            to: History,
        ): Controls {
            val opened = transformFrom ?: return this
            return if (to.steps.getOrNull(opened) === from.steps[opened]) this else copy(transformFrom = (to.current - 1).coerceAtLeast(0))
        }

        /** An undone layer gives its id back, and the next one to take it starts as its own shape says. */
        fun forgettingLinks(document: Document): Controls = copy(links = links.filterKeys { it.value < document.nextLayerId })

        val changedBrush: Boolean get() = brush != null || eraserSize != null

        val styleTarget: StyleTarget
            get() =
                when {
                    erasing -> StyleTarget.Eraser
                    tool == EditorTool.Select -> StyleTarget.Shapes
                    else -> StyleTarget.Brush
                }

        /** The brush, or the eraser while it is on, which has a size of its own and the brush's caps. */
        fun activeBrush(settings: Settings): Brush {
            val brush = brush ?: settings.defaultBrush
            return if (erasing) brush.copy(sizePercent = eraserSize ?: settings.eraserSize) else brush
        }

        fun brushTo(settings: Settings): Settings =
            settings.copy(defaultBrush = brush ?: settings.defaultBrush, eraserSize = eraserSize ?: settings.eraserSize)
    }
}

/** The words being typed. A new text goes into the document where [Document.draw] puts it once it has a letter. */
private data class Typing(
    val layerId: LayerId,
    val isNew: Boolean,
    val text: LayerShape.Text,
    val tapped: Point,
) {
    fun applyTo(
        document: Document,
        current: CurrentLayer,
    ): Document =
        when {
            !isNew -> document.updateLayer(layerId) { it.copy(shape = text) }
            text.words.isBlank() -> document
            else -> document.draw(text, current)?.document ?: document
        }
}

/** The open Text sheet of one text. [text] is what it changed to since the last step, or null for nothing. */
private data class Retext(
    val layerId: LayerId,
    val text: LayerShape.Text? = null,
) {
    fun applyTo(document: Document): Document = if (text == null) document else document.updateLayer(layerId) { it.copy(shape = text) }
}

/** What the user knows the font by, or null for one of the app's own, which is never gone. */
private val TextFont.name: String?
    get() =
        when (this) {
            is TextFont.BuiltIn -> null
            is TextFont.Phone -> family
            is TextFont.Added -> name
        }

private fun FontFailure.toMessageKey(): MessageKey =
    when (this) {
        FontFailure.NotAFont -> MessageKey.NotAFont
        FontFailure.NotDrawable -> MessageKey.FontNotDrawable
        FontFailure.NotCopied -> MessageKey.FontNotCopied
    }

/** The colour a tab of the Text sheet sets. */
private fun TextLook.colourOf(tab: TextTab): Int =
    when (tab) {
        TextTab.Font, TextTab.Spacing, TextTab.Colour -> rgb
        TextTab.Outline -> outline.rgb
        TextTab.Shadow -> shadow.rgb
        TextTab.Background -> background.rgb
    }

private fun TextLook.withColour(
    tab: TextTab,
    rgb: Int,
): TextLook =
    when (tab) {
        TextTab.Font, TextTab.Spacing, TextTab.Colour -> copy(rgb = rgb)
        TextTab.Outline -> copy(outline = outline.copy(rgb = rgb))
        TextTab.Shadow -> copy(shadow = shadow.copy(rgb = rgb))
        TextTab.Background -> copy(background = background.copy(rgb = rgb))
    }

private data class OpacityDrag(
    val layerId: LayerId,
    val opacity: Float,
) {
    fun applyTo(document: Document): Document = document.updateLayer(layerId) { it.copy(previewOpacity = opacity) }
}

/** The open Change style sheet of one shape. [style] is what it changed to since the last step, or null for nothing. */
private data class Restyle(
    val layerId: LayerId,
    val memory: StyleMemory,
    val style: RedactionStyle? = null,
) {
    fun applyTo(document: Document): Document =
        if (style == null) document else document.updateLayer(layerId) { it.copy(shape = it.shape.withStyle(style)) }

    fun styleIn(document: Document): RedactionStyle? = (document.layer(layerId)?.shape as? LayerShape.Region)?.style
}

private fun unavailable(reason: UnavailableReason): Availability = Availability.Unavailable(reason)

private fun RulerState.leavingMatch(): RulerState = copy(matchingAngle = false, matchAngleLift = Availability.Available)

private const val RGB = 0xFFFFFF

/** Degrees per step of the transform menu's angle keys. */
private const val ANGLE_STEP = 0.1f

/** A shape a layer can keep: paths of finite points each at least 1 pixel wide, or a valid region. */
private fun LayerShape.isKeepable(): Boolean =
    when (this) {
        is LayerShape.Stroke -> {
            (paths.isNotEmpty() || merged.isNotEmpty()) &&
                isFinite() &&
                (paths + merged.flatMap { it.erases }).all { it.points.isNotEmpty() && it.width >= MIN_LAYER_SIZE } &&
                merged.all { it.shape.isKeepable() }
        }

        is LayerShape.Region -> {
            parts.isValidRegion()
        }

        is LayerShape.Framed -> {
            area.orEmpty().isValidRegion()
        }
    }

/** How history names several layers, top first as the panel lists them. */
private fun List<Layer>.refs(): List<LayerRef> = asReversed().map(Layer::ref)

private fun Layer.lockable(): Availability = if (locked) unavailable(UnavailableReason.LayerLocked) else Availability.Available

/** Whether the panel's Delete can take the [checked] rows, or the [current] layer with none of them checked. */
private fun panelDelete(
    document: Document,
    checked: Set<LayerId>,
    current: CurrentLayer,
): Availability {
    val taken = document.layers.filter { if (checked.isEmpty()) CurrentLayer.Existing(it.id) == current else it.id in checked }
    return when {
        document.layers.isEmpty() -> unavailable(UnavailableReason.NoLayersToDelete)
        taken.any { it.locked } -> unavailable(UnavailableReason.LayerLocked)
        else -> Availability.Available
    }
}

/** The name a new empty layer shows, which is the one the stroke layer it becomes takes. */
private fun pendingRef(document: Document): LayerRef = LayerRef(LayerKind.Stroke, document.nextStrokeNumber, null)

/** Where the empty layer's row goes in the top-first panel: just above [below], or first. */
private fun pendingRowIndex(
    layers: List<Layer>,
    below: LayerId?,
): Int = below?.let { id -> layers.size - 1 - layers.indexOfFirst { it.id == id } } ?: 0

private val HEX_COLOUR = Regex("[0-9A-Fa-f]{6}")

/** Checks the text the way Confirm will read it, so the dialog can say why Confirm is unavailable. */
internal fun EditorDialog.TextDialog.withText(text: String): EditorDialog.TextDialog =
    when (this) {
        is EditorDialog.RulerAngle -> {
            copy(text = text, confirm = availableIf(text.trim().toIntOrNull() in 0..359, UnavailableReason.RulerAngleInvalid))
        }

        is EditorDialog.BrushSize -> {
            copy(
                text = text,
                confirm = availableIf(text.trim().toIntOrNull()?.let(widths::contains) == true, UnavailableReason.PixelsOutOfRange),
            )
        }

        is EditorDialog.RenameLayer -> {
            copy(text = text, confirm = availableIf(text.trim().length <= Layer.MAX_NAME_LENGTH, UnavailableReason.LayerNameTooLong))
        }

        is EditorDialog.CustomColour -> {
            copy(text = text, confirm = availableIf(HEX_COLOUR.matches(text.trim().removePrefix("#")), UnavailableReason.ColourHexInvalid))
        }
    }

private fun availableIf(
    ok: Boolean,
    reason: UnavailableReason,
): Availability = if (ok) Availability.Available else Availability.Unavailable(reason)
