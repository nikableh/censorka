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
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.AppIcon
import moe.nikableh.censorka.ui.LargeButton
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.pageWidth
import moe.nikableh.censorka.ui.start.DraftCard
import moe.nikableh.censorka.ui.start.SharedImageCard
import moe.nikableh.censorka.ui.start.StartUiState
import moe.nikableh.censorka.ui.text

/** Frames 1, 15, 28, 29 and 46, and the shared image card. Paste image shows only while the clipboard holds an image. */
@Composable
fun StartScreen(
    state: StartUiState,
    actions: StartActions,
    modifier: Modifier = Modifier,
    restoreThumbnail: ImageBitmap? = null,
) {
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(message = state.userMessage, hostState = snackbar, onConsume = actions.onUserMessageConsume)
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints {
            val card = state.draftCard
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
                        ).pageWidth(WindowInsets.barsAndCutout),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                val withCard = card != null || state.crashCard || state.sharedImageCard != null
                Column {
                    StartHeader(onAboutClick = actions.onAboutClick, onSettingsClick = actions.onSettingsClick)
                    if (withCard) {
                        Column(
                            modifier =
                                Modifier.padding(
                                    start = Layout.screenMargin,
                                    end = Layout.screenMargin,
                                    top = Layout.startContentTop - Sizes.statusBarInset - Sizes.bar,
                                ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.s16),
                        ) {
                            if (state.crashCard) {
                                CrashCardView(
                                    onNotNowClick = actions.onDismissCrashReportClick,
                                    onShareClick = actions.onShareCrashReportClick,
                                )
                            }
                            state.sharedImageCard?.let { shared ->
                                SharedImageCardView(
                                    card = shared,
                                    openEnabled = state.openImage == Availability.Available,
                                    onNotNowClick = actions.onDismissSharedImageClick,
                                    onOpenClick = actions.onOpenSharedImageClick,
                                )
                            }
                            if (card != null) {
                                DraftCardView(
                                    card = card,
                                    thumbnail = restoreThumbnail,
                                    onRestoreClick = actions.onRestoreDraftClick,
                                    onDiscardClick = actions.onDiscardDraftClick,
                                    onDismissDamagedClick = actions.onDismissDamagedDraftClick,
                                )
                            }
                        }
                    }
                }
                EmptyState(
                    withCard = withCard,
                    modifier =
                        Modifier.padding(
                            start = Layout.screenMargin + Spacing.s16,
                            end = Layout.screenMargin + Spacing.s16,
                            top = if (withCard) Spacing.s16 else Layout.startContentTop - Sizes.statusBarInset - Sizes.bar,
                            bottom = Spacing.s32,
                        ),
                )
                Column(
                    modifier = Modifier.padding(horizontal = Layout.screenMargin),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s8),
                ) {
                    val openReason = (state.openImage as? Availability.Unavailable)?.reason
                    if (state.showPasteImage) {
                        LargeButton(
                            text = stringResource(R.string.start_paste_image),
                            icon = R.drawable.ic_content_paste,
                            onClick = actions.onPasteImageClick,
                            tonal = true,
                            enabled = openReason == null,
                        )
                    }
                    LargeButton(
                        text = stringResource(R.string.start_open_image),
                        icon = R.drawable.ic_add_photo_alternate,
                        onClick = actions.onOpenImageClick,
                        enabled = openReason == null,
                    )
                    if (openReason != null) {
                        Text(
                            text = openReason.text(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** Callbacks of the start screen, grouped so the screen and its previews stay readable. */
data class StartActions(
    val onAboutClick: () -> Unit = {},
    val onSettingsClick: () -> Unit = {},
    val onPasteImageClick: () -> Unit = {},
    val onOpenImageClick: () -> Unit = {},
    val onRestoreDraftClick: () -> Unit = {},
    val onDiscardDraftClick: () -> Unit = {},
    val onDismissDamagedDraftClick: () -> Unit = {},
    val onOpenSharedImageClick: () -> Unit = {},
    val onDismissSharedImageClick: () -> Unit = {},
    val onShareCrashReportClick: () -> Unit = {},
    val onDismissCrashReportClick: () -> Unit = {},
    val onUserMessageConsume: () -> Unit = {},
)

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
private fun EmptyState(
    withCard: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(size = if (withCard) ComponentSizes.emptyStateArtWithCard else ComponentSizes.emptyStateArt)
        Text(
            text = stringResource(R.string.start_title),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = if (withCard) Spacing.s24 else Spacing.s32),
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
    override val values =
        sequenceOf(
            StartUiState(showPasteImage = true),
            StartUiState(showPasteImage = false),
            StartUiState(showPasteImage = true, draftCard = DraftCard.Restore(layerCount = 3)),
            StartUiState(showPasteImage = true, draftCard = DraftCard.Damaged),
            StartUiState(showPasteImage = true, crashCard = true),
            StartUiState(
                showPasteImage = true,
                draftCard = DraftCard.Restore(layerCount = 3),
                sharedImageCard = SharedImageCard(replacesDraft = true),
            ),
        )
}

@Preview(widthDp = 390, heightDp = 844)
@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun StartScreenPreview(
    @PreviewParameter(StartStateProvider::class) state: StartUiState,
) {
    CensorkaTheme(darkTheme = false) {
        StartScreen(state = state, actions = StartActions())
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun StartScreenDarkPreview(
    @PreviewParameter(StartStateProvider::class) state: StartUiState,
) {
    CensorkaTheme(darkTheme = true) {
        StartScreen(state = state, actions = StartActions())
    }
}
