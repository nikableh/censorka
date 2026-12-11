package moe.nikableh.censorka.ui.about

import moe.nikableh.censorka.platform.AppInfo
import moe.nikableh.censorka.ui.message.MessageKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AboutViewModelTest {
    @Test
    fun copyingTheCommitShowsItInAMessage() {
        val viewModel = AboutViewModel(AppInfo(versionName = "1.0.0", commit = "3f9c2a1e"))
        assertEquals("1.0.0", viewModel.uiState.value.versionName)
        viewModel.onCommitCopied()
        val message = viewModel.uiState.value.userMessage
        assertEquals(MessageKey.CommitCopied, message?.key)
        assertEquals(listOf("3f9c2a1e"), message?.args)
        viewModel.onUserMessageShown()
        assertNull(viewModel.uiState.value.userMessage)
    }
}
