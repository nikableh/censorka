package moe.nikableh.censorka.ui.message

/** A typed message the app resolves to text. Transient ones time out, sticky ones wait for a dismiss. */
data class UserMessage(
    val key: MessageKey,
    val args: List<String> = emptyList(),
    val kind: MessageKind = MessageKind.Transient,
)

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
}

enum class MessageKind {
    Transient,
    Sticky,
}
