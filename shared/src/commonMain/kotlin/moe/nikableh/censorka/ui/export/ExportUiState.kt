package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.data.export.ConsentRequest
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * Frame 13 and its variants 24 to 27, 30 and 47. Export reads the open image's draft, which the editor keeps current,
 * and changes only the per-image choices and the unexported flag. The document itself stays the editor's.
 */
sealed interface ExportUiState {
    data object Loading : ExportUiState

    data class Failed(
        val reason: ExportLoadFailure,
    ) : ExportUiState

    data class Ready(
        /** The document and the source copy it is drawn on, for the redacted thumbnail on frame 13's file card. */
        val preview: DraftPreview,
        /**
         * "Saves as image-7f3a.jpg", or for Overwrite the source's own name, "Replaces IMG_0412.jpg". Null only when
         * Overwrite does not know the source's name.
         */
        val fileName: String?,
        /**
         * Frame 25. The file replaces the source: the format is kept from the original and shows without chips, the
         * Always removed list has no Original file name row, and the button says Overwrite and asks first.
         */
        val overwrite: Boolean,
        /** Frame 13's warning, "1 hidden layer leaves its area uncovered", with Show. Zero hides it. */
        val hiddenLayerCount: Int,
        /** Frame 47's warning, "4 template layers not reviewed", with Review. Shown under the hidden one when both apply. */
        val reviewLayerCount: Int,
        val format: ExportFormat,
        /** Frame 13's chips. Empty for Overwrite, which keeps [format] from the original. */
        val formats: List<ExportFormat>,
        /** From 0 to 100. Null hides the Quality row, as PNG does. */
        val quality: Int?,
        val saveTarget: SaveTarget,
        /** The source's MIME type, so the app can name it in the Overwrite reason, "Censorka can't write HEIC files". */
        val sourceMimeType: String?,
        /** Save copy, or Overwrite while [overwrite]. The reason shows under the button. */
        val save: Availability,
        val share: Availability,
        val copy: Availability,
        /** Non-null while an export of this image runs. The button that started it shows progress. */
        val working: ExportWork? = null,
        val dialog: ExportDialog? = null,
        /**
         * Overwrite needs the system consent dialog. The app launches `MediaStore.createWriteRequest` for its URI and
         * calls [ExportViewModel.onConsentResult].
         */
        val pendingConsent: ConsentRequest? = null,
        /**
         * An encoded file for Share or Copy. The app hands a FileProvider URI for it to the share sheet or the
         * clipboard and calls [ExportViewModel.onHandOffResult]. After [HandOffResult.ChooserOpened], it calls
         * [ExportViewModel.onShareTargetChosen] once the user picks an app.
         */
        val handOff: ExportHandOff? = null,
        /** Open on a saved message was tapped. The app views this URI and calls [ExportViewModel.onOpenSavedHandled]. */
        val openSaved: String? = null,
        /**
         * Show or Review was tapped. The app leaves Export, passes this to the editor, and calls
         * [ExportViewModel.onEditorRequestHandled].
         */
        val editorRequest: EditorRequest? = null,
        val userMessage: UserMessage? = null,
    ) : ExportUiState
}

enum class ExportLoadFailure {
    /** No draft, for example after it was discarded from another task. */
    DraftNotFound,
}

enum class ExportWork {
    Saving,
    Sharing,
    Copying,
}

sealed interface ExportDialog {
    /** Frame 24. Picking an available option applies it for this image and closes the dialog. */
    data class SaveTo(
        val options: List<SaveToOption>,
        val selected: SaveTarget,
    ) : ExportDialog

    /** Frame 25. [fileName] is the source's name, or null when it is not known. */
    data class OverwriteConfirm(
        val fileName: String?,
    ) : ExportDialog
}

/**
 * One row of frame 24. [folder] is the subtitle: "Pictures/Censorka" for the album and the source's folder for Same
 * folder, which is null when the platform cannot read it. Same folder then falls back to the album and says so.
 */
data class SaveToOption(
    val target: SaveTarget,
    val availability: Availability,
    val folder: String?,
)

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

enum class HandOffResult {
    /** The file is on the clipboard. */
    Delivered,

    /** The share sheet opened. The user may still close it without picking an app, so nothing has left the app yet. */
    ChooserOpened,

    /** Nothing could take the file. */
    Failed,
}

/** What Export asks of the editor, which is the only writer of the document. */
enum class EditorRequest {
    /** Show on frame 13's warning. The editor calls `onShowHiddenLayersRequested`. */
    ShowHiddenLayers,

    /** Review on frame 47's warning. The editor calls `onReviewTemplateLayersRequested`. */
    ReviewTemplateLayers,
}
