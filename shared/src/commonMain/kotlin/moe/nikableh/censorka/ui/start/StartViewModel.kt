package moe.nikableh.censorka.ui.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@Inject
class StartViewModel : ViewModel() {
    private val clipboardHasImage = MutableStateFlow(false)

    val uiState: StateFlow<StartUiState> =
        clipboardHasImage
            .map { StartUiState(showPasteImage = it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartUiState())

    fun onClipboardChanged(hasImage: Boolean) {
        clipboardHasImage.value = hasImage
    }
}
