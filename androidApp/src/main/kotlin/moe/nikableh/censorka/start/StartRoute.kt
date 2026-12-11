package moe.nikableh.censorka.start

import android.content.ClipboardManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.ui.start.StartViewModel

@Composable
fun StartRoute(viewModel: StartViewModel = metroViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ClipboardImageEffect(onClipboardChange = viewModel::onClipboardChanged)
    StartScreen(state = state)
}

@Composable
private fun ClipboardImageEffect(onClipboardChange: (hasImage: Boolean) -> Unit) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val currentOnChange by rememberUpdatedState(onClipboardChange)

    // Reading only the description gives the MIME type without the clip, so Android shows no paste toast
    fun report() = currentOnChange(clipboard.primaryClipDescription?.hasMimeType("image/*") == true)

    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused) report()
    }
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { report() }
        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }
}
