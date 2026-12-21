package moe.nikableh.censorka.ui.start

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.ui.message.UserMessage

data class StartUiState(
    /** Paste image. Unavailable while the clipboard holds no image, and like [openImage] while an image is opening. */
    val pasteImage: Availability = Availability.Unavailable(UnavailableReason.ClipboardHasNoImage),
    /**
     * Paste, the button or the launcher shortcut, found no image. The app shows the reason in its toast and calls
     * [StartViewModel.onPasteRefusalShown].
     */
    val pasteRefused: Boolean = false,
    val draftCard: DraftCard? = null,
    /**
     * The content URI of a share waiting in the shared image sheet, beside the draft of [draftCard] when it is a
     * [DraftCard.Restore]. Null while an image opens, so the sheet does not show between a tap and the editor.
     */
    val waitingShare: String? = null,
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
    ) : DraftCard

    /** Frame 29. */
    data object Damaged : DraftCard
}

/** The current document of the draft and its copy of the source, for the restore card's redacted thumbnail. */
data class DraftPreview(
    val document: Document,
    val sourcePath: String,
)
