package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * Frame 13 and its variants 26, 30 and 47. Export reads the open image's draft, which the editor keeps current,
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
        /** "Saves as image-7f3a.jpg", a neutral name that says nothing about the original. */
        val fileName: String,
        /** Frame 13's warning, "1 hidden layer leaves its area uncovered", with Show. Zero hides it. */
        val hiddenLayerCount: Int,
        /** Frame 47's warning, "4 template layers not reviewed", with Review. Shown under the hidden one when both apply. */
        val reviewLayerCount: Int,
        val format: ExportFormat,
        /** From 0 to 100. Null hides the Quality row, as PNG does. */
        val quality: Int?,
        /** The reason shows under the buttons. */
        val save: Availability,
        val share: Availability,
        val copy: Availability,
        /**
         * Whether the Always removed list is open. It starts open the first time Export opens and folded after that,
         * and the user can open it any time.
         */
        val alwaysRemovedOpen: Boolean = false,
        /** Non-null while an export of this image runs. The button that started it shows progress. */
        val working: ExportWork? = null,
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
