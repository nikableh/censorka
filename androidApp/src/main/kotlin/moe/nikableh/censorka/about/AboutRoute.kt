package moe.nikableh.censorka.about

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import moe.nikableh.censorka.ui.about.AboutViewModel

@Composable
fun AboutRoute(
    onBack: () -> Unit,
    viewModel: AboutViewModel = metroViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    AboutScreen(
        state = state,
        onBack = onBack,
        onSourceCodeClick = { context.openInBrowser(SOURCE_URL) },
        onCommitClick = {
            context
                .getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("commit", state.commit))
            viewModel.onCommitCopied()
        },
        onPrivacyPolicyClick = { context.openInBrowser(PRIVACY_URL) },
        onFeedbackClick = { context.openInBrowser(ISSUES_URL) },
        onUserMessageConsume = viewModel::onUserMessageShown,
    )
}

// ACTION_VIEW hands the link to a browser, so the app itself needs no INTERNET permission.
private fun Context.openInBrowser(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        // No browser installed. The URL is printed on the row, so nothing is hidden.
    }
}
