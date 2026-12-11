package moe.nikableh.censorka.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.data.template.TemplateRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.geometry.EditReach
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.growShrink
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.domain.template.availabilityFor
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
    templates: TemplateRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val session = MutableStateFlow<Session>(Session.NotLoaded)
    private val controls = MutableStateFlow(Controls())

    val uiState: StateFlow<EditorUiState> =
        combine(
            session.onStart { load() },
            controls,
            templates.templates,
            settings.settings,
            autosaver.lastWriteFailed,
        ) { session, controls, templates, settings, writeFailed ->
            when (session) {
                Session.NotLoaded -> EditorUiState.Loading
                is Session.Failed -> EditorUiState.Failed(session.reason)
                is Session.Open -> readyState(session.draft, controls, templates, settings, writeFailed)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUiState.Loading)

    // Closing and leaving

    /** The back arrow and system back. */
    fun onCloseClicked() {
        if (controls.value.closing) return
        val draft = openDraft() ?: return
        if (draft.hasUnexportedChanges) {
            controls.update { it.copy(dialog = EditorDialog.CloseConfirm(draft.history.document.layers.size)) }
        } else {
            close()
        }
    }

    /** Discard in frame 36. */
    fun onCloseConfirmed() {
        controls.update { it.copy(dialog = null) }
        close()
    }

    fun onClosedHandled() {
        controls.update { it.copy(closed = false) }
    }

    /** The app could not decode the draft's copy of the source for the preview. */
    fun onImageUnreadable() {
        session.value = Session.Failed(EditorLoadFailure.ImageUnreadable)
    }

    // History

    fun onUndoClicked() = changeHistory { it.undo() }

    fun onRedoClicked() = changeHistory { it.redo() }

    /** A long press on Undo. */
    fun onHistoryClicked() = openSheet(EditorSheet.History)

    fun onHistoryStepClicked(index: Int) = changeHistory { it.jumpTo(index) }

    // Toolbar

    fun onToolSelected(tool: EditorTool) {
        controls.update { it.copy(tool = tool) }
    }

    fun onRulerToggled() {
        controls.update { it.copy(ruler = it.ruler.copy(isOn = !it.ruler.isOn, matchingAngle = false)) }
    }

    fun onCropClicked() {}

    fun onStyleClicked() = openSheet(EditorSheet.Style)

    fun onBrushOptionsClicked() = openSheet(EditorSheet.Brush)

    fun onLayersClicked() = openSheet(EditorSheet.Layers)

    fun onTemplatesClicked() = openSheet(EditorSheet.Templates)

    fun onSheetDismissed() {
        controls.update { it.copy(sheet = null, pickingColour = false) }
    }

    fun onSnapToLayersToggled() {
        val shown = (uiState.value as? EditorUiState.Ready)?.snapToLayers ?: return
        controls.update { it.copy(snapToLayers = !shown) }
    }

    // Brush, frame 4

    /** [width] in image pixels. */
    fun onBrushWidthChanged(width: Float) {}

    fun onBrushTipSelected(tip: TipShape) {}

    fun onBrushCapsSelected(caps: EndCaps) {}

    fun onBrushFixedSizeToggled() {}

    // Style, frames 3, 32 to 35. These change the new layer style, or the layer while its style sheet is open.

    fun onStyleKindSelected(kind: StyleKind) {}

    /** Slider position from 0 to 1, see [moe.nikableh.censorka.domain.document.Strength]. */
    fun onStyleStrengthChanged(strength: Float) {}

    /** [rgb] is opaque 0xRRGGBB. */
    fun onStyleColourSelected(rgb: Int) {}

    /** The width row of frame 35, in image pixels. */
    fun onLayerWidthChanged(width: Float) {}

    fun onCustomColourClicked() {}

    fun onEyedropperClicked() {}

    /** The eyedropper lifted on a pixel. */
    fun onColourPicked(rgb: Int) {}

    fun onColourPickCancelled() {}

    // Drawing

    /** A brush or ruler stroke ended. Points are in source image pixels, already locked to the ruler if it was on. */
    fun onStrokeDrawn(points: List<Point>) {}

    fun onSelectionShapeSelected(shape: SelectionShape) {}

    fun onSelectionCombineSelected(combine: SelectionCombine) {}

    /** A selection drag ended. The primitive joins the live selection as [SelectionState.combine] says. */
    fun onSelectionDrawn(primitive: RegionPrimitive) {}

    /** A handle drag on the live selection ended. */
    fun onSelectionChanged(parts: List<RegionPart>) {}

    fun onSelectionFillClicked() {}

    fun onSelectionCleared() {}

    // Ruler, frames 5 to 7, 37, 38 and 45

    /** A twist or a handle drag on the ruler ended, at an angle already snapped by the app if snap was on. */
    fun onRulerRotated(degrees: Float) {}

    fun onRulerAngleClicked() {
        controls.update {
            it.copy(
                dialog = EditorDialog.RulerAngle((it.ruler.angleDegrees.roundToInt() % 180).toString(), Availability.Available),
            )
        }
    }

    /** Null is Off in the snap step menu. A step writes Settings. */
    fun onSnapStepSelected(degrees: Int?) {}

    fun onMatchAngleClicked() {}

    /** Both points are in the frame the ruler angle is measured in. */
    fun onMatchAngleFinished(
        from: Point,
        to: Point,
    ) {}

    fun onMatchAngleCancelled() {}

    // Layers on the image, frames 10 and 19

    /** Null clears the selection. */
    fun onLayerSelected(id: LayerId?) {}

    /** A move or resize gesture ended with [shape] in source image pixels. */
    fun onLayerChanged(
        id: LayerId,
        shape: LayerShape,
    ) {}

    fun onLayerStyleClicked(id: LayerId) {}

    fun onLayerAdjustClicked() {}

    /** [delta] in image pixels. */
    fun onLayerNudged(delta: Point) {}

    fun onLayerGrowClicked() {}

    fun onLayerShrinkClicked() {}

    fun onLayerDuplicateClicked(id: LayerId) {}

    fun onLayerHiddenToggled(id: LayerId) {}

    fun onLayerLockedToggled(id: LayerId) {}

    fun onLayerDeleteClicked(id: LayerId) {}

    /** A preview opacity slider was released. */
    fun onLayerOpacityChanged(
        id: LayerId,
        opacity: Float,
    ) {}

    fun onLayerRenameClicked(id: LayerId) {}

    // Layers panel, frames 11, 20 and 40

    fun onLayerChecked(id: LayerId) {}

    /** A drag reorder ended. [index] is the new place in the bottom-first list. */
    fun onLayerReordered(
        id: LayerId,
        index: Int,
    ) {}

    fun onCheckedLayersDeleteClicked() {}

    fun onSaveTemplateClicked() {}

    // Templates, frames 21 to 23 and 41

    fun onTemplateApplyClicked(id: String) {}

    fun onTemplateOfferDismissed() {
        controls.update { it.copy(offerDismissed = true) }
    }

    fun onTemplateReviewDoneClicked() {}

    fun onTemplateRenameClicked(id: String) {}

    fun onTemplateDeleteClicked(id: String) {}

    // Crop, frame 12

    fun onCropTurnLeftClicked() {}

    fun onCropTurnRightClicked() {}

    fun onCropFlipHorizontalClicked() {}

    fun onCropFlipVerticalClicked() {}

    fun onCropStraightenChanged(degrees: Float) {}

    fun onCropAspectSelected(aspect: AspectPreset) {}

    /** A crop handle drag ended. [rect] is in oriented image pixels. */
    fun onCropRectChanged(rect: Rect) {}

    fun onCropResetClicked() {}

    fun onCropApplyClicked() {}

    fun onCropCancelled() {}

    // Dialogs and messages

    fun onDialogTextChanged(text: String) {
        controls.update { it.copy(dialog = it.dialog?.withText(text)) }
    }

    fun onDialogConfirmed() {}

    fun onDialogDismissed() {
        controls.update { it.copy(dialog = null) }
    }

    fun onUserMessageShown() {
        controls.update {
            if (it.userMessage != null) it.copy(userMessage = null) else it.copy(saveFailureShown = true)
        }
    }

    private suspend fun load() {
        if (session.value != Session.NotLoaded) return
        val draft = drafts.load()
        session.value =
            when {
                draft != null -> Session.Open(draft)
                drafts.status.first() == DraftStatus.Damaged -> Session.Failed(EditorLoadFailure.DraftDamaged)
                else -> Session.Failed(EditorLoadFailure.DraftNotFound)
            }
    }

    private fun openDraft(): Draft? = (session.value as? Session.Open)?.draft

    private fun changeHistory(change: (History) -> History) {
        // A write submitted now could land after the delete and leave a draft.json with no source
        if (controls.value.closing) return
        val draft = openDraft() ?: return
        val history = change(draft.history)
        if (history == draft.history) return
        // Undo back to the opened image still counts, since an export may have saved a later step
        val updated = draft.copy(history = history, hasUnexportedChanges = true)
        session.value = Session.Open(updated)
        // Once a write has succeeded, the next failure is news again
        if (!autosaver.lastWriteFailed.value) controls.update { it.copy(saveFailureShown = false) }
        autosaver.submit(updated)
    }

    private fun openSheet(sheet: EditorSheet) {
        controls.update { it.copy(sheet = sheet) }
    }

    private fun close() {
        if (controls.value.closing) return
        controls.update { it.copy(closing = true) }
        viewModelScope.launch {
            // A write still in flight would bring the draft back after the delete
            autosaver.flush()
            if (drafts.discard()) {
                controls.update { it.copy(closing = false, closed = true) }
            } else {
                controls.update {
                    it.copy(closing = false, userMessage = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky))
                }
            }
        }
    }

    private fun readyState(
        draft: Draft,
        controls: Controls,
        templates: List<Template>,
        settings: Settings,
        writeFailed: Boolean,
    ): EditorUiState.Ready {
        val history = draft.history
        val document = history.document
        val layers = document.layers
        val checked = controls.checked.filterTo(mutableSetOf()) { id -> layers.any { it.id == id } }
        val (fitting, other) = templates.partition { it.availabilityFor(document.imageSize).isAvailable }
        return EditorUiState.Ready(
            document = document,
            sourcePath = drafts.sourcePath,
            tool = controls.tool,
            newLayerStyle = controls.newLayerStyle,
            brush = controls.brush,
            ruler = controls.ruler.copy(snapStepDegrees = settings.snapStepDegrees),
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
                            ?.takeIf { !controls.offerDismissed && history.steps.none { it.label is HistoryLabel.ApplyTemplate } }
                            ?.let { TemplateOffer(it.id, it.name) },
                    review = history.templateReview(),
                ),
            crop = controls.crop,
            pickingColour = controls.pickingColour,
            history = history.toHistoryState(),
            sheet = controls.sheet,
            dialog = controls.dialog,
            userMessage =
                controls.userMessage
                    ?: UserMessage(
                        MessageKey.DraftNotSaved,
                        kind = MessageKind.Sticky,
                    ).takeIf { writeFailed && !controls.saveFailureShown },
            hasUnexportedChanges = draft.hasUnexportedChanges,
            loupe = settings.loupe,
            hapticTickOnSnap = settings.hapticTickOnSnap,
            closed = controls.closed,
        )
    }

    private fun Controls.selection(document: Document): SelectionState {
        val layer = selectedLayer?.let(document::layer)
        val lockable = layer?.lockable() ?: Availability.Available

        // Grow and shrink run the outline offset, so they are worked out only while the panel shows them
        fun reach(amount: Float): Availability {
            if (layer == null || !adjustOpen || layer.locked) return lockable
            return when (val reach = growShrink(layer, amount).reach) {
                is EditReach.None -> unavailable(reach.reason)
                else -> Availability.Available
            }
        }
        return SelectionState(
            shape = selectionShape,
            combine = combine,
            parts = parts,
            fill = if (parts.isEmpty()) unavailable(UnavailableReason.NoSelection) else Availability.Available,
            layer =
                layer?.let {
                    LayerSelection(
                        id = it.id,
                        edit = lockable,
                        delete = lockable,
                        grow = reach(LayerSelection.GROW_STEP),
                        shrink = reach(-LayerSelection.GROW_STEP),
                        adjustOpen = adjustOpen,
                    )
                },
        )
    }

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
        val newLayerStyle: RedactionStyle = RedactionStyle.Solid(),
        val brush: BrushState = BrushState(),
        val ruler: RulerState = RulerState(),
        /** Null follows Settings until the toggle is used. */
        val snapToLayers: Boolean? = null,
        val selectionShape: SelectionShape = SelectionShape.Rectangle,
        val combine: SelectionCombine = SelectionCombine.New,
        val parts: List<RegionPart> = emptyList(),
        val selectedLayer: LayerId? = null,
        val adjustOpen: Boolean = false,
        val checked: Set<LayerId> = emptySet(),
        val crop: CropState? = null,
        val pickingColour: Boolean = false,
        val sheet: EditorSheet? = null,
        val dialog: EditorDialog? = null,
        val userMessage: UserMessage? = null,
        val offerDismissed: Boolean = false,
        /** The current run of failed autosaves was reported and dismissed. */
        val saveFailureShown: Boolean = false,
        /** The close step is deleting the draft. History changes wait it out, since the image is going away. */
        val closing: Boolean = false,
        val closed: Boolean = false,
    )
}

