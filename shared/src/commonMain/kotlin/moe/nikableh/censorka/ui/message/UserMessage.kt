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
    /** Why an export failed. The app says it after the message, as frame 30 does after "Couldn't save.". */
    val reason: ExportFailure? = null,
)

enum class MessageAction {
    /** Views a saved file, frame 26. */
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

    /** A share arrived while a draft with unexported changes was kept, so it was not opened over it. */
    SharedImageNotOpenedOverDraft,

    /** Save copy finished, frame 26. Args: the folder, "Pictures/Censorka". Comes with Open. */
    SavedTo,

    /** Frame 30. Sticky, with a [UserMessage.reason]. */
    SaveFailed,
    ShareFailed,
    CopyFailed,

    /** Open on a saved message found no app that views images. The file is saved. */
    NothingToOpen,

    /** Not now or Share report on the crash card could not delete the report. */
    CrashReportNotDeleted,
}

enum class MessageKind {
    Transient,
    Sticky,
}
