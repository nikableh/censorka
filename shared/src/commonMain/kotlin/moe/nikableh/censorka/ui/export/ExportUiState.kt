package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * Frame 13 and its variants 26, 30 and 47. Export reads the open image's draft, which the editor keeps current,
 * and changes only the per-image choices. The document itself stays the editor's.
 */
sealed interface ExportUiState {
    data object Loading : ExportUiState

    data class Failed(
        val reason: ExportLoadFailure,
    ) : ExportUiState

    data class Ready(
        /** The document and the source copy it is drawn on, for the redacted thumbnail on frame 13's file card. */
        val preview: DraftPreview,
        /** "Saves as image-7f3a.jpg", a neutral name that says nothing about the original. */
        val fileName: String,
        /** Frame 13's warning, "1 hidden layer leaves its area uncovered", with Show. Zero hides it. */
        val hiddenLayerCount: Int,
        val format: ExportFormat,
        /** From 0 to 100. Null hides the Quality row, as PNG does. */
        val quality: Int?,
        /** The size of the image as cropped, which an export has unless Resize changes it. */
        val imageSize: ImageSize,
        /** The size the choices ask for. A file size limit can still make the copy smaller. */
        val size: ImageSize = imageSize,
        /** The largest file Limit file size allows, or null with it off. */
        val maxKilobytes: Int? = null,
        /** Open while non-null. */
        val resizeDialog: ResizeEdit? = null,
        /** What the photo's metadata says, for the Keep metadata row. */
        val metadata: MetadataSummary,
        /** Whether the files carry it. Off for every new image. */
        val keepMetadata: Boolean,
        /** Unavailable when the photo has no metadata, with the reason on the row. */
        val metadataSwitch: Availability,
        /** The reason shows under the buttons. */
        val save: Availability,
        val share: Availability,
        val copy: Availability,
        /**
         * Home, which leaves the image for the start screen. It waits for a running export, whose result would show on a
         * screen that is gone, and whose source goes with an image that has no edit.
         */
        val home: Availability,
        /** Whether the What is removed list is open. It starts folded on every visit. */
        val metadataRemovedOpen: Boolean = false,
        /** Non-null while an export of this image runs. The button that started it shows progress. */
        val working: ExportWork? = null,
        /**
         * An encoded file for Share or Copy. The app hands a FileProvider URI for it to the share sheet or the
         * clipboard and calls [ExportViewModel.onHandOffResult].
         */
        val handOff: ExportHandOff? = null,
        /** Open on a saved message was tapped. The app views this URI and calls [ExportViewModel.onOpenSavedHandled]. */
        val openSaved: String? = null,
        /**
         * Show was tapped. The app leaves Export, passes this to the editor, and calls
         * [ExportViewModel.onEditorRequestHandled].
         */
        val editorRequest: EditorRequest? = null,
        /**
         * Home left the image, its draft kept or deleted. The app goes to the start screen and calls
         * [ExportViewModel.onHomeHandled].
         */
        val goHome: Boolean = false,
        val userMessage: UserMessage? = null,
    ) : ExportUiState
}

data class MetadataSummary(
    val kinds: Set<MetadataKind> = emptySet(),
    /** Android cleared the location before Censorka got the photo, so it cannot be kept. */
    val locationHidden: Boolean = false,
    /** The formats that hold only a part of it. */
    val losingFormats: Set<ExportFormat> = emptySet(),
)

enum class ExportLoadFailure {
    /** No draft, for example after it was discarded from another task. */
    DraftNotFound,
}

enum class ExportWork {
    Saving,
    Sharing,
    Copying,
}

data class ExportHandOff(
    val kind: HandOffKind,
    /** The encoded file in the export cache. */
    val path: String,
    val mimeType: String,
)

enum class HandOffKind {
    /** `ACTION_SEND` through the share sheet. */
    Share,

    /** The clipboard. */
    Copy,
}

/** What Export asks of the editor, which is the only writer of the document. */
enum class EditorRequest {
    /** Show on frame 13's warning. The editor calls `onShowHiddenLayersRequested`. */
    ShowHiddenLayers,
}