private fun unavailable(reason: UnavailableReason): Availability = Availability.Unavailable(reason)

private fun Layer.lockable(): Availability = if (locked) unavailable(UnavailableReason.LayerLocked) else Availability.Available

private fun Template.toRow(size: ImageSize): TemplateRow =
    TemplateRow(id = id, name = name, imageSize = imageSize, layerCount = layers.size, apply = availabilityFor(size))

/** The chip of frame 23, named after the latest template applied at or below the current step. */
private fun History.templateReview(): TemplateReview? {
    val count = document.layersInReview.size
    if (count == 0) return null
    val label = steps.subList(0, current + 1).lastOrNull { it.label is HistoryLabel.ApplyTemplate }?.label as? HistoryLabel.ApplyTemplate
    return label?.let { TemplateReview(it.templateName, count) }
}

private val HEX_COLOUR = Regex("[0-9A-Fa-f]{6}")

/** Checks the text the way Confirm will read it, so the dialog can say why Confirm is unavailable. */
private fun EditorDialog.withText(text: String): EditorDialog =
    when (this) {
        is EditorDialog.CloseConfirm -> {
            this
        }

        is EditorDialog.RulerAngle -> {
            copy(text = text, confirm = availableIf(text.trim().toIntOrNull() in 0..179, UnavailableReason.RulerAngleInvalid))
        }

        is EditorDialog.RenameLayer -> {
            copy(text = text)
        }

        is EditorDialog.SaveTemplate -> {
            copy(text = text, confirm = availableIf(text.isNotBlank(), UnavailableReason.TemplateNameEmpty))
        }

        is EditorDialog.RenameTemplate -> {
            copy(text = text, confirm = availableIf(text.isNotBlank(), UnavailableReason.TemplateNameEmpty))
        }

        is EditorDialog.CustomColour -> {
            copy(text = text, confirm = availableIf(HEX_COLOUR.matches(text.trim().removePrefix("#")), UnavailableReason.ColourHexInvalid))
        }
    }

private fun availableIf(
    ok: Boolean,
    reason: UnavailableReason,
): Availability = if (ok) Availability.Available else Availability.Unavailable(reason)
