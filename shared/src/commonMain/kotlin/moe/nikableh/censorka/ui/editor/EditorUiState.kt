package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.ui.message.UserMessage

/**
 * The editor screen. It always loads from the autosaved draft, so opening an image and restoring after a kill are
 * the same path. The view (pan, zoom, view rotation), where the loupe sits, compare, the ruler position and any gesture
 * in progress are Compose state in the app and are not here. Only a request to move the view, [Ready.locateLayer], is.
 */
sealed interface EditorUiState {
    data object Loading : EditorUiState

    data class Failed(
        val reason: EditorLoadFailure,
    ) : EditorUiState

    data class Ready(
        /**
         * Everything the canvas draws: image size, transform and layers, bottom first. While a Change style sheet has
         * changes, this already shows them, and history records them when the sheet closes.
         */
        val document: Document,
        /**
         * The draft's copy of the source image. The app decodes it with the orientation applied, downsampled for the
         * preview, and hands the pixels to the redaction renderer. Reading it again after a restore needs no URI grant.
         */
        val sourcePath: String,
        val tool: EditorTool = EditorTool.Brush,
        /** The style new strokes and regions get, shown on the square button beside the toolbar. Starts from Settings. */
        val newLayerStyle: RedactionStyle = RedactionStyle.Solid(),
        /** The brush for new strokes. Starts from Settings. */
        val brush: Brush = Brush(),
        val ruler: RulerState = RulerState(),
        /** The Layers toggle in the Snap pair. Starts from Settings and changes only the open image. */
        val snapToLayers: Boolean = true,
        val selection: SelectionState = SelectionState(),
        val layersPanel: LayersPanelState,
        val templates: TemplatesState = TemplatesState(),
        /** Non-null while crop and straighten is open. The toolbar gives way to frame 12's controls. */
        val crop: CropState? = null,
        /** The eyedropper of frame 34 is aiming. The sheet it came from stays in [sheet] and returns on pick. */
        val pickingColour: Boolean = false,
        /** Set while [sheet] is [EditorSheet.Style] or [EditorSheet.LayerStyle]. */
        val styleSheet: StyleSheetState? = null,
        /**
         * The recent swatches after [moe.nikableh.censorka.domain.document.PaletteColour]'s fixed ones in every colour
         * row, newest first. From Settings.
         */
        val recentColours: List<Int> = emptyList(),
        val history: HistoryState,
        val sheet: EditorSheet? = null,
        /**
         * The layer whose sliders change [document] on every move: the open Change style sheet's, or the one whose
         * preview opacity slider is held. A preview render can land while only this layer changes.
         */
        val slidingLayer: LayerId? = null,
        /** A dialog can sit over a sheet, as frames 33, 39 and 40 draw. */
        val dialog: EditorDialog? = null,
        val userMessage: UserMessage? = null,
        /** Back keeps the draft for the restore card only while this is set. */
        val hasUnexportedChanges: Boolean = false,
        /** From Settings, until the loupe button in the brush row turns it. */
        val loupe: Boolean = true,
        /** From Settings. */
        val hapticTickOnSnap: Boolean = true,
        /** The image was left, its draft kept or deleted. The app leaves the editor and calls [EditorViewModel.onClosedHandled]. */
        val closed: Boolean = false,
        /** Export was clicked. The app opens frame 13 and calls [EditorViewModel.onExportOpened]. */
        val openExport: Boolean = false,
        /** Locate was picked on this layer. The app moves the view onto it and calls [EditorViewModel.onLayerLocated]. */
        val locateLayer: LayerId? = null,
    ) : EditorUiState {
        /** The badge on the layers button counts every layer, hidden ones included. */
        val layerCount: Int get() = document.layers.size
    }
}

enum class EditorLoadFailure {
    /** No draft folder, for example after it was discarded from another task. */
    DraftNotFound,
    DraftDamaged,

    /** The draft's copy of the source does not decode. */
    ImageUnreadable,
}

/** Bottom sheets. One at a time. */
sealed interface EditorSheet {
    /** Frames 3, 4 and 32, the Redaction style sheet: the style for new layers and the brush. */
    data object Style : EditorSheet

    /** Frame 31, opened by a long press on Undo. */
    data object History : EditorSheet

    /** Frame 11. */
    data object Layers : EditorSheet

    /** Frame 21. */
    data object Templates : EditorSheet

    /** Frame 35, Change style on one layer. Every change shows at once and the whole sheet is one undo step. */
    data class LayerStyle(
        val layerId: LayerId,
    ) : EditorSheet
}

/**
 * Dialogs. The ones with a text field hold the text the app reports through [EditorViewModel.onDialogTextChanged],
 * so the ViewModel can say why [TextDialog.confirm] is unavailable.
 */
sealed interface EditorDialog {
    sealed interface TextDialog : EditorDialog {
        val text: String
        val confirm: Availability
    }

    /** Frame 37. */
    data class RulerAngle(
        override val text: String,
        override val confirm: Availability,
    ) : TextDialog

    /** Opened from the step between Shrink and Grow in frame 19's adjust panel. */
    data class GrowStep(
        override val text: String,
        override val confirm: Availability,
    ) : TextDialog

    /** Frame 39. An empty name puts the default name back. A name past [moe.nikableh.censorka.domain.document.Layer.MAX_NAME_LENGTH] is refused. */
    data class RenameLayer(
        val layerId: LayerId,
        val layer: LayerRef,
        override val text: String,
        override val confirm: Availability = Availability.Available,
    ) : TextDialog

    /** Frame 40. [layerCount] counts the visible layers that will be saved. */
    data class SaveTemplate(
        val imageSize: ImageSize,
        val layerCount: Int,
        override val text: String,
        override val confirm: Availability,
    ) : TextDialog

    /** Rename from the template row menu, frame 41. */
    data class RenameTemplate(
        val templateId: String,
        override val text: String,
        override val confirm: Availability,
    ) : TextDialog

    /**
     * Frame 33. [currentRgb] is the left half of the preview. [text] is the hex field without the hash. The square
     * and the hue slider report through it too. Confirm applies the colour to the sheet's target and adds it to the
     * recent colours.
     */
    data class CustomColour(
        val currentRgb: Int,
        override val text: String,
        override val confirm: Availability,
    ) : TextDialog
}
