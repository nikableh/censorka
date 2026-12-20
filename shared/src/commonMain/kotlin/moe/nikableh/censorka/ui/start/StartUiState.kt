package moe.nikableh.censorka.ui.start

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.ui.message.UserMessage

data class StartUiState(
    val showPasteImage: Boolean = false,
    val draftCard: DraftCard? = null,
    /** A shared image waiting to be opened. Shown above the restore or damaged draft card. */
    val sharedImageCard: SharedImageCard? = null,
    val userMessage: UserMessage? = null,
    /** Open image, Paste and the shared image card's Open. Unavailable while an image is being copied into a new draft. */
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
 * back left an image with unexported changes.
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

/**
 * A share that arrived while a draft with unexported changes was kept, or while another image was opening. It waits
 * until the user opens it or taps Not now.
 */
data class SharedImageCard(
    /** Opening it discards the draft the restore card offers. */
    val replacesDraft: Boolean,
)

/** The current document of the draft and its copy of the source, for the restore card's redacted thumbnail. */
data class DraftPreview(
    val document: Document,
    val sourcePath: String,
)
