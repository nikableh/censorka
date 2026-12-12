package moe.nikableh.censorka.ui.message

import moe.nikableh.censorka.data.export.ExportFailure

/**
 * A typed message the app resolves to text. Transient ones time out, sticky ones wait for a dismiss. An [action] is a
 * button on the snackbar, and the screen's ViewModel has a method for it.
 */
data class UserMessage(
    val key: MessageKey,
    val args: List<String> = emptyList(),
    val kind: MessageKind = MessageKind.Transient,
    val action: MessageAction? = null,
    /**
     * Not shown. It tells apart two messages with the same text, such as deletes of two templates of one name, so the
     * second gets its own snackbar and its full time.
     */
    val subject: String? = null,
    /** Why an export failed. The app says it after the message, as frame 30 does after "Couldn't save.". */
    val reason: ExportFailure? = null,
)

enum class MessageAction {
    Undo,

    /** Views a saved file, frames 26 and 27. */
    Open,
}

enum class MessageKey {
    SettingsNotSaved,
    CommitCopied,
    DraftNotDeleted,

    /** Autosave failed. The previous draft stays readable. */
    DraftNotSaved,

    /** An opened, pasted or shared image could not be read or copied into app storage. */
    ImageNotOpened,

    /** The image does not decode, for example a format the platform cannot read. */
    ImageNotSupported,

    /** A share arrived while another image was still opening, so it was not opened. */
    SharedImageNotOpened,

    /** Save as template failed to write `templates.json`. */
    TemplateNotSaved,
    TemplateNotRenamed,
    TemplateNotDeleted,

    /** A template was deleted. Args: its name. Comes with [MessageAction.Undo], frame 41. */
    TemplateDeleted,

    /** Undo on [TemplateDeleted] failed to write the template back. */
    TemplateNotRestored,

    /** Saved to the album, or wherever Same folder put it. Args: the folder, such as "Pictures/Censorka". Comes with Open. */
    SavedTo,

    /** Same folder, frame 26. Args: the folder. Comes with Open. */
    SavedNextToOriginal,

    /** Overwrite replaced the source. Args: its file name. Comes with Open. */
    SavedOverOriginal,

    /** Same folder fell back to the album, frame 27. Args: the album folder. Sticky, with Open. */
    SavedToAlbumInstead,

    /** Frame 30. Sticky, with a [UserMessage.reason]. */
    SaveFailed,
    ShareFailed,
    CopyFailed,

    /** The user said no to the system dialog that Overwrite needs. Not a failure. */
    OverwriteNotAllowed,

    /** Open on a saved message found no app that views images. The file is saved. */
    NothingToOpen,

    /** Not now or Share report on the crash card could not delete the report. */
    CrashReportNotDeleted,
}

enum class MessageKind {
    Transient,
    Sticky,
}
