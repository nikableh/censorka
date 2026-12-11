package moe.nikableh.censorka.ui.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.data.image.OpenFailure
import moe.nikableh.censorka.data.image.OpenResult
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class StartViewModel(
    private val drafts: DraftRepository,
    private val opener: ImageOpener,
) : ViewModel() {
    private val clipboardHasImage = MutableStateFlow(false)
    private val userMessage = MutableStateFlow<UserMessage?>(null)
    private val opening = MutableStateFlow(Opening.Idle)

    val uiState: StateFlow<StartUiState> =
        combine(clipboardHasImage, drafts.status.mapLatest { it.toCard() }, userMessage, opening) { hasImage, card, message, opening ->
            StartUiState(
                showPasteImage = hasImage,
                draftCard = card,
                userMessage = message,
                openImage =
                    if (opening == Opening.Running) Availability.Unavailable(UnavailableReason.ImageOpening) else Availability.Available,
                openEditor = opening == Opening.Done,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartUiState())

    /**
     * Open image, Paste and a share intent all end here with a content URI. The image replaces any draft that was
     * there, and the editor opens once its copy is saved.
     */
    fun onImageChosen(uri: String) {
        // Open image and Paste are unavailable meanwhile, so only a share gets here
        if (opening.value == Opening.Running) {
            userMessage.value = UserMessage(MessageKey.SharedImageNotOpened, kind = MessageKind.Sticky)
            return
        }
        opening.value = Opening.Running
        viewModelScope.launch {
            when (val result = opener.open(uri)) {
                OpenResult.Opened -> {
                    opening.value = Opening.Done
                }

                is OpenResult.Failed -> {
                    opening.value = Opening.Idle
                    userMessage.value = UserMessage(result.reason.toMessageKey(), kind = MessageKind.Sticky)
                }
            }
        }
    }

    /** Paste found no image URI in the clipboard after all, for example because it changed under the tap. */
    fun onClipboardImageMissing() {
        userMessage.value = UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky)
    }

    fun onRestoreClicked() {
        if (opening.value == Opening.Idle) opening.value = Opening.Done
    }

    fun onEditorOpened() {
        if (opening.value == Opening.Done) opening.value = Opening.Idle
    }

    fun onClipboardChanged(hasImage: Boolean) {
        clipboardHasImage.value = hasImage
    }

    fun onDiscardDraftClicked() {
        viewModelScope.launch {
            if (!drafts.discard()) userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        }
    }

    fun onDismissDamagedDraftClicked() {
        viewModelScope.launch {
            if (!drafts.dismissDamaged()) userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        }
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    private enum class Opening { Idle, Running, Done }

    private fun OpenFailure.toMessageKey(): MessageKey =
        when (this) {
            OpenFailure.NotReadable -> MessageKey.ImageNotOpened
            OpenFailure.NotAnImage -> MessageKey.ImageNotSupported
            OpenFailure.DraftNotDeleted -> MessageKey.DraftNotDeleted
        }

    private suspend fun DraftStatus.toCard(): DraftCard? =
        when (this) {
            DraftStatus.None -> {
                null
            }

            is DraftStatus.Restorable -> {
                DraftCard.Restore(
                    layerCount,
                    drafts.load()?.let { DraftPreview(it.history.document, drafts.sourcePath) },
                )
            }

            DraftStatus.Damaged -> {
                DraftCard.Damaged
            }
        }
}
