package moe.nikableh.censorka.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.geometry.ImageSize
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
import moe.nikableh.censorka.ui.PillToast
import moe.nikableh.censorka.ui.SectionLabel
import moe.nikableh.censorka.ui.SquareAction
import moe.nikableh.censorka.ui.aboveAnchor
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.groupPosition
import moe.nikableh.censorka.ui.isShortWindow
import moe.nikableh.censorka.ui.pageBottom
import moe.nikableh.censorka.ui.pageWidth
import moe.nikableh.censorka.ui.start.DeleteSubject
import moe.nikableh.censorka.ui.start.DraftPreview
import moe.nikableh.censorka.ui.start.DraftRow
import moe.nikableh.censorka.ui.start.StartUiState
import moe.nikableh.censorka.ui.text

/**
 * Frames 1, 15, 28, 29 and 46. With drafts their list takes the place of the prompt and the buttons stay below it. [now]
 * is what the times on the rows count from, and [thumbnail] draws a row's picture while the row shows.
 */
@Composable
fun StartScreen(
    state: StartUiState,
    actions: StartActions,
    modifier: Modifier = Modifier,
    now: Long = 0,
    thumbnail: @Composable (DraftPreview) -> ImageBitmap? = { null },
) {
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(
        message = state.userMessage,
        hostState = snackbar,
        onConsume = actions.onUserMessageConsume,
        onAction = actions.onUserMessageAction,
    )
    // In a short window the buttons scroll with the page, and the message is at the bottom
    var buttonsHeight by remember { mutableIntStateOf(0) }
    var messageHeight by remember { mutableIntStateOf(0) }
    val short = isShortWindow()
    val density = LocalDensity.current
    val messageOffset = if (short) Spacing.s0 else with(density) { buttonsHeight.toDp() } + Spacing.s12
    // The reason a button refuses goes above a message that already stands over the buttons
    val message = with(density) { messageHeight.toDp() } - messageOffset
    val toastGap = if (short || message <= Spacing.s0) Spacing.s12 else Spacing.s12 + message + Spacing.s12
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            val drafts = state.drafts
            if (drafts.isNullOrEmpty()) {
                StartPrompt(
                    state = state,
                    actions = actions,
                    read = drafts != null,
                    toastGap = toastGap,
                    onButtonsHeightChange = { buttonsHeight = it },
                )
            } else {
                StartDrafts(
                    drafts = drafts,
                    state = state,
                    actions = actions,
                    now = now,
                    thumbnail = thumbnail,
                    toastGap = toastGap,
                    onButtonsHeightChange = { buttonsHeight = it },
                )
            }
            MessageHost(
                hostState = snackbar,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.pageBottom)
                        .pageWidth(WindowInsets.barsAndCutout)
                        .onSizeChanged { messageHeight = it.height },
                bottomOffset = messageOffset,
                sideMargin = Layout.screenMargin,
            )
        }
    }
    state.deleteAsked?.let { DeleteDraftDialog(subject = it, onDelete = actions.onDeleteConfirm, onKeep = actions.onDeleteDismiss) }
}

/** The screen with no drafts. Until the drafts were [read] there is no prompt, since a list may come in its place. */
@Composable
private fun StartPrompt(
    state: StartUiState,
    actions: StartActions,
    read: Boolean,
    toastGap: Dp,
    onButtonsHeightChange: (Int) -> Unit,
) {
    BoxWithConstraints {
        // A short or large-text window scrolls instead of squeezing the empty state.
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.pageBottom)
                    .pageWidth(WindowInsets.barsAndCutout),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                StartHeader(onAboutClick = actions.onAboutClick, onSettingsClick = actions.onSettingsClick)
                if (state.crashCard) StartCrashCard(actions)
            }
            if (read) {
                EmptyState(
                    withCard = state.crashCard,
                    modifier =
                        Modifier.padding(
                            start = Layout.screenMargin + Spacing.s16,
                            end = Layout.screenMargin + Spacing.s16,
                            top = if (state.crashCard) Spacing.s16 else ContentTop,
                            bottom = Spacing.s32,
                        ),
                )
            }
            StartButtons(
                state = state,
                actions = actions,
                toastGap = toastGap,
                modifier = Modifier.onSizeChanged { onButtonsHeightChange(it.height) },
            )
        }
    }
}

