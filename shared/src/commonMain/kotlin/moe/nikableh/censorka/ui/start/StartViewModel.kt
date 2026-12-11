package moe.nikableh.censorka.ui.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@Inject
class StartViewModel(
    private val drafts: DraftRepository,
) : ViewModel() {
    private val clipboardHasImage = MutableStateFlow(false)
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    val uiState: StateFlow<StartUiState> =
        combine(clipboardHasImage, drafts.status, userMessage) { hasImage, status, message ->
            StartUiState(showPasteImage = hasImage, draftCard = status.toCard(), userMessage = message)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartUiState())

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

    private fun DraftStatus.toCard(): DraftCard? =
        when (this) {
            DraftStatus.None -> null
            is DraftStatus.Restorable -> DraftCard.Restore(layerCount)
            DraftStatus.Damaged -> DraftCard.Damaged
        }
}
