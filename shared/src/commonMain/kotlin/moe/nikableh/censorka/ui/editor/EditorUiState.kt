package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.CurrentLayer
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.CropSide
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.fits
import moe.nikableh.censorka.domain.geometry.largest
import moe.nikableh.censorka.domain.geometry.ratioOf
import moe.nikableh.censorka.domain.geometry.side
import moe.nikableh.censorka.domain.geometry.sizeOfRatio
import moe.nikableh.censorka.domain.history.HistoryMove
import moe.nikableh.censorka.ui.message.UserMessage

/**
 * The editor screen. It always loads from the autosaved draft, so opening an image and restoring after a kill are
 * the same path. The view (pan, zoom, view rotation), where the magnifier sits, compare, the ruler position and any gesture
 * in progress are Compose state in the app and are not here. Only a request to move the view, [Ready.locateLayer], is.
 */
sealed interface EditorUiState {
    data object Loading : EditorUiState

    data class Failed(
        val reason: EditorLoadFailure,
    ) : EditorUiState

    data class Ready(
        /**
         * Everything the canvas draws: image size, transform and layers, bottom first. While a preview opacity slider is
         * held or a Change style sheet is open, this already shows it, and history records it on release or close.
         */
        val document: Document,
        /**
         * The draft's copy of the source image. The app decodes it with the orientation applied, downsampled for the
         * preview, and hands the pixels to the redaction renderer. Reading it again after a restore needs no URI grant.
         */
        val sourcePath: String,
        val tool: EditorTool = EditorTool.Brush,
        /** The brush is switched to the eraser, with a size of its own and the same caps. Only with [EditorTool.Brush]. */
        val erasing: Boolean = false,
        /** The style new strokes and regions get, shown on the style button of the brush and shape rows. Starts from Settings. */
        val newLayerStyle: RedactionStyle = RedactionStyle.Solid(),
        /** The brush as it now draws, or erases while [erasing]. Starts from Settings. */
        val brush: Brush = Brush(),
        val ruler: RulerState = RulerState(),
        /** The Layers toggle in the Snap pair. Starts from Settings and changes only the open image. */
        val snapToLayers: Boolean = true,
        /** The layer the editor works on, which says where a new stroke or area goes. */
        val current: CurrentLayer = CurrentLayer.Pending(),
        /** Whether the brush draws, or the eraser erases, with the current layer picked. The canvas does not draw a stroke that is refused. */
        val draw: Availability = Availability.Available,
        /** New layer, which makes a new empty layer above the current one. */
        val newLayer: Availability = Availability.Unavailable(UnavailableReason.LayerStillEmpty),
        val addImage: AddImageState = AddImageState(),
        val selection: SelectionState = SelectionState(),
        /** Non-null while the keyboard types into a text. Nothing is selected meanwhile. */
        val typing: TypingState? = null,
        /** Set while [sheet] is [EditorSheet.Text]. */
        val textSheet: TextSheetState? = null,
        /** Goes up when a font came or went, so the app draws the texts again. */
        val fontsRevision: Int = 0,
        val layersPanel: LayersPanelState,
        /** Non-null while crop and straighten is open. The toolbar gives way to frame 12's controls. */
        val crop: CropState? = null,
        /** The canvas waits for a tap that picks for the style sheet. The sheet stays in [sheet] and returns on pick. */
        val pick: StylePick? = null,
        /** Set while [sheet] is [EditorSheet.Style] or [EditorSheet.LayerStyle]. */
        val styleSheet: StyleSheetState? = null,
        /** The blur and pixelate hint in the style sheet. From Settings, until "Got it" hides it for good. */
        val showStyleHint: Boolean = true,
        /**
         * The recent swatches after [moe.nikableh.censorka.domain.document.PaletteColour]'s fixed ones in every colour
         * row, newest first. From Settings.
         */
        val recentColours: List<Int> = emptyList(),
        val history: HistoryState,
        val sheet: EditorSheet? = null,
        /**
         * The layer whose preview opacity slider is held or whose style is changing, which changes [document] on every move. A preview render can
         * land while only this layer changes.
         */
        val slidingLayer: LayerId? = null,
        /** A dialog can sit over a sheet, as frames 33 and 39 draw. */
        val dialog: EditorDialog? = null,
        /** An undo or redo to name in a toast. The app shows it and calls [EditorViewModel.onHistoryMoveShown]. */
        val historyMove: HistoryMove? = null,
        val userMessage: UserMessage? = null,
        /** Back keeps the draft for the restore card only while this is set. */
        val hasUnexportedChanges: Boolean = false,
        /** From Settings, until the brush or eraser sheet's switch turns it. */
        val magnifier: Boolean = true,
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

/** The two ways to add an image as a layer, in the New layer menu. */
data class AddImageState(
    val open: Availability = Availability.Available,
    val paste: Availability = Availability.Unavailable(UnavailableReason.ClipboardHasNoImage),
    /** The app gets the image this way, hands it to [EditorViewModel.onImageChosen] and calls [EditorViewModel.onImageRequestHandled]. */
    val request: ImageRequest? = null,
)

enum class ImageRequest {
    /** Open the photo picker. */
    Pick,

    /** Read the clipboard. */
    Paste,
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
    /** Frames 3, 4 and 32: the style the brush and shapes draw in, or the eraser's options, as [StyleSheetState.target] says. */
    data object Style : EditorSheet

    /** Change style: the style of the selected shape. */
    data object LayerStyle : EditorSheet

    /** The settings of the selected text or the one being typed. */
    data object Text : EditorSheet

    /** Frame 31, opened by a long press on Undo. */
    data object History : EditorSheet

    /** Frame 11. */
    data object Layers : EditorSheet
}

/**
 * Dialogs. The ones with one text field hold the text the app reports through [EditorViewModel.onDialogTextChanged],
 * so the ViewModel can say why [TextDialog.confirm] is unavailable.
 */
sealed interface EditorDialog {
    sealed interface TextDialog : EditorDialog {
        val text: String
        val confirm: Availability
    }

    /**
     * Opened from the size under crop's title, over the crop in [edit]. [typing] is the side typed last. While the ratio is
     * kept the other side follows it at [ratio], width over height, and without one the two are free.
     */
    data class CropSize(
        val edit: CropEdit,
        val width: String = "${edit.outputSize.width}",
        val height: String = "${edit.outputSize.height}",
        val typing: CropSide = CropSide.Width,
        val ratio: Float? = if (edit.aspect == AspectPreset.Free) null else edit.ratioOf(edit.outputSize),
    ) : EditorDialog {
        /** What each side takes with the other one as it is. */
        val ranges: Map<CropSide, IntRange> = fittingRanges()

        /** The sides that hold no number in their range. One that only follows leaves that to the side being typed. */
        val refused: Set<CropSide> =
            CropSide.entries.filterTo(mutableSetOf()) { side ->
                (ratio == null || side == typing) && (pixels(side) ?: 0) !in ranges.getValue(side)
            }

        /** The size Set asks for, or null while a side holds no number. */
        val size: ImageSize? get() = pixels(CropSide.Width)?.let { w -> pixels(CropSide.Height)?.let { h -> ImageSize(w, h) } }

        val confirm: Availability =
            if (refused.isEmpty() && size?.let(edit::fits) == true) {
                Availability.Available
            } else {
                Availability.Unavailable(UnavailableReason.PixelsOutOfRange)
            }

        fun text(side: CropSide): String = if (side == CropSide.Width) width else height

        fun typed(
            side: CropSide,
            text: String,
        ): CropSize = if (text == text(side)) this else with(side, text, ratio)

        /** Turned on, it keeps the shape of the size typed so far, and an empty side takes the number that gives it. */
        fun keepingRatio(keep: Boolean): CropSize {
            if (keep == (ratio != null)) return this
            if (!keep) return copy(ratio = null)
            val kept = edit.ratioOf(size ?: edit.outputSize)
            val filled = CropSide.entries.singleOrNull { pixels(it) != null } ?: return copy(ratio = kept)
            return with(filled, text(filled), kept)
        }

        private fun with(
            side: CropSide,
            text: String,
            ratio: Float?,
        ): CropSize {
            val other =
                if (ratio == null) {
                    text(side.other)
                } else {
                    text.toPixels()?.let { sizeOfRatio(side, it, ratio).side(side.other).toString() }.orEmpty()
                }
            val (width, height) = if (side == CropSide.Width) text to other else other to text
            return copy(width = width, height = height, typing = side, ratio = ratio)
        }

        private fun pixels(side: CropSide): Int? = text(side).toPixels()

        private fun String.toPixels(): Int? = trim().toIntOrNull()?.takeIf { it > 0 }

        /** A side past its range counts as its largest, so the other one still says what goes with that. */
        private fun fittingRanges(): Map<CropSide, IntRange> {
            val other = typing.other
            val otherPixels = (pixels(other) ?: 1).coerceAtMost(edit.largest(other, 1, ratio))
            val most = edit.largest(typing, otherPixels, ratio)
            val otherMost = edit.largest(other, (pixels(typing) ?: 1).coerceAtMost(most), ratio)
            return mapOf(typing to 1..most, other to 1..otherMost)
        }
    }

    /** Asks before an added font goes, since texts in any image may use it. */
    data class RemoveFont(
        val font: TextFont.Added,
    ) : EditorDialog

    /** Frame 37. */
    data class RulerAngle(
        override val text: String,
        override val confirm: Availability,
    ) : TextDialog

    /** Opened from the size beside the brush's slider. [widths] are the image pixels it takes. */
    data class BrushSize(
        val erasing: Boolean,
        val widths: IntRange,
        override val text: String,
        override val confirm: Availability = Availability.Available,
    ) : TextDialog

    /** Frame 39. An empty name puts the default name back. A name past [moe.nikableh.censorka.domain.document.Layer.MAX_NAME_LENGTH] is refused. */
    data class RenameLayer(
        val layerId: LayerId,
        val layer: LayerRef,
        override val text: String,
        override val confirm: Availability = Availability.Available,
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
