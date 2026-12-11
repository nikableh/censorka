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
}

enum class MessageKind {
    Transient,
    Sticky,
}
