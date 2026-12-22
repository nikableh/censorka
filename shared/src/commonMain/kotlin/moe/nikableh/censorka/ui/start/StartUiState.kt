package moe.nikableh.censorka.ui.start

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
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
    /** "Delete this photo?", before a photo taken from Censorka could go for good. */
    val deletePhotoAsked: Boolean = false,
    val draftCard: DraftCard? = null,
    /**
     * The image in the waiting image sheet, beside the draft of [draftCard] when it is a [DraftCard.Restore]. Null
     * while an image opens, so the sheet does not show between a tap and the editor.
     */
    val waitingImage: WaitingImage? = null,
    val userMessage: UserMessage? = null,
    /** Open image. Unavailable while an image is being copied into a new draft. */
    val openImage: Availability = Availability.Available,
    /** The draft is ready. The app opens the editor and calls [StartViewModel.onEditorOpened]. */
    val openEditor: Boolean = false,
    /** Frame 28. Shown above the restore or damaged draft card when both apply. */
    val crashCard: Boolean = false,
    /**
     * The report to share as plain text through `ACTION_SEND`. The app opens the share sheet and calls
     * [StartViewModel.onCrashReportShareHandled], and [StartViewModel.onCrashReportShareTargetChosen] once the user
     * picks an app.
     */
    val shareCrashReport: String? = null,
)

/** A share, or a photo from the camera app, that would replace a draft with unexported changes. */
data class WaitingImage(
    /** Its content URI. */
    val uri: String,
    /** The image was taken from Censorka, so the sheet does not call it shared. */
    val takenHere: Boolean = false,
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

/**
 * The card at the top of the start screen while a draft is kept, after the app was killed with an image open or after
 * back left an image that was not exported since it opened or last changed.
 */
sealed interface DraftCard {
    /** Frame 15. */
    data class Restore(
        val layerCount: Int,
        /** What the thumbnail draws. Null until the draft has been read, or when it no longer reads. */
        val preview: DraftPreview? = null,
        /** The image was taken from Censorka, so the card says it may be the only copy. */
        val takenHere: Boolean = false,
    ) : DraftCard

    /** Frame 29. */
    data object Damaged : DraftCard
}

/** The current document of the draft and its copy of the source, for the restore card's redacted thumbnail. */
data class DraftPreview(
    val document: Document,
    val sourcePath: String,
)
