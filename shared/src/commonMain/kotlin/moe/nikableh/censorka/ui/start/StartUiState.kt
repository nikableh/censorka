package moe.nikableh.censorka.ui.start

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.ui.message.UserMessage

data class StartUiState(
    /** Paste image. Unavailable while the clipboard holds no image, and like [openImage] while an image is opening. */
    val pasteImage: Availability = Availability.Unavailable(UnavailableReason.ClipboardHasNoImage),
    /**
     * Take photo. Null hides the button, on a device with no camera app, which no wait or tap changes. Otherwise like
     * [openImage].
     */
    val takePhoto: Availability? = null,
    /**
     * Why a tap on a button or a launcher shortcut did nothing. The app shows it in its toast and calls
     * [StartViewModel.onRefusalShown].
     */
    val refused: UnavailableReason? = null,
    /** What a button asked of the app. The app does it once and calls [StartViewModel.onRequestHandled]. */
    val request: StartRequest? = null,
    /** What the user is asked about before it is deleted. A swiped draft is not asked about, its [userMessage] has Undo. */
    val deleteAsked: DeleteSubject? = null,
    /**
     * The kept drafts, the last written first. Null until they have been read, so the empty screen does not flash before
     * them. While [openImage] is unavailable they cannot be opened or deleted either.
     */
    val drafts: List<DraftRow>? = null,
    val userMessage: UserMessage? = null,
    /** Open image. Unavailable while an image is being copied into a new draft. */
    val openImage: Availability = Availability.Available,
    /** The draft to open in the editor. The app does so and calls [StartViewModel.onEditorOpened]. */
    val openEditor: DraftId? = null,
    /** Frame 28. Shown above the drafts. */
    val crashCard: Boolean = false,
    /**
     * The report to share as plain text through `ACTION_SEND`. The app opens the share sheet and calls
     * [StartViewModel.onCrashReportShareHandled], and [StartViewModel.onCrashReportShareTargetChosen] once the user
     * picks an app.
     */
    val shareCrashReport: String? = null,
)

/** What only the app can do for a button on the start screen. */
sealed interface StartRequest {
    /** Open the photo picker and pass a pick to [StartViewModel.onImageChosen]. */
    data object PickImage : StartRequest

    /** Read the clipboard, then call [StartViewModel.onImageChosen] or [StartViewModel.onClipboardImageMissing]. */
    data object PasteImage : StartRequest

    /**
     * Have the camera app write a photo to [uri], then call [StartViewModel.onPhotoReturned], or
     * [StartViewModel.onCameraMissing] when nothing opened.
     */
    data class TakePhoto(
        val uri: String,
    ) : StartRequest
}

/** What a delete would take. The dialog's text depends on it. */
enum class DeleteSubject {
    Draft,

    /** A photo taken from Censorka, in a draft or one that did not open. It may exist nowhere else. */
    Photo,

    DamagedDraft,
}

/** A kept draft in the list on the start screen. */
sealed interface DraftRow {
    val id: DraftId

    data class Restorable(
        override val id: DraftId,
        /** In milliseconds since 1970. */
        val savedAt: Long,
        val layerCount: Int,
        /** What the thumbnail draws. */
        val preview: DraftPreview,
        /** The image was taken from Censorka, so the row says it may be the only copy. */
        val takenHere: Boolean = false,
    ) : DraftRow

    data class Damaged(
        override val id: DraftId,
    ) : DraftRow
}

/** The current document of a draft and its files, for a redacted thumbnail. */
data class DraftPreview(
    val document: Document,
    val files: DraftFiles,
)
