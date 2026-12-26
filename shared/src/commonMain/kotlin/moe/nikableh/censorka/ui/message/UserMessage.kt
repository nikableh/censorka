package moe.nikableh.censorka.ui.message

import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.image.OpenFailure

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

    /** Imports a photo again that came back from the camera app and could not be opened. */
    TryAgain,

    /** Brings swiped drafts back. Its message shows longer than others, since a draft may hold the only copy of a photo. */
    Undo,
}

enum class MessageKey {
    SettingsNotSaved,
    CommitCopied,
    DraftNotDeleted,

    /** Drafts were swiped away. Args: how many. Comes with Undo, and they are deleted once the message goes. */
    DraftsDeleted,

    /** Autosave failed. The previous draft stays readable. */
    DraftNotSaved,

    /** An opened, pasted or shared image could not be read or copied into app storage. */
    ImageNotOpened,

    /** A photo from the camera app could not be opened. It is kept. Comes with Try again. */
    PhotoNotOpened,

    /** The image does not decode, for example a format the platform cannot read. */
    ImageNotSupported,

    /** Save copy finished, frame 26. Args: the folder, "Pictures/Censorka". Comes with Open. */
    SavedTo,

    /** Frame 30. Sticky, with a [UserMessage.reason]. */
    SaveFailed,
    ShareFailed,
    CopyFailed,

    /** Open on a saved message found no app that views images. The file is saved. */
    NothingToOpen,

    /** A tap with the Text tool opens the words of a text, and this one is locked. */
    TextLocked,

    /** Typing or pasting past the most letters a text holds. */
    TextFull,

    /** The open image has a text in a font that is not here. Args: the font's name. */
    FontGone,
    NotAFont,
    FontNotDrawable,
    FontNotCopied,
    FontNotRemoved,

    /** Not now or Share report on the crash card could not delete the report. */
    CrashReportNotDeleted,
}

enum class MessageKind {
    Transient,
    Sticky,
}

internal fun OpenFailure.toMessageKey(): MessageKey =
    when (this) {
        OpenFailure.NotReadable -> MessageKey.ImageNotOpened
        OpenFailure.NotAnImage -> MessageKey.ImageNotSupported
    }
