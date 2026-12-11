package moe.nikableh.censorka.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.LargeButton
import moe.nikableh.censorka.ui.start.StartUiState

/** Frames 1 and 46. Paste image shows only while the clipboard holds an image. */
@Composable
fun StartScreen(
    state: StartUiState,
    onAboutClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onPasteImageClick: () -> Unit,
    onOpenImageClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints {
            // A short or large-text window scrolls instead of squeezing the empty state.
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(
                            WindowInsets.navigationBars
                                .only(WindowInsetsSides.Bottom)
                                .union(WindowInsets(bottom = Sizes.bottomInset)),
                        ),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                StartHeader(onAboutClick = onAboutClick, onSettingsClick = onSettingsClick)
                EmptyState(
                    modifier =
                        Modifier.padding(
                            start = Layout.screenMargin + Spacing.s16,
                            end = Layout.screenMargin + Spacing.s16,
                            top = Layout.startContentTop - Sizes.statusBarInset - Sizes.bar,
                            bottom = Spacing.s32,
                        ),
                )
                Column(
                    modifier = Modifier.padding(horizontal = Layout.screenMargin),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s8),
                ) {
                    if (state.showPasteImage) {
                        LargeButton(
                            text = stringResource(R.string.start_paste_image),
                            icon = R.drawable.ic_content_paste,
                            onClick = onPasteImageClick,
                            tonal = true,
                        )
                    }
                    LargeButton(
                        text = stringResource(R.string.start_open_image),
                        icon = R.drawable.ic_add_photo_alternate,
                        onClick = onOpenImageClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun StartHeader(
    onAboutClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(Sizes.bar)
                .padding(start = Spacing.s16, end = Spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        HeaderButton(R.drawable.ic_info, stringResource(R.string.action_about), onAboutClick)
        HeaderButton(R.drawable.ic_tune, stringResource(R.string.action_settings), onSettingsClick)
    }
}

@Composable
private fun HeaderButton(
    icon: Int,
    label: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(icon),
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(IconSizes.large),
        )
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StartArt()
        Text(
            text = stringResource(R.string.start_title),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.s32),
        )
        Text(
            text = stringResource(R.string.start_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.s8),
        )
    }
}

internal class StartStateProvider : PreviewParameterProvider<StartUiState> {
    override val values = sequenceOf(StartUiState(showPasteImage = true), StartUiState(showPasteImage = false))
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun StartScreenPreview(
    @PreviewParameter(StartStateProvider::class) state: StartUiState,
) {
    CensorkaTheme(darkTheme = false) {
        StartScreen(state = state, onAboutClick = {}, onSettingsClick = {}, onPasteImageClick = {}, onOpenImageClick = {})
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun StartScreenDarkPreview(
    @PreviewParameter(StartStateProvider::class) state: StartUiState,
) {
    CensorkaTheme(darkTheme = true) {
        StartScreen(state = state, onAboutClick = {}, onSettingsClick = {}, onPasteImageClick = {}, onOpenImageClick = {})
    }
}