/** The drafts, which scroll above the buttons. In a short window the buttons scroll too, before the drafts. */
@Composable
private fun StartDrafts(
    drafts: List<DraftRow>,
    state: StartUiState,
    actions: StartActions,
    now: Long,
    thumbnail: @Composable (DraftPreview) -> ImageBitmap?,
    toastGap: Dp,
    onButtonsHeightChange: (Int) -> Unit,
) {
    val short = isShortWindow()
    val list = rememberLazyListState()
    ScrollToNewFirst(list, drafts.first().id)
    val ids = drafts.map { it.id }
    val swipes = rememberRowSwipes(ids)
    val wide = Modifier.pageWidth(WindowInsets.barsAndCutout)
    val pageBottom = WindowInsets.pageBottom
    val fade = if (short) Modifier else Modifier.fadedBottom(MaterialTheme.colorScheme.background, Spacing.s24)
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).then(fade),
            state = list,
            // The last row scrolls clear of the fade
            contentPadding =
                PaddingValues(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    bottom = if (short) pageBottom.asPaddingValues().calculateBottomPadding() else Spacing.s24,
                ),
            verticalArrangement = Arrangement.spacedBy(Spacing.s2),
        ) {
            item(key = "header") {
                StartHeader(onAboutClick = actions.onAboutClick, onSettingsClick = actions.onSettingsClick, modifier = wide)
            }
            if (state.crashCard) item(key = "crash") { StartCrashCard(actions, wide.animateItem()) }
            if (short) {
                item(key = "buttons") {
                    StartButtons(
                        state = state,
                        actions = actions,
                        toastGap = toastGap,
                        modifier = wide.animateItem().padding(top = if (state.crashCard) Spacing.s14 else ContentTop),
                    )
                }
            }
            item(key = "label") {
                SectionLabel(
                    text = stringResource(R.string.start_drafts),
                    modifier =
                        wide
                            .animateItem()
                            .padding(
                                start = Layout.screenMargin,
                                end = Layout.screenMargin,
                                top = if (state.crashCard || short) Spacing.s14 else ContentTop,
                                bottom = Spacing.s4,
                            ).semantics { heading() },
                )
            }
            itemsIndexed(drafts, key = { _, draft -> draft.id.value }) { index, draft ->
                val enabled = state.openImage == Availability.Available
                SwipeToDelete(
                    swipes = swipes,
                    ids = ids,
                    index = index,
                    enabled = enabled,
                    onDelete = { actions.onDraftSwipe(draft.id) },
                    modifier =
                        wide
                            .animateItem(
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            ).padding(horizontal = Layout.screenMargin),
                ) { rowModifier, shape ->
                    DraftListRow(
                        draft = draft,
                        now = now,
                        position = groupPosition(index, drafts.size),
                        enabled = enabled,
                        onClick = { actions.onDraftClick(draft.id) },
                        onDeleteClick = { actions.onDeleteDraftClick(draft.id) },
                        modifier = rowModifier,
                        shape = shape,
                        thumbnail = (draft as? DraftRow.Restorable)?.let { thumbnail(it.preview) },
                    )
                }
            }
        }
        if (!short) {
            StartButtons(
                state = state,
                actions = actions,
                toastGap = toastGap,
                modifier =
                    Modifier
                        .windowInsetsPadding(
                            pageBottom,
                        ).then(wide)
                        .onSizeChanged {
                            onButtonsHeightChange(it.height)
                        },
            )
        }
    }
}

/** An opened draft is the first one on the way back, so the list goes there from wherever it was scrolled to. */
@Composable
private fun ScrollToNewFirst(
    list: LazyListState,
    first: DraftId,
) {
    var shown by rememberSaveable { mutableStateOf(first.value) }
    LaunchedEffect(first) {
        if (shown != first.value) list.scrollToItem(0)
        shown = first.value
    }
}

/** Fades what scrolls out at the bottom into [background], so a row cut by the edge does not look like the last one. */
private fun Modifier.fadedBottom(
    background: Color,
    length: Dp,
): Modifier =
    drawWithContent {
        drawContent()
        val top = size.height - length.toPx()
        drawRect(
            brush = Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), top, size.height),
            topLeft = Offset(0f, top),
            size = Size(size.width, length.toPx()),
        )
    }

