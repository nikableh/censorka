package moe.nikableh.censorka.about

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.AppIcon
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.PageTopBar
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.about.AboutUiState
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.pageWidth

const val SOURCE_URL = "https://github.com/nikableh/censorka"
const val ISSUES_URL = "$SOURCE_URL/issues"
const val PRIVACY_URL = "https://censorka.nikableh.moe/privacy"

/** Frames 44 and 44b. */
@Composable
fun AboutScreen(
    state: AboutUiState,
    onBack: () -> Unit,
    onSourceCodeClick: () -> Unit,
    onCommitClick: () -> Unit,
    onPrivacyPolicyClick: () -> Unit,
    onFeedbackClick: () -> Unit,
    onUserMessageConsume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val scrolled by remember { derivedStateOf { scroll.value > 0 } }
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(message = state.userMessage, hostState = snackbar, onConsume = onUserMessageConsume)
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageTopBar(title = stringResource(R.string.about_title), onBack = onBack, scrolled = scrolled)
        },
        snackbarHost = { MessageHost(snackbar) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .verticalScroll(scroll)
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).union(WindowInsets(bottom = Sizes.bottomInset)),
                    ).pageWidth(WindowInsets.barsAndCutout)
                    .padding(start = Layout.screenMargin, end = Layout.screenMargin, top = Spacing.s24),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(size = ComponentSizes.aboutIcon)
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = Spacing.s16).semantics { heading() },
            )
            Text(
                text = stringResource(R.string.about_version, state.versionName),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s28),
                verticalArrangement = Arrangement.spacedBy(Spacing.s2),
            ) {
                ListRow(
                    title = stringResource(R.string.about_source_code),
                    supporting = SOURCE_URL.removePrefix("https://"),
                    leadingIcon = R.drawable.ic_code,
                    position = GroupPosition.First,
                    interactionModifier = Modifier.clickable(onClick = onSourceCodeClick),
                ) { TrailingIcon(R.drawable.ic_open_in_new) }
                ListRow(
                    title = stringResource(R.string.about_commit),
                    supporting = state.commit,
                    supportingStyle = CensorkaTheme.extras.monoMedium,
                    leadingIcon = R.drawable.ic_commit,
                    position = GroupPosition.Middle,
                    interactionModifier = Modifier.clickable(onClick = onCommitClick),
                ) { TrailingIcon(R.drawable.ic_content_copy) }
                ListRow(
                    title = stringResource(R.string.about_privacy_policy),
                    supporting = PRIVACY_URL.removePrefix("https://"),
                    leadingIcon = R.drawable.ic_verified_user,
                    position = GroupPosition.Middle,
                    interactionModifier = Modifier.clickable(onClick = onPrivacyPolicyClick),
                ) { TrailingIcon(R.drawable.ic_open_in_new) }
                ListRow(
                    title = stringResource(R.string.about_send_feedback),
                    supporting = stringResource(R.string.about_send_feedback_supporting),
                    leadingIcon = R.drawable.ic_feedback,
                    position = GroupPosition.Last,
                    interactionModifier = Modifier.clickable(onClick = onFeedbackClick),
                ) { TrailingIcon(R.drawable.ic_open_in_new) }
            }
            Text(
                text = stringResource(R.string.about_copyright),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.s24),
            )
        }
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun AboutScreenPreview() {
    CensorkaTheme(darkTheme = false) {
        AboutScreen(
            state = AboutUiState(versionName = "1.0.0", commit = "3f9c2a1e"),
            onBack = {},
            onSourceCodeClick = {},
            onCommitClick = {},
            onPrivacyPolicyClick = {},
            onFeedbackClick = {},
            onUserMessageConsume = {},
        )
    }
}
