package moe.nikableh.censorka.ui.start

import moe.nikableh.censorka.ui.message.UserMessage

data class StartUiState(
    val showPasteImage: Boolean = false,
    val draftCard: DraftCard? = null,
    val userMessage: UserMessage? = null,
    /** An image is being copied into a new draft. Open image and Paste wait until it is done. */
    val opening: Boolean = false,
    /** The draft is ready. The app opens the editor and calls [StartViewModel.onEditorOpened]. */
    val openEditor: Boolean = false,
)

/** The card at the top of the start screen after the app was killed with an image open. */
sealed interface DraftCard {
    /** Frame 15. */
    data class Restore(
        val layerCount: Int,
    ) : DraftCard

    /** Frame 29. */
    data object Damaged : DraftCard
}
