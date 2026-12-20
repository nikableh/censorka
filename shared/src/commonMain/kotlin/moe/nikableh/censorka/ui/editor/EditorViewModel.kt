package moe.nikableh.censorka.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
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
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.data.template.TemplateRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RecentColours
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.EditReach
import moe.nikableh.censorka.domain.geometry.HIT_SLOP_DP
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.MATCH_MIN_DISTANCE_DP
import moe.nikableh.censorka.domain.geometry.MIN_LAYER_SIZE
import moe.nikableh.censorka.domain.geometry.MIN_POLYGON_CORNERS
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.SNAP_DISTANCE_DP
import moe.nikableh.censorka.domain.geometry.SnapTargets
import moe.nikableh.censorka.domain.geometry.growShrink
import moe.nikableh.censorka.domain.geometry.hasArea
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.geometry.isValidRegion
import moe.nikableh.censorka.domain.geometry.matchMinDistance
import moe.nikableh.censorka.domain.geometry.matchRulerAngle
import moe.nikableh.censorka.domain.geometry.normalizeRulerAngle
import moe.nikableh.censorka.domain.geometry.nudge
import moe.nikableh.censorka.domain.geometry.polygonRegion
import moe.nikableh.censorka.domain.geometry.removeCorner
import moe.nikableh.censorka.domain.geometry.rulerStroke
import moe.nikableh.censorka.domain.geometry.setStrokeWidth
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.shownDeltaToSource
import moe.nikableh.censorka.domain.geometry.singlePolygon
import moe.nikableh.censorka.domain.geometry.snapRulerAngle
import moe.nikableh.censorka.domain.geometry.snapTargets
import moe.nikableh.censorka.domain.geometry.strokeWidthScale
import moe.nikableh.censorka.domain.geometry.translationTo
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.StyleSession
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.domain.template.TemplateApplied
import moe.nikableh.censorka.domain.template.TemplateFromDocument
import moe.nikableh.censorka.domain.template.applyTo
import moe.nikableh.censorka.domain.template.availabilityFor
import moe.nikableh.censorka.domain.template.toTemplate
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.math.roundToInt

/**
 * The editor. Every committed change goes through [History] and is handed to the [Autosaver]. Gestures in progress
 * stay in the app, which calls one method when a gesture ends.
 */
