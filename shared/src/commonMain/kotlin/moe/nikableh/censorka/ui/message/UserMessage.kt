package moe.nikableh.censorka.ui.message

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
)

enum class MessageAction {
    Undo,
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
}

enum class MessageKind {
    Transient,
    Sticky,
}
