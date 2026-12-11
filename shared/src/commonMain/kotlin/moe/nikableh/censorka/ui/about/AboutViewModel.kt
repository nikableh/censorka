package moe.nikableh.censorka.ui.about

import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.nikableh.censorka.platform.AppInfo
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.UserMessage

data class AboutUiState(
    val versionName: String,
    val commit: String,
    val userMessage: UserMessage? = null,
)

@Inject
class AboutViewModel(
    appInfo: AppInfo,
) : ViewModel() {
    private val state = MutableStateFlow(AboutUiState(versionName = appInfo.versionName, commit = appInfo.commit))

    val uiState: StateFlow<AboutUiState> = state.asStateFlow()

    /** The app puts the commit on the clipboard, which is an Android fact, then reports it here. */
    fun onCommitCopied() {
        state.update { it.copy(userMessage = UserMessage(MessageKey.CommitCopied, args = listOf(it.commit))) }
    }

    fun onUserMessageShown() {
        state.update { it.copy(userMessage = null) }
    }
}