@Inject
class EditorViewModel(
    private val drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val templates: TemplateRepository,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
    private val exportCache: ExportCache,
) : ViewModel() {
    private val session = MutableStateFlow<Session>(Session.NotLoaded)
    private val controls = MutableStateFlow(Controls())

    /** The latest templates, for the actions that need a whole template. Live while the screen collects [uiState]. */
    private val templateList: StateFlow<List<Template>> =
        templates.templates.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The latest Settings, for the style sheet's memory. Live while the screen collects [uiState]. */
    private val currentSettings: StateFlow<Settings?> =
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val uiState: StateFlow<EditorUiState> =
        combine(
            combine(session.onStart { load() }, autosaver.draft, ::Pair),
            controls,
            templateList,
            currentSettings.filterNotNull(),
            autosaver.lastWriteFailed,
        ) { (session, live), controls, templates, settings, writeFailed ->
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
                        templates,
                        settings,
                        writeFailed,
                    )
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUiState.Loading)

    // Closing and leaving

    /**
     * The back arrow, system back and a share that arrives. It never asks. With unexported changes the draft stays for
     * the start screen's restore card, once its last write is through, so a kill right after still restores the last
     * step. Without them the draft goes. While crop is open, system back should call [onCropCancelled] instead, and
     * this still leaves the image, so a share waiting for it is not stuck.
     */
    fun onCloseClicked() {
        if (controls.value.leaving) return
        // A style sheet can stay open beside the image, and its changes count as unexported too
        leaveSheet()
        val keep = openDraft()?.hasUnexportedChanges ?: return
        controls.update { it.copy(closing = true) }
        viewModelScope.launch {
            // A failed last write is already on screen, and the draft in memory still restores in this process
            val left =
                if (keep) {
                    autosaver.flush()
                    true
                } else {
                    autosaver.discard()
                }
            if (left) {
                exportCache.clear()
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
     * Export in the top bar. An open Change style sheet records its step first, so Export sees it. Export reads the
     * draft in memory, which already holds every committed step. Nothing happens during crop, whose controls replace
     * the top bar.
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

    /**
     * Review on Export's template warning, frame 47. The layers sheet opens with every layer still under review checked,
     * so they show as selected rows next to the template chip's Done.
     */
    fun onReviewTemplateLayersRequested() {
        if (!canEdit() || controls.value.crop != null) return
        val inReview =
            openDraft()
                ?.history
                ?.document
                ?.layers
                ?.filter { it.inReview }
                ?.map { it.id } ?: return
        if (inReview.isEmpty()) return
        openSheet(EditorSheet.Layers)
        selectLayer(null)
        controls.update { it.copy(checked = inReview.toSet()) }
    }

    /** The app could not decode the draft's copy of the source for the preview. */
    fun onImageUnreadable() {
        session.value = Session.Failed(EditorLoadFailure.ImageUnreadable)
    }

    // History

    fun onUndoClicked() = moveInHistory { it.undo() }

    fun onRedoClicked() = moveInHistory { it.redo() }

    /** A long press on Undo. */
    fun onHistoryClicked() = openSheet(EditorSheet.History)

    fun onHistoryStepClicked(index: Int) = moveInHistory { it.jumpTo(index) }

    // Toolbar

    /**
     * A tap on the picked tool puts it down and leaves [EditorTool.None]. Anything but Pointer drops the selected
     * layer, which only Pointer edits.
     */
    fun onToolSelected(tool: EditorTool) {
        val picked = if (tool == controls.value.tool) EditorTool.None else tool
        controls.update { it.copy(tool = picked) }
        if (picked != EditorTool.Pointer) selectLayer(null)
    }

    fun onRulerToggled() {
        controls.update { it.copy(ruler = it.ruler.copy(isOn = !it.ruler.isOn).leavingMatch()) }
    }

    /**
     * Opens frame 12 on the document's transform. The open sheet closes, and the selected layer, match angle and the
     * eyedropper end, since the crop has the canvas to itself.
     */
    fun onCropClicked() {
        if (!canEdit() || controls.value.crop != null) return
        leaveSheet()
        selectLayer(null)
        val document = openDraft()?.history?.document ?: return
        controls.update {
            it.copy(
                crop = CropState(CropEdit.from(document.imageSize, document.transform)),
                ruler = it.ruler.leavingMatch(),
                pickingColour = false,
                dialog = null,
            )
        }
    }

    fun onStyleClicked() = openSheet(EditorSheet.Style)

    fun onLayersClicked() = openSheet(EditorSheet.Layers)

    fun onTemplatesClicked() = openSheet(EditorSheet.Templates)

    fun onSheetDismissed() = leaveSheet()

    fun onSnapToLayersToggled() {
        val shown = (uiState.value as? EditorUiState.Ready)?.snapToLayers ?: return
        controls.update { it.copy(snapToLayers = !shown) }
    }

    // The loupe applies to every image, so Settings keep it at once. A failed write still turns it for this editor
    fun onLoupeToggled() {
        val loupe = !((uiState.value as? EditorUiState.Ready)?.loupe ?: return)
        controls.update { it.copy(loupe = loupe) }
        writeSettings { it.copy(loupe = loupe) }
    }

    // Brush, frame 4, in the Redaction style sheet. Settings get the brush when that sheet closes, or at once for a
    // change made outside it.

    /** Clamped to [Brush]'s limits. */
    fun onBrushSizeChanged(percent: Float) = editBrush { it.copy(sizePercent = Brush.coerceSize(percent)) }

    /** The `[` and `]` keys. */
    fun onBrushStepped(larger: Boolean) = editBrush { it.stepped(larger) }

    fun onBrushCapsSelected(caps: EndCaps) = editBrush { it.copy(caps = caps) }

    // Style, frames 3, 32 to 35. These change the open sheet's target: the new layer style, which Settings get when
    // the sheet closes, or one layer, where the whole sheet is one undo step.

    fun onStyleKindSelected(kind: StyleKind) = editStyle { style, memory -> if (style.kind == kind) style else memory.styleOf(kind) }

    /** Slider position from 0 to 1, see [moe.nikableh.censorka.domain.document.Strength]. Only blur and pixelate have one. */
    fun onStyleStrengthChanged(strength: Float) = editStyle { style, _ -> style.withStrength(strength) }

    /** A swatch in the colour row. [rgb] is opaque 0xRRGGBB. The row's own colours do not join the recent ones. */
    fun onStyleColourSelected(rgb: Int) = editStyle { _, _ -> RedactionStyle.Solid(rgb and RGB) }

    /** The width row of frame 35, in image pixels. Clamped to [strokeWidthScale]. */
    fun onLayerWidthChanged(width: Float) {
        val layerId = (controls.value.sheet as? EditorSheet.LayerStyle)?.layerId ?: return
        val session = styleSession(layerId) ?: return
        val layer = session.document.layer(layerId)?.takeUnless { it.locked } ?: return
        if (layer.shape !is LayerShape.Stroke || !width.isFinite()) return
        val changed = setStrokeWidth(layer, strokeWidthScale(session.document.imageSize).coerce(width)).value
        controls.update { it.copy(styleSession = session.edit { changed }) }
    }

    /** The plus in the colour row opens frame 33 on the target's colour. */
    fun onCustomColourClicked() {
        val (style, _) = editableStyle() ?: return
        val rgb = (style as? RedactionStyle.Solid)?.rgb ?: styleMemory().rgb
        controls.update { it.copy(dialog = customColourDialog(rgb)) }
    }

    /** Frame 34. The sheet stays open underneath and comes back on pick or cancel. */
    fun onEyedropperClicked() {
        if (editableStyle() == null) return
        controls.update { it.copy(pickingColour = true) }
    }

    /** The eyedropper lifted on a pixel. The colour goes to the sheet's target and to the recent colours. */
    fun onColourPicked(rgb: Int) {
        if (!controls.value.pickingColour) return
        controls.update { it.copy(pickingColour = false) }
        applyNewColour(rgb)
    }

    fun onColourPickCancelled() {
        controls.update { it.copy(pickingColour = false) }
    }

    // Drawing

    /**
     * A brush or ruler stroke ended, and becomes one layer and one history step. Points are in source image pixels.
     * [viewScale] is how many dp one image pixel spans on screen at the end of the gesture, and sets the snap distance.
     * The brush's size turns into image pixels by the image's shorter side. With the ruler on, the stroke is locked to it
     * through [rulerStroke], and its ends snap to other layers while snap to layers is on. The app may pass the raw
     * finger points or what [rulerStroke] gave its live bar, since both lock to the same two points.
     */
    fun onStrokeDrawn(
        points: List<Point>,
        viewScale: Float,
    ) {
        if (points.isEmpty() || points.any { !it.isFinite }) return
        val ready = uiState.value as? EditorUiState.Ready ?: return
        val ruler = controls.value.ruler
        if (controls.value.crop != null || ruler.matchingAngle) return
        val brush = controls.value.brush ?: ready.brush
        val style = controls.value.newLayerStyle ?: ready.newLayerStyle
        val drawn =
            if (ruler.isOn) {
                val document = ready.document
                val snap = controls.value.snapToLayers ?: ready.snapToLayers
                val targets = if (snap) snapTargets(document, exclude = null) else SnapTargets.None
                rulerStroke(points, ruler.angleDegrees, document.imageSize, document.transform, targets, snapDistance(viewScale)).points
            } else {
                points
            }
        if (drawn.isEmpty() || drawn.any { !it.isFinite }) return
        val shape = LayerShape.Stroke(drawn, brush.imageWidth(ready.document.imageSize), brush.caps, ruler = ruler.isOn)
        changeHistory { history ->
            val (document, layer) = history.document.addLayer(shape, style)
            history.record(HistoryLabel.AddStroke(layer.ref), document)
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
     * in the new layer style, as one step, and the new layer is selected, which picks the pointer. A primitive with
     * no area, like a drag that never moved, adds nothing. [moe.nikableh.censorka.domain.geometry.drawnPrimitive] and
     * [moe.nikableh.censorka.domain.geometry.snapCorner] build and snap it in the app.
     */
    fun onRegionDrawn(primitive: RegionPrimitive) {
        if (!canEdit() || !primitive.hasArea()) return
        if (controls.value.crop != null || controls.value.ruler.matchingAngle) return
        val style = currentNewLayerStyle() ?: return
        var added: LayerId? = null
        changeHistory { history ->
            val (document, layer) = history.document.addLayer(LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive))), style)
            added = layer.id
            history.record(HistoryLabel.AddRegion(layer.ref, primitive.selectionShape, primitive.square), document)
        }
        added?.let(::selectLayer)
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
     * pixels, and [viewScale] is dp per image pixel as for [onStrokeDrawn]. The ruler takes the angle of that line as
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
     * A tap on the image at [point] in source image pixels, with [viewScale] dp per image pixel. With Pointer it
     * selects the topmost visible layer within [HIT_SLOP_DP] of the finger, locked ones too, and a tap that hits
     * nothing clears the layer selection. A tap on the selected layer, when it is an unlocked polygon, switches
     * between its box handles and its corners. Other tools ignore taps.
     */
    fun onImageTapped(
        point: Point,
        viewScale: Float,
    ) {
        if (controls.value.tool != EditorTool.Pointer) return
        val document = tappableDocument(point) ?: return
        val hit = hitTest(document, point, hitSlop(viewScale))
        val selected = controls.value.selectedLayer
        if (hit != null && hit == selected && document.layer(hit)?.cornersEditable() == true) {
            controls.update { it.copy(cornerEdit = if (it.cornerEdit == null) CornerEdit() else null) }
        } else {
            selectLayer(hit)
        }
    }

    /** Selects a layer, for example from its row, which picks Pointer. Null clears the layer selection. */
    fun onLayerSelected(id: LayerId?) {
        if (id != null && openDraft()?.history?.document?.layer(id) == null) return
        selectLayer(id)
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
        val label = if (layer.shape.translationTo(shape) != null) HistoryLabel.Move(layer.ref) else HistoryLabel.Resize(layer.ref)
        changeHistory { it.record(label, it.document.updateLayer(id) { old -> old.copy(shape = shape) }) }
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
        val polygon = layer.shape.singlePolygon() ?: return
        val shape = polygonRegion(points)
        if (polygon.points == points || !shape.isKeepable()) return
        changeHistory { it.record(HistoryLabel.Reshape(layer.ref), it.document.updateLayer(id) { old -> old.copy(shape = shape) }) }
        markCorner(id, corner)
    }

    /** A tap on corner [index] of the selected polygon while its corners show marks it for Remove corner. */
    fun onCornerMarked(index: Int) {
        val id = controls.value.selectedLayer ?: return
        markCorner(id, index)
    }

    /**
     * Remove corner takes the marked corner off the selected polygon, as one Reshape step, and leaves no corner marked.
     * It refuses with no corner marked and at 3 corners, as [LayerSelection.removeCorner] says.
     */
    fun onCornerRemoveClicked() {
        val marked = controls.value.cornerEdit?.marked ?: return
        val layer = controls.value.selectedLayer?.let(::editableLayer) ?: return
        val polygon = layer.shape.singlePolygon() ?: return
        val rest = removeCorner(polygon.points, marked) ?: return
        changeHistory {
            it.record(HistoryLabel.Reshape(layer.ref), it.document.updateLayer(layer.id) { old -> old.copy(shape = polygonRegion(rest)) })
        }
        controls.update { it.copy(cornerEdit = it.cornerEdit?.copy(marked = null)) }
    }

    private fun markCorner(
        id: LayerId,
        index: Int,
    ) {
        val corners =
            openDraft()
                ?.history
                ?.document
                ?.layer(id)
                ?.shape
                ?.singlePolygon()
                ?.points ?: return
        if (index !in corners.indices) return
        controls.update { if (it.selectedLayer == id && it.cornerEdit != null) it.copy(cornerEdit = CornerEdit(marked = index)) else it }
    }

    /** Change style on a layer opens frame 35. A locked layer refuses, as its [LayerRow.changeStyle] says. */
    fun onLayerStyleClicked(id: LayerId) {
        if (controls.value.leaving) return
        val layer = openDraft()?.history?.document?.layer(id) ?: return
        if (layer.locked) return
        openSheet(EditorSheet.LayerStyle(id))
    }

    /** Opens or closes frame 19's panel for the selected layer. */
    fun onLayerAdjustClicked() {
        if (controls.value.selectedLayer == null) return
        controls.update { it.copy(adjustOpen = !it.adjustOpen) }
    }

    /**
     * An arrow of frame 19 moved the selected layer by [delta] pixels in the image as shown, after flips, turns and
     * straighten, so Left moves it left on screen while the view is not turned. 1 per tap, [LayerSelection.LONG_NUDGE]
     * on long press. Each nudge is one step. One that [continues] a held arrow key grows the key's step instead.
     */
    fun onLayerNudged(
        delta: Point,
        continues: Boolean = false,
    ) {
        val document = openDraft()?.history?.document ?: return
        val layer = controls.value.selectedLayer?.let(::editableLayer) ?: return
        if (!delta.isFinite) return
        val move = shownDeltaToSource(delta, document.imageSize, document.transform)
        val moved = nudge(layer, move.x, move.y)
        if (moved.reach is EditReach.None) return
        val label = HistoryLabel.Move(layer.ref)
        changeHistory {
            val next = it.document.updateLayer(layer.id) { old -> old.copy(shape = moved.value.shape) }
            val held = continues && it.steps[it.current].label == label
            (if (held) it.undo() else it).record(label, next)
        }
    }

    /** Grows the selected layer by [LayerSelection.growStep] image pixels, or as far as it safely goes. */
    fun onLayerGrowClicked() = growSelected(controls.value.growStep.toFloat())

    /** Shrinks the selected layer by [LayerSelection.growStep], stopping at the 1 pixel floor. */
    fun onLayerShrinkClicked() = growSelected(-controls.value.growStep.toFloat())

    /** The step between Shrink and Grow opens a dialog to type another. It changes the open image only. */
    fun onGrowStepClicked() {
        controls.update { it.copy(dialog = EditorDialog.GrowStep(it.growStep.toString(), Availability.Available)) }
    }

    /** The copy goes just above the layer. When the layer was selected on the image, the copy is selected instead. */
    fun onLayerDuplicateClicked(id: LayerId) {
        if (!canEdit()) return
        val source = openDraft()?.history?.document?.layer(id) ?: return
        var copy: LayerId? = null
        changeHistory { history ->
            val (document, layer) = history.document.duplicate(id) ?: return@changeHistory history
            copy = layer.id
            history.record(HistoryLabel.Duplicate(source.ref, layer.ref), document)
        }
        if (controls.value.selectedLayer == id) copy?.let(::selectLayer)
    }

    fun onLayerHiddenToggled(id: LayerId) =
        changeLayer(id) { layer -> HistoryLabel.SetHidden(layer.ref, !layer.hidden) to layer.copy(hidden = !layer.hidden) }

    fun onLayerLockedToggled(id: LayerId) =
        changeLayer(id) { layer -> HistoryLabel.SetLocked(layer.ref, !layer.locked) to layer.copy(locked = !layer.locked) }

    /** A locked layer refuses, as [LayerRow.delete] and [LayerSelection.delete] say. */
    fun onLayerDeleteClicked(id: LayerId) {
        val layer = editableLayer(id) ?: return
        changeHistory { it.record(HistoryLabel.DeleteLayers(listOf(layer.ref)), it.document.removeLayers(setOf(id))) }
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

    // Layers panel, frames 11, 20 and 40

    /**
     * Locate in a row's menu: selects the layer, which picks Pointer, closes the sheet so the canvas shows, and asks
     * the app through [EditorUiState.Ready.locateLayer] to move the view onto it.
     */
    fun onLayerLocateClicked(id: LayerId) {
        val current = controls.value
        if (current.leaving || current.crop != null) return
        if (openDraft()?.history?.document?.layer(id) == null) return
        leaveSheet()
        selectLayer(id)
        controls.update { it.copy(locateLayer = id) }
    }

    fun onLayerLocated() {
        controls.update { it.copy(locateLayer = null) }
    }

    /** Ticks or unticks a row's check box. Checked rows exist for Delete only. */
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

    /** Deletes every checked row as one step. Refused while any of them is locked, as [LayersPanelState.deleteChecked] says. */
    fun onCheckedLayersDeleteClicked() {
        if (!canEdit()) return
        val document = openDraft()?.history?.document ?: return
        val checked = document.layers.filter { it.id in controls.value.checked }
        if (checked.isEmpty() || checked.any { it.locked }) return
        val ids = checked.mapTo(mutableSetOf()) { it.id }
        changeHistory {
            it.record(
                HistoryLabel.DeleteLayers(
                    checked.asReversed().map { layer ->
                        layer.ref
                    },
                ),
                it.document.removeLayers(ids),
            )
        }
        controls.update { it.copy(checked = emptySet()) }
    }

    /**
     * Save as template in the layers panel opens frame 40 over it, with an empty name. Refused with no visible layer,
     * as [LayersPanelState.saveAsTemplate] says.
     */
    fun onSaveTemplateClicked() {
        if (!canEdit() || controls.value.crop != null) return
        val document = openDraft()?.history?.document ?: return
        val visible = document.layers.count { !it.hidden }
        if (visible == 0) return
        controls.update {
            it.copy(dialog = EditorDialog.SaveTemplate(document.imageSize, visible, "", unavailable(UnavailableReason.TemplateNameEmpty)))
        }
    }

    // Templates, frames 21 to 23 and 41

    /**
     * Apply on a picker row or the offer chip adds every layer of the template on top, marked for review, as one
     * step. The picker closes. A template saved from another size is refused, as its [TemplateRow.apply] says.
     */
    fun onTemplateApplyClicked(id: String) {
        if (!canEdit() || controls.value.crop != null) return
        val template = templateList.value.firstOrNull { it.id == id } ?: return
        val document = openDraft()?.history?.document ?: return
        val applied = template.applyTo(document) as? TemplateApplied.Applied ?: return
        if (controls.value.sheet == EditorSheet.Templates) leaveSheet()
        selectLayer(null)
        changeHistory { it.record(HistoryLabel.ApplyTemplate(template.name, applied.layers.size), applied.document) }
    }

    fun onTemplateOfferDismissed() = setTemplateOfferClosed(true)

    /**
     * Undo on frame 23's chip goes back to just below the latest template apply, so it takes all of that template's
     * layers away at once even after later edits, which stay reachable by redo. With the apply as the current step it
     * is the same as Undo.
     */
    fun onTemplateReviewUndoClicked() {
        if (controls.value.crop != null) return
        val history = openDraft()?.history ?: return
        if (history.document.layersInReview.isEmpty()) return
        val applied = history.latestApply() ?: return
        moveInHistory { it.jumpTo(applied - 1) }
    }

    /** Done on frame 23's chip clears the review mark on every layer that has it, as one step. */
    fun onTemplateReviewDoneClicked() {
        if (!canEdit() || controls.value.crop != null) return
        val inReview =
            openDraft()
                ?.history
                ?.document
                ?.layersInReview
                .orEmpty()
        if (inReview.isEmpty()) return
        val ids = inReview.mapTo(mutableSetOf()) { it.id }
        changeHistory { it.record(HistoryLabel.ReviewTemplateLayers(inReview.size), it.document.markReviewed(ids)) }
    }

    /** Rename in frame 41's row menu opens a name dialog on the template's name. */
    fun onTemplateRenameClicked(id: String) {
        if (controls.value.leaving) return
        val template = templateList.value.firstOrNull { it.id == id } ?: return
        controls.update {
            it.copy(dialog = EditorDialog.RenameTemplate(id, template.name, Availability.Available).withText(template.name))
        }
    }

    /**
     * Delete in frame 41's row menu asks nothing. It deletes at once and shows a transient message with Undo, which
     * [onUserMessageActionClicked] handles.
     */
    fun onTemplateDeleteClicked(id: String) {
        if (controls.value.leaving) return
        val list = templateList.value
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return
        val template = list[index]
        viewModelScope.launch {
            if (templates.delete(id)) {
                controls.update {
                    it.copy(
                        deletedTemplate = DeletedTemplate(template, index),
                        userMessage =
                            UserMessage(
                                MessageKey.TemplateDeleted,
                                listOf(template.name),
                                action = MessageAction.Undo,
                                subject = template.id,
                            ),
                    )
                }
            } else {
                showFailure(MessageKey.TemplateNotDeleted)
            }
        }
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

    /**
     * A crop frame drag ended. [rect] is in oriented image pixels, the frame of [CropState.rect]. It is kept inside the
     * image, cut to the aspect preset and fitted inside the straightened image, as [CropEdit.constrained] showed it.
     */
    fun onCropRectChanged(rect: Rect) = editCrop { it.withFrame(rect) }

    /** Back to the image as opened: no crop, straighten, turns or flips, and Free. Apply still records it. */
    fun onCropResetClicked() = editCrop { it.reset() }

    /** Records the session as one Crop step and closes it. Layers keep their source geometry and move with the image. */
    fun onCropApplyClicked() {
        val crop = controls.value.crop ?: return
        if (!canEdit()) return
        controls.update { it.copy(crop = null) }
        changeHistory { it.record(HistoryLabel.Crop, it.document.copy(transform = crop.transform)) }
    }

    fun onCropCancelled() {
        controls.update { it.copy(crop = null) }
    }

    // Dialogs and messages

    fun onDialogTextChanged(text: String) {
        controls.update { it.copy(dialog = it.dialog?.withText(text)) }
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

            is EditorDialog.GrowStep -> {
                if (!dialog.confirm.isAvailable) return
                val step = dialog.text.trim().toInt()
                controls.update { it.copy(dialog = null, growStep = step) }
            }

            is EditorDialog.RenameLayer -> {
                if (!dialog.confirm.isAvailable) return
                val name = dialog.text.trim().ifEmpty { null }
                controls.update { it.copy(dialog = null) }
                changeLayer(dialog.layerId) { layer -> HistoryLabel.Rename(layer.ref, name) to layer.copy(name = name) }
            }

            is EditorDialog.SaveTemplate -> {
                if (!dialog.confirm.isAvailable) return
                saveTemplate(dialog.text)
            }

            is EditorDialog.RenameTemplate -> {
                if (!dialog.confirm.isAvailable) return
                val name = dialog.text.trim()
                controls.update { it.copy(dialog = null) }
                viewModelScope.launch {
                    if (!templates.rename(dialog.templateId, name)) showFailure(MessageKey.TemplateNotRenamed)
                }
            }

            null -> {
                Unit
            }
        }
    }

    fun onDialogDismissed() {
        controls.update { it.copy(dialog = null) }
    }

    /** The message went away, by timing out, a dismiss or after its action. An Undo not taken by then is gone. */
    fun onUserMessageShown() {
        controls.update {
            if (it.userMessage != null) it.copy(userMessage = null, deletedTemplate = null) else it.copy(saveFailureShown = true)
        }
    }

    /** The action button on the current message. Undo on a deleted template puts it back where it was in the list. */
    fun onUserMessageActionClicked() {
        val current = controls.value
        if (current.userMessage?.action != MessageAction.Undo) return
        val deleted = current.deletedTemplate ?: return
        controls.update { it.copy(userMessage = null, deletedTemplate = null) }
        viewModelScope.launch {
            if (!templates.restore(deleted.template, deleted.index)) showFailure(MessageKey.TemplateNotRestored)
        }
    }

    private suspend fun load() {
        if (session.value != Session.NotLoaded) return
        val draft = autosaver.load()
        session.value =
            when {
                draft != null -> Session.Open(draft)
                drafts.status.first() == DraftStatus.Damaged -> Session.Failed(EditorLoadFailure.DraftDamaged)
                else -> Session.Failed(EditorLoadFailure.DraftNotFound)
            }
    }

    /** The draft in memory, which Export also changes, or the editor's last one once it is leaving the image. */
    private fun openDraft(): Draft? =
        (session.value as? Session.Open)?.let { open ->
            if (controls.value.leaving) open.draft else autosaver.draft.value ?: open.draft
        }

    private fun readyRuler(): RulerState? = (uiState.value as? EditorUiState.Ready)?.ruler

    private fun canEdit(): Boolean = !controls.value.leaving && openDraft() != null

    /** Taps on the image do nothing while crop is open or match angle waits for its points. */
    private fun tappableDocument(point: Point): Document? {
        val controls = controls.value
        if (!canEdit() || !point.isFinite || controls.crop != null || controls.ruler.matchingAngle) return null
        return openDraft()?.history?.document
    }

    private fun hitSlop(viewScale: Float): Float = if (viewScale.isFinite() && viewScale > 0f) HIT_SLOP_DP / viewScale else 0f

    /** Only Pointer edits layers, so selecting one picks it. */
    private fun selectLayer(id: LayerId?) {
        // Beside the image a Change style sheet stays open, and it must not go on changing the layer selected before
        val styled = (controls.value.sheet as? EditorSheet.LayerStyle)?.layerId
        if (id != null && styled != null && id != styled) leaveSheet()
        controls.update {
            when {
                id == null -> it.copy(selectedLayer = null, adjustOpen = false, cornerEdit = null)
                id == it.selectedLayer -> it.copy(tool = EditorTool.Pointer)
                else -> it.copy(tool = EditorTool.Pointer, selectedLayer = id, adjustOpen = false, cornerEdit = null)
            }
        }
    }

    /** Only an unlocked layer that is one polygon has corners to edit. */
    private fun Layer.cornersEditable(): Boolean = !locked && shape.singlePolygon() != null

    /** The layer when a lock does not stop it from changing shape or going away. */
    private fun editableLayer(id: LayerId): Layer? =
        if (canEdit()) {
            openDraft()
                ?.history
                ?.document
                ?.layer(id)
                ?.takeUnless { it.locked }
        } else {
            null
        }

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

    private fun growSelected(amount: Float) {
        val layer = controls.value.selectedLayer?.let(::editableLayer) ?: return
        val grown = growShrink(layer, amount)
        if (grown.reach is EditReach.None) return
        changeHistory {
            it.record(HistoryLabel.Resize(layer.ref), it.document.updateLayer(layer.id) { old -> old.copy(shape = grown.value.shape) })
        }
    }

    /** Records an open Change style sheet and a moving opacity slider first, so they land below the step [change] makes. */
    private fun changeHistory(change: (History) -> History) {
        if (controls.value.leaving) return
        commitOpenChanges()
        recordHistory(change)
    }

    private fun commitOpenChanges() {
        val session = controls.value.styleSession
        val drag = controls.value.opacityDrag
        if (session == null && drag == null) return
        controls.update { it.copy(styleSession = null, opacityDrag = null) }
        session?.let { recordHistory(it::commit) }
        if (drag != null) {
            recordHistory { history ->
                val layer = history.document.layer(drag.layerId) ?: return@recordHistory history
                val moved = layer.copy(previewOpacity = drag.opacity)
                history.record(HistoryLabel.PreviewOpacity(layer.ref, drag.opacity), history.document.updateLayer(layer.id) { moved })
            }
        }
    }

    private fun recordHistory(change: (History) -> History) {
        // A write submitted now could land after the delete and leave a draft.json with no source
        if (controls.value.leaving) return
        val draft = openDraft() ?: return
        val history = change(draft.history)
        if (history == draft.history) return
        // Undo back to the opened image still counts, since an export may have saved a later step
        val changed = history.document != draft.history.document
        // Applied to the latest draft, so a choice or flag Export wrote meanwhile stays
        val updated =
            autosaver.update { it.copy(history = history, hasUnexportedChanges = it.hasUnexportedChanges || changed) } ?: return
        session.value = Session.Open(updated)
        // A selected or checked layer that an undo or delete took away stays unselected when a redo brings it back
        controls.update {
            val selected = it.selectedLayer
            val checked = it.checked.filterTo(mutableSetOf()) { id -> history.document.layer(id) != null }
            val kept = if (checked.size == it.checked.size) it else it.copy(checked = checked)
            if (selected != null && history.document.layer(selected) == null) {
                kept.copy(selectedLayer = null, adjustOpen = false, cornerEdit = null)
            } else {
                kept
            }
        }
        // Once a write has succeeded, the next failure is news again
        if (!autosaver.lastWriteFailed.value) controls.update { it.copy(saveFailureShown = false) }
    }

    /** Undo, redo and history jumps, which wait while crop is open, as [HistoryState.undo] says then. */
    private fun moveInHistory(change: (History) -> History) {
        if (controls.value.crop != null) return
        changeHistory(change)
    }

    private fun editCrop(change: (CropEdit) -> CropEdit) {
        if (controls.value.leaving) return
        controls.update { state -> state.crop?.let { state.copy(crop = CropState(change(it.edit))) } ?: state }
    }

    /**
     * Writes a template of the visible layers. The dialog closes at once, and a failed write shows a sticky message.
     * The template is not offered back to this image, since it was made from it. A failed write opens the offer again
     * if this save closed it, since no template came from the image.
     */
    private fun saveTemplate(name: String) {
        val document = openDraft()?.history?.document ?: return
        val template = (document.toTemplate(name, ids.newId()) as? TemplateFromDocument.Created)?.template ?: return
        val closedHere = openDraft()?.templateOfferClosed == false
        controls.update { it.copy(dialog = null) }
        setTemplateOfferClosed(true)
        viewModelScope.launch {
            if (!templates.add(template)) {
                if (closedHere) setTemplateOfferClosed(false)
                showFailure(MessageKey.TemplateNotSaved)
            }
        }
    }

    /**
     * Kept in the draft, so the offer stays closed after a restore. It is not an edit, so history and the unexported
     * flag stay as they are.
     */
    private fun setTemplateOfferClosed(closed: Boolean) {
        if (controls.value.leaving) return
        val draft = openDraft() ?: return
        if (draft.templateOfferClosed == closed) return
        val updated = autosaver.update { it.copy(templateOfferClosed = closed) } ?: return
        session.value = Session.Open(updated)
    }

    private fun showFailure(key: MessageKey) {
        controls.update { it.copy(userMessage = UserMessage(key, kind = MessageKind.Sticky), deletedTemplate = null) }
    }

    private fun openSheet(sheet: EditorSheet) {
        if (controls.value.crop != null) return
        leaveSheet()
        val opened =
            when (sheet) {
                EditorSheet.Style -> {
                    currentNewLayerStyle()
                }

                is EditorSheet.LayerStyle -> {
                    openDraft()
                        ?.history
                        ?.document
                        ?.layer(sheet.layerId)
                        ?.style
                }

                else -> {
                    null
                }
            }
        val memory = opened?.let { styleMemory().remember(it) }
        controls.update { it.copy(sheet = sheet, styleMemory = memory ?: it.styleMemory) }
    }

    /**
     * Closes the open sheet. A Change style sheet records its one step. The new layer style, the colour and strengths
     * a style sheet keeps, and the brush go to Settings once here rather than on every slider move.
     */
    private fun leaveSheet() {
        val closing = controls.value
        commitOpenChanges()
        when (closing.sheet) {
            EditorSheet.Style, is EditorSheet.LayerStyle -> {
                val redactionStyle = closing.sheet == EditorSheet.Style
                val style = closing.newLayerStyle.takeIf { redactionStyle }
                val brush = closing.brush.takeIf { redactionStyle }
                val memory = closing.styleMemory
                if (style != null || brush != null || memory != null) {
                    writeSettings { settings ->
                        val remembered = memory?.writeTo(settings) ?: settings
                        remembered.copy(defaultStyle = style ?: remembered.defaultStyle, defaultBrush = brush ?: remembered.defaultBrush)
                    }
                }
            }

            else -> {
                Unit
            }
        }
        controls.update {
            it.copy(
                sheet = null,
                pickingColour = false,
                dialog = it.dialog.takeUnless { dialog -> dialog is EditorDialog.CustomColour },
            )
        }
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

    private fun currentNewLayerStyle(): RedactionStyle? =
        controls.value.newLayerStyle ?: (uiState.value as? EditorUiState.Ready)?.newLayerStyle

    private fun editBrush(change: (Brush) -> Brush) {
        val current = controls.value.brush ?: (uiState.value as? EditorUiState.Ready)?.brush ?: return
        val brush = change(current)
        controls.update { it.copy(brush = brush) }
        if (controls.value.sheet != EditorSheet.Style) writeSettings { it.copy(defaultBrush = brush) }
    }

    /** The open sheet's style, and the session it lives in for a layer. Null when nothing can change it now. */
    private fun editableStyle(): Pair<RedactionStyle, StyleSession?>? =
        when (val sheet = controls.value.sheet) {
            EditorSheet.Style -> {
                currentNewLayerStyle()?.let { it to null }
            }

            is EditorSheet.LayerStyle -> {
                val session = styleSession(sheet.layerId)
                session
                    ?.document
                    ?.layer(sheet.layerId)
                    ?.takeUnless { it.locked }
                    ?.let { it.style to session }
            }

            else -> {
                null
            }
        }

    private fun editStyle(change: (RedactionStyle, StyleMemory) -> RedactionStyle) {
        val (style, session) = editableStyle() ?: return
        val memory = styleMemory()
        val next = change(style, memory)
        if (next == style) return
        controls.update {
            if (session == null) {
                it.copy(newLayerStyle = next, styleMemory = memory.remember(next))
            } else {
                it.copy(styleSession = session.edit { layer -> layer.copy(style = next) }, styleMemory = memory.remember(next))
            }
        }
    }

    /** The session of the open Change style sheet, started on its first change. */
    private fun styleSession(layerId: LayerId): StyleSession? {
        if (controls.value.leaving) return null
        controls.value.styleSession
            ?.takeIf { it.layerId == layerId }
            ?.let { return it }
        val document = openDraft()?.history?.document ?: return null
        if (document.layer(layerId) == null) return null
        return StyleSession(document, layerId)
    }

    /** A custom or picked colour: the target turns solid in it, and it joins the recent colours. */
    private fun applyNewColour(rgb: Int) {
        if (editableStyle() == null) return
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
        templates: List<Template>,
        settings: Settings,
        writeFailed: Boolean,
    ): EditorUiState.Ready {
        val history = draft.history
        val document =
            (controls.styleSession?.document ?: history.document).let { shown ->
                controls.opacityDrag?.let { drag -> shown.updateLayer(drag.layerId) { it.copy(previewOpacity = drag.opacity) } } ?: shown
            }
        val layers = document.layers
        val newLayerStyle = controls.newLayerStyle ?: settings.defaultStyle
        val brush = controls.brush ?: settings.defaultBrush
        // A Change style sheet whose layer went away with an undo has nothing left to show
        val sheet = controls.sheet.takeUnless { it is EditorSheet.LayerStyle && document.layer(it.layerId) == null }
        val checked = controls.checked.filterTo(mutableSetOf()) { id -> layers.any { it.id == id } }
        val (fitting, other) = templates.partition { it.availabilityFor(document.imageSize).isAvailable }
        return EditorUiState.Ready(
            document = document,
            sourcePath = drafts.sourcePath,
            tool = controls.tool,
            newLayerStyle = newLayerStyle,
            brush = brush,
            ruler = controls.ruler.copy(snapStepDegrees = controls.snapStepDegrees ?: settings.snapStepDegrees),
            snapToLayers = controls.snapToLayers ?: settings.snapToLayers,
            selection = controls.selection(document),
            layersPanel =
                LayersPanelState(
                    rows = layers.asReversed().map { LayerRow(it, changeStyle = it.lockable(), delete = it.lockable()) },
                    checked = checked,
                    deleteChecked =
                        when {
                            checked.isEmpty() -> unavailable(UnavailableReason.NoLayersChecked)
                            layers.any { it.id in checked && it.locked } -> unavailable(UnavailableReason.LayerLocked)
                            else -> Availability.Available
                        },
                    saveAsTemplate =
                        if (layers.all { it.hidden }) unavailable(UnavailableReason.TemplateHasNoLayers) else Availability.Available,
                ),
            templates =
                TemplatesState(
                    fitting = fitting.map { it.toRow(document.imageSize) },
                    otherSizes = other.map { it.toRow(document.imageSize) },
                    offer =
                        fitting
                            .firstOrNull()
                            ?.takeIf { !draft.templateOfferClosed && history.steps.none { it.label is HistoryLabel.ApplyTemplate } }
                            ?.let { TemplateOffer(it.id, it.name) },
                    review = history.templateReview(),
                ),
            crop = controls.crop,
            pickingColour = controls.pickingColour && sheet != null,
            styleSheet = styleSheetState(sheet, document, newLayerStyle, brush),
            recentColours = controls.recentColours ?: settings.recentColours,
            history =
                history.toHistoryState().let {
                    when {
                        controls.crop != null -> {
                            it.copy(undo = unavailable(UnavailableReason.CropOpen), redo = unavailable(UnavailableReason.CropOpen))
                        }

                        // The sheet records first, and its step drops the steps redo could reach
                        controls.styleSession?.let { session -> session.document != session.start } == true -> {
                            it.copy(redo = unavailable(UnavailableReason.NothingToRedo))
                        }

                        else -> {
                            it
                        }
                    }
                },
            sheet = sheet,
            slidingLayer = controls.opacityDrag?.layerId ?: (sheet as? EditorSheet.LayerStyle)?.layerId,
            // A rename whose layer or template went away has nothing left to rename
            dialog =
                controls.dialog.takeUnless { dialog ->
                    (dialog is EditorDialog.RenameLayer && document.layer(dialog.layerId) == null) ||
                        (dialog is EditorDialog.RenameTemplate && templates.none { it.id == dialog.templateId })
                },
            userMessage =
                controls.userMessage
                    ?: UserMessage(
                        MessageKey.DraftNotSaved,
                        kind = MessageKind.Sticky,
                    ).takeIf { writeFailed && !controls.saveFailureShown },
            hasUnexportedChanges = draft.hasUnexportedChanges,
            openExport = controls.openExport,
            // An undo or delete before the app moved the view leaves nothing to move to
            locateLayer = controls.locateLayer?.takeIf { document.layer(it) != null },
            loupe = controls.loupe ?: settings.loupe,
            hapticTickOnSnap = settings.hapticTickOnSnap,
            closed = controls.closed,
        )
    }

    private fun styleSheetState(
        sheet: EditorSheet?,
        document: Document,
        newLayerStyle: RedactionStyle,
        brush: Brush,
    ): StyleSheetState? =
        when (sheet) {
            EditorSheet.Style -> {
                StyleSheetState(StyleTarget.NewLayers, newLayerStyle, brush = BrushControls(brush, document.imageSize))
            }

            is EditorSheet.LayerStyle -> {
                document.layer(sheet.layerId)?.let {
                    StyleSheetState(
                        target = StyleTarget.Layer(it.id, it.ref),
                        style = it.style,
                        strokeWidth =
                            (it.shape as? LayerShape.Stroke)?.let { stroke ->
                                StrokeWidth(stroke.width, strokeWidthScale(document.imageSize))
                            },
                        edit = it.lockable(),
                    )
                }
            }

            else -> {
                null
            }
        }

    private fun Controls.selection(document: Document): SelectionState {
        val layer = selectedLayer?.let(document::layer)
        val lockable = layer?.lockable() ?: Availability.Available
        val adjust = adjustOpen && layer != null

        // Grow and shrink run the outline offset, so they are worked out only while the panel shows them
        fun reach(amount: Float): Availability {
            if (layer == null || !adjust || layer.locked) return lockable
            return when (val reach = growShrink(layer, amount).reach) {
                is EditReach.None -> unavailable(reach.reason)
                else -> Availability.Available
            }
        }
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
                        grow = reach(growStep.toFloat()),
                        shrink = reach(-growStep.toFloat()),
                        growStep = growStep,
                        adjustOpen = adjust,
                        corners = corners != null,
                        markedCorner = marked,
                        removeCorner = remove,
                        layer = it,
                        box = it.shape.shownBounds(document.imageSize, document.transform),
                    )
                },
        )
    }

    /** The selected polygon's corners show, and [marked] is the one Remove corner takes. */
    private data class CornerEdit(
        val marked: Int? = null,
    )

    /** [index] is where it was in the whole saved list, so Undo puts it back in the same place. */
    private data class DeletedTemplate(
        val template: Template,
        val index: Int,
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
        val tool: EditorTool = EditorTool.Brush,
        /** Null follows Settings until the style sheet changes it. */
        val newLayerStyle: RedactionStyle? = null,
        /** Null follows Settings until the brush changes. */
        val brush: Brush? = null,
        /** Null follows Settings until a colour is added. */
        val recentColours: List<Int>? = null,
        /**
         * The colour and strengths a style sheet last had, so switching kinds keeps them, also after a sheet is closed.
         * Null follows Settings until a style sheet opens.
         */
        val styleMemory: StyleMemory? = null,
        /** Changes of the open Change style sheet since it opened or last recorded. */
        val styleSession: StyleSession? = null,
        /** A preview opacity slider being dragged, shown on the canvas and recorded on release. */
        val opacityDrag: OpacityDrag? = null,
        val ruler: RulerState = RulerState(),
        /** Null follows Settings until the snap step menu picks a step, which keeps it if the write fails. */
        val snapStepDegrees: Int? = null,
        /** Null follows Settings until the toggle is used. */
        val snapToLayers: Boolean? = null,
        /** Null follows Settings until the loupe button turns it, which keeps it if the write fails. */
        val loupe: Boolean? = null,
        val selectionShape: SelectionShape = SelectionShape.Rectangle,
        val squareForms: Set<SelectionShape> = emptySet(),
        val selectedLayer: LayerId? = null,
        val adjustOpen: Boolean = false,
        /** A second tap on the selected polygon shows its corners in place of the box handles. Null shows the box. */
        val cornerEdit: CornerEdit? = null,
        val growStep: Int = LayerSelection.DEFAULT_GROW_STEP,
        val checked: Set<LayerId> = emptySet(),
        val crop: CropState? = null,
        val pickingColour: Boolean = false,
        val sheet: EditorSheet? = null,
        val dialog: EditorDialog? = null,
        val userMessage: UserMessage? = null,
        /** The template the current message can undo the delete of. */
        val deletedTemplate: DeletedTemplate? = null,
        /** The current run of failed autosaves was reported and dismissed. */
        val saveFailureShown: Boolean = false,
        /** The close step is deleting the draft or waiting for its last write. History changes wait it out. */
        val closing: Boolean = false,
        val closed: Boolean = false,
        /**
         * The image was left, with its draft deleted or kept for the restore card. Unlike [closed], never reset, so a
         * leaving editor never shows or changes the draft that is there now.
         */
        val left: Boolean = false,
        val openExport: Boolean = false,
        val locateLayer: LayerId? = null,
    ) {
        val leaving: Boolean get() = closing || left
    }
}

private data class OpacityDrag(
    val layerId: LayerId,
    val opacity: Float,
)

private fun unavailable(reason: UnavailableReason): Availability = Availability.Unavailable(reason)

private fun RulerState.leavingMatch(): RulerState = copy(matchingAngle = false, matchAngleLift = Availability.Available)

/** The snap distance in image pixels at [viewScale] dp per image pixel. */
private fun snapDistance(viewScale: Float): Float = if (viewScale.isFinite() && viewScale > 0f) SNAP_DISTANCE_DP / viewScale else 0f

private const val RGB = 0xFFFFFF

/** A shape a layer can keep: finite points, a width of at least 1 pixel, or a valid region. */
private fun LayerShape.isKeepable(): Boolean =
    when (this) {
        is LayerShape.Stroke -> points.isNotEmpty() && points.all { it.isFinite } && width.isFinite() && width >= MIN_LAYER_SIZE
        is LayerShape.Region -> parts.isValidRegion()
    }

private fun Layer.lockable(): Availability = if (locked) unavailable(UnavailableReason.LayerLocked) else Availability.Available

private fun Template.toRow(size: ImageSize): TemplateRow =
    TemplateRow(id = id, name = name, imageSize = imageSize, layers = layers, apply = availabilityFor(size))

/** The chip of frame 23, named after the latest template applied at or below the current step. */
private fun History.templateReview(): TemplateReview? {
    val count = document.layersInReview.size
    if (count == 0) return null
    val label = latestApply()?.let { steps[it].label } as? HistoryLabel.ApplyTemplate
    return label?.let { TemplateReview(it.templateName, count) }
}

/** The index of the latest template apply at or below the current step. */
private fun History.latestApply(): Int? = (current downTo 1).firstOrNull { steps[it].label is HistoryLabel.ApplyTemplate }

private val HEX_COLOUR = Regex("[0-9A-Fa-f]{6}")

/** Checks the text the way Confirm will read it, so the dialog can say why Confirm is unavailable. */
internal fun EditorDialog.withText(text: String): EditorDialog =
    when (this) {
        is EditorDialog.RulerAngle -> {
            copy(text = text, confirm = availableIf(text.trim().toIntOrNull() in 0..359, UnavailableReason.RulerAngleInvalid))
        }

        is EditorDialog.GrowStep -> {
            copy(
                text = text,
                confirm = availableIf(text.trim().toIntOrNull() in LayerSelection.GROW_STEPS, UnavailableReason.GrowStepInvalid),
            )
        }

        is EditorDialog.RenameLayer -> {
            copy(text = text, confirm = availableIf(text.trim().length <= Layer.MAX_NAME_LENGTH, UnavailableReason.LayerNameTooLong))
        }

        is EditorDialog.SaveTemplate -> {
            copy(text = text, confirm = templateNameAvailability(text))
        }

        is EditorDialog.RenameTemplate -> {
            copy(text = text, confirm = templateNameAvailability(text))
        }

        is EditorDialog.CustomColour -> {
            copy(text = text, confirm = availableIf(HEX_COLOUR.matches(text.trim().removePrefix("#")), UnavailableReason.ColourHexInvalid))
        }
    }

/** Names are trimmed, must not be empty and keep to [Template.MAX_NAME_LENGTH]. */
private fun templateNameAvailability(text: String): Availability {
    val name = text.trim()
    return when {
        name.isEmpty() -> unavailable(UnavailableReason.TemplateNameEmpty)
        name.length > Template.MAX_NAME_LENGTH -> unavailable(UnavailableReason.TemplateNameTooLong)
        else -> Availability.Available
    }
}

private fun availableIf(
    ok: Boolean,
    reason: UnavailableReason,
): Availability = if (ok) Availability.Available else Availability.Unavailable(reason)