@Composable
private fun StartCrashCard(
    actions: StartActions,
    modifier: Modifier = Modifier,
) {
    CrashCard(
        onNotNowClick = actions.onDismissCrashReportClick,
        onShareClick = actions.onShareCrashReportClick,
        modifier = modifier.padding(start = Layout.screenMargin, end = Layout.screenMargin, top = ContentTop),
    )
}

/**
 * Open image with Take photo beside it, above Paste image. While an image opens all are disabled with the reason under
 * them. Otherwise a Paste with no image in the clipboard draws greyed. A tap on it, or the launcher shortcut, says why
 * in a toast [toastGap] above the buttons, as does a camera app that does not open.
 */
@Composable
private fun StartButtons(
    state: StartUiState,
    actions: StartActions,
    toastGap: Dp,
    modifier: Modifier = Modifier,
) {
    val openReason = (state.openImage as? Availability.Unavailable)?.reason
    val pasteRefusal = (state.pasteImage as? Availability.Unavailable)?.reason?.text()
    Box(modifier = modifier.padding(horizontal = Layout.screenMargin), contentAlignment = Alignment.TopCenter) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8), verticalAlignment = Alignment.CenterVertically) {
                LargeButton(
                    text = stringResource(R.string.start_open_image),
                    icon = R.drawable.ic_add_photo_alternate,
                    onClick = actions.onOpenImageClick,
                    modifier = Modifier.weight(1f),
                    enabled = openReason == null,
                )
                if (state.takePhoto != null) {
                    SquareAction(
                        icon = R.drawable.ic_photo_camera,
                        label = stringResource(R.string.start_take_photo),
                        onClick = actions.onTakePhotoClick,
                        enabled = openReason == null,
                    )
                }
            }
            LargeButton(
                text = stringResource(R.string.start_paste_image),
                icon = R.drawable.ic_content_paste,
                onClick = actions.onPasteImageClick,
                tonal = true,
                enabled = openReason == null,
                refusal = pasteRefusal,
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
        PillToast(
            request = state.refused,
            text = { reason -> reason.text().takeIf { openReason == null } },
            onShow = actions.onRefusalShow,
            modifier = Modifier.aboveAnchor(toastGap),
        )
    }
}

/** Callbacks of the start screen, grouped so the screen and its previews stay readable. */
data class StartActions(
    val onAboutClick: () -> Unit = {},
    val onSettingsClick: () -> Unit = {},
    val onPasteImageClick: () -> Unit = {},
    val onOpenImageClick: () -> Unit = {},
    val onTakePhotoClick: () -> Unit = {},
    val onRefusalShow: () -> Unit = {},
    val onDraftClick: (DraftId) -> Unit = {},
    val onDeleteDraftClick: (DraftId) -> Unit = {},
    val onDraftSwipe: (DraftId) -> Unit = {},
    val onDeleteConfirm: () -> Unit = {},
    val onDeleteDismiss: () -> Unit = {},
    val onShareCrashReportClick: () -> Unit = {},
    val onDismissCrashReportClick: () -> Unit = {},
    val onUserMessageConsume: () -> Unit = {},
    val onUserMessageAction: () -> Unit = {},
)

@Composable
private fun StartHeader(
    onAboutClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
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
    private val open = StartUiState(pasteImage = Availability.Available, takePhoto = Availability.Available, drafts = emptyList())
    private val drafts =
        List(3) { index ->
            DraftRow.Restorable(
                id = DraftId("$index"),
                savedAt = 0,
                layerCount = index + 1,
                preview = DraftPreview(Document(ImageSize(1, 1)), DraftFiles("$index")),
                takenHere = index == 1,
            )
        }

    override val values =
        sequenceOf(
            open,
            StartUiState(drafts = emptyList()),
            open.copy(crashCard = true),
            open.copy(drafts = drafts),
            open.copy(drafts = drafts + DraftRow.Damaged(DraftId("damaged")), crashCard = true),
        ) + DeleteSubject.entries.map { open.copy(drafts = drafts, deleteAsked = it) }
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

/** From the header to what comes first below it. */
private val ContentTop = Layout.startContentTop - Sizes.statusBarInset - Sizes.bar
