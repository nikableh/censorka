package moe.nikableh.censorka.export

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.editor.SegmentedRow
import moe.nikableh.censorka.editor.SheetSlider
import moe.nikableh.censorka.editor.ValueLabel
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.LeadingIcon
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.ExportWork
import moe.nikableh.censorka.ui.pageWidth
import moe.nikableh.censorka.ui.shape
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

data class ExportActions(
    val onBack: () -> Unit = {},
    val onPreviewClick: () -> Unit = {},
    val onAlwaysRemovedToggle: () -> Unit = {},
    val onShowHiddenLayersClick: () -> Unit = {},
    val onReviewTemplateLayersClick: () -> Unit = {},
    val onFormatSelect: (ExportFormat) -> Unit = {},
    val onQualityChange: (Int) -> Unit = {},
    val onSaveClick: () -> Unit = {},
    val onShareClick: () -> Unit = {},
    val onCopyClick: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
    val onUserMessageAction: () -> Unit = {},
)

/**
 * Frame 13 and its states 26, 30 and 47. The back bar and the actions stay put while the rest scrolls, so two
 * warnings and a long language never squeeze anything. [thumbnail] is the redacted image for the file card.
 */
@Composable
fun ExportScreen(
    state: ExportUiState,
    thumbnail: ImageBitmap?,
    actions: ExportActions,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? ExportUiState.Ready
    MessageEffect(
        message = ready?.userMessage,
        hostState = snackbar,
        onConsume = actions.onUserMessageShown,
        onAction = actions.onUserMessageAction,
    )
    // A Surface rather than a background, so text outside the cards takes onBackground in both themes
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
                ExportHeader(
                    onBack = actions.onBack,
                    modifier = Modifier.pageWidth(WindowInsets.barsAndCutout).padding(horizontal = Layout.screenMargin),
                )
                when (state) {
                    // Reading the draft takes a moment, and the header alone avoids a flash of an empty page
                    ExportUiState.Loading -> {}

                    is ExportUiState.Failed -> {
                        Text(
                            text = stringResource(R.string.editor_failed_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Layout.screenMargin, vertical = Spacing.s14),
                        )
                    }

                    is ExportUiState.Ready -> {
                        ExportContent(state, thumbnail, actions, Modifier.weight(1f))
                        ExportActionRow(state, actions)
                    }
                }
            }
            MessageHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

/** The frames' 48 dp round back button on `surfaceContainer`, beside the large title. */
@Composable
private fun ExportHeader(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(Sizes.controlLarge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        val label = stringResource(R.string.export_back)
        Surface(
            onClick = onBack,
            modifier = Modifier.size(Sizes.controlLarge).semantics { contentDescription = label },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null, modifier = Modifier.size(IconSizes.large))
            }
        }
        Text(
            text = stringResource(R.string.export_title),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun ExportContent(
    state: ExportUiState.Ready,
    thumbnail: ImageBitmap?,
    actions: ExportActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .pageWidth(WindowInsets.barsAndCutout)
                .padding(start = Layout.screenMargin, end = Layout.screenMargin, top = Spacing.s14, bottom = Spacing.s14),
        verticalArrangement = Arrangement.spacedBy(Spacing.s14),
    ) {
        if (state.hiddenLayerCount > 0) {
            WarningBanner(
                text = pluralStringResource(R.plurals.export_hidden_layers, state.hiddenLayerCount, state.hiddenLayerCount),
                action = stringResource(R.string.export_show),
                onAction = actions.onShowHiddenLayersClick,
            )
        }
        if (state.reviewLayerCount > 0) {
            WarningBanner(
                text = pluralStringResource(R.plurals.export_review_layers, state.reviewLayerCount, state.reviewLayerCount),
                action = stringResource(R.string.export_review),
                onAction = actions.onReviewTemplateLayersClick,
            )
        }
        FileCard(state, thumbnail, actions.onPreviewClick)
        FormatChoice(state.format, actions.onFormatSelect)
        state.quality?.let { quality -> QualitySlider(state.format, quality, actions.onQualityChange) }
        AlwaysRemovedCard(state.alwaysRemovedOpen, actions.onAlwaysRemovedToggle)
    }
}

/** `components.banner` in its warning variant, with a filled button in the banner's ink. */
@Composable
private fun WarningBanner(
    text: String,
    action: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = Spacing.s16, top = Spacing.s14, end = Spacing.s8, bottom = Spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(IconSizes.large))
            Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Button(
                onClick = onAction,
                modifier = Modifier.heightIn(min = Sizes.control),
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onErrorContainer,
                        contentColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                contentPadding = PaddingValues(horizontal = Spacing.s14),
            ) {
                Text(text = action, style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}

/** The thumbnail and the name the file saves as, then the row that opens the full screen preview, as Settings groups rows. */
@Composable
private fun FileCard(
    state: ExportUiState.Ready,
    thumbnail: ImageBitmap?,
    onPreviewClick: () -> Unit,
) {
    val thumbnailLabel = stringResource(R.string.export_thumbnail_label)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(GroupPosition.First.shape(Radii.panel))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = Spacing.s14, top = Spacing.s14, end = Spacing.s16, bottom = Spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(width = ComponentSizes.exportThumbnailWidth, height = ComponentSizes.exportThumbnailHeight)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(
                            onClickLabel = stringResource(R.string.export_preview_row),
                            role = Role.Button,
                            onClick = onPreviewClick,
                        ).semantics { contentDescription = thumbnailLabel },
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s4)) {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                val compact = CensorkaTheme.extras.bodyCompact
                Text(text = stringResource(R.string.export_saves_as), style = compact, color = muted)
                Text(
                    text = state.fileName,
                    style = CensorkaTheme.extras.monoLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(text = stringResource(R.string.export_file_detail), style = compact, color = muted)
            }
        }
        ListRow(
            title = stringResource(R.string.export_preview_row),
            position = GroupPosition.Last,
            leading = { LeadingIcon(R.drawable.ic_open_in_full) },
            outerRadius = Radii.panel,
            interactionModifier = Modifier.clickable(onClick = onPreviewClick),
        ) {
            TrailingIcon(R.drawable.ic_chevron_right)
        }
    }
}

@Composable
private fun FormatChoice(
    selected: ExportFormat,
    onSelect: (ExportFormat) -> Unit,
) {
    val formats = ExportFormat.entries
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        Text(
            text = stringResource(R.string.export_format),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SegmentedRow(
            options = formats.map { it.label() },
            selected = formats.indexOf(selected),
            onSelect = { onSelect(formats[it]) },
        )
    }
}

@Composable
private fun QualitySlider(
    format: ExportFormat,
    quality: Int,
    onChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s6)) {
        ValueLabel(label = stringResource(R.string.export_quality), value = "$quality")
        SheetSlider(
            value = quality / MAX_QUALITY,
            onValueChange = { onChange((it * MAX_QUALITY).roundToInt()) },
            label = stringResource(R.string.export_quality_label, format.label()),
        )
    }
}

/** The items Always removed lists. The summary names the first [removedSummaryNames] by shorter names and counts the rest. */
private val removedItems =
    listOf(
        R.string.export_removed_location,
        R.string.export_removed_device,
        R.string.export_removed_dates,
        R.string.export_removed_thumbnail,
        R.string.export_removed_xmp,
        R.string.export_removed_maker_notes,
        R.string.export_removed_credentials,
        R.string.export_removed_file_name,
        R.string.export_removed_hdr,
    )

private val removedSummaryNames =
    listOf(
        R.string.export_removed_summary_location,
        R.string.export_removed_summary_camera,
        R.string.export_removed_summary_dates,
    )

/** What export always drops, folded to one line of it until opened. The chevron turns as it opens. */
@Composable
private fun AlwaysRemovedCard(
    open: Boolean,
    onToggle: () -> Unit,
) {
    val turn by animateFloatAsState(if (open) HALF_TURN else 0f, label = "chevron")
    val more = removedItems.size - removedSummaryNames.size
    val summary =
        pluralStringResource(
            R.plurals.export_removed_summary,
            more,
            removedSummaryNames.map { stringResource(it) }.joinToString(", "),
            more,
        )
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(GroupPosition.Single.shape(Radii.panel))
                .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        ListRow(
            title = stringResource(R.string.export_always_removed),
            position = GroupPosition.Single,
            supporting = summary.takeUnless { open },
            supportingStyle = MaterialTheme.typography.bodyMedium,
            titleStyle = MaterialTheme.typography.titleMedium,
            leading = { LeadingIcon(R.drawable.ic_verified_user, tint = MaterialTheme.colorScheme.primary) },
            minHeight = Sizes.rowTwoLine,
            outerRadius = Radii.panel,
            interactionModifier =
                Modifier
                    .clickable(onClick = onToggle)
                    .semantics {
                        heading()
                        stateDescription = state
                        if (open) {
                            collapse {
                                onToggle()
                                true
                            }
                        } else {
                            expand {
                                onToggle()
                                true
                            }
                        }
                    },
        ) {
            TrailingIcon(R.drawable.ic_expand_more, size = IconSizes.large, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(visible = open, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s16, bottom = Spacing.s16),
                verticalArrangement = Arrangement.spacedBy(Spacing.s10),
            ) {
                Column {
                    removedItems.dropLast(1).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
                            pair.forEach { RemovedItem(it, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    // The longest item takes the whole row, as the frames draw it
                    RemovedItem(removedItems.last(), Modifier.fillMaxWidth())
                }
                Text(
                    text = stringResource(R.string.export_srgb),
                    style = CensorkaTheme.extras.bodyCompact,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private const val HALF_TURN = 180f

@Composable
private fun RemovedItem(
    text: Int,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.bodyMedium
    // The bullet centres on the first line, so an item that wraps in Russian keeps it beside its first word
    val bulletTop = with(LocalDensity.current) { (style.lineHeight.toDp() - ComponentSizes.bullet) / 2 }
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        Box(
            Modifier
                .padding(top = bulletTop)
                .size(ComponentSizes.bullet)
                .background(MaterialTheme.colorScheme.primary, CensorkaTheme.extras.glyph),
        )
        Text(text = stringResource(text), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Save copy, then Share and Copy. When they cannot run, they draw greyed and a toast above the row says why, so the row
 * keeps its place while an export runs. The toast shows when the refusal starts and again on a tap on a greyed button.
 */
@Composable
private fun ExportActionRow(
    state: ExportUiState.Ready,
    actions: ExportActions,
) {
    val refused =
        listOf(state.save, state.share, state.copy).firstNotNullOfOrNull { (it as? Availability.Unavailable)?.reason }?.text()
    // Each show restarts the timer, so a tap while the toast is up keeps it up for the full time
    var shown by remember { mutableIntStateOf(0) }
    var toastVisible by remember { mutableStateOf(false) }
    LaunchedEffect(refused != null) { if (refused != null) shown++ }
    LaunchedEffect(shown, refused) {
        toastVisible = refused != null && shown > 0
        if (toastVisible) {
            delay(TOAST_MILLIS)
            toastVisible = false
        }
    }
    val onRefusedClick: () -> Unit = { shown++ }
    Box(
        modifier =
            Modifier
                .pageWidth(WindowInsets.barsAndCutout)
                .windowInsetsPadding(
                    WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).union(WindowInsets(bottom = Sizes.bottomInset)),
                ).padding(horizontal = Layout.screenMargin),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            SaveButton(
                text = stringResource(R.string.export_save_copy),
                availability = state.save,
                working = state.working == ExportWork.Saving,
                onClick = actions.onSaveClick,
                onRefusedClick = onRefusedClick,
                modifier = Modifier.weight(1f),
            )
            SquareAction(
                icon = R.drawable.ic_share,
                label = stringResource(R.string.export_share),
                availability = state.share,
                working = state.working == ExportWork.Sharing,
                onClick = actions.onShareClick,
                onRefusedClick = onRefusedClick,
            )
            SquareAction(
                icon = R.drawable.ic_content_copy,
                label = stringResource(R.string.export_copy),
                availability = state.copy,
                working = state.working == ExportWork.Copying,
                onClick = actions.onCopyClick,
                onRefusedClick = onRefusedClick,
            )
        }
        ReasonToast(text = refused, visible = toastVisible, modifier = Modifier.aboveAnchor(Spacing.s12))
    }
}

/** A toast in the platform's look, drawn by the screen so it can sit above the actions instead of over them. */
@Composable
private fun ReasonToast(
    text: String?,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    // The last text stays while the toast fades out after the reason has gone
    var last by remember { mutableStateOf(text) }
    if (text != null) last = text
    AnimatedVisibility(visible = visible && last != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                text = last.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = Spacing.s16, vertical = Spacing.s10),
            )
        }
    }
}

/** Takes no height from its parent and draws [gap] above the parent's top edge. */
private fun Modifier.aboveAnchor(gap: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(placeable.width, 0) { placeable.place(0, -placeable.height - gap.roundToPx()) }
    }

/** `components.buttonLarge` with the download icon, which turns into progress while the save runs. */
@Composable
private fun SaveButton(
    text: String,
    availability: Availability,
    working: Boolean,
    onClick: () -> Unit,
    onRefusedClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    // Enabled to the touch either way, so a tap on a refused one can say why
    val colors =
        ButtonDefaults.buttonColors().let {
            if (reason == null) it else it.copy(containerColor = it.disabledContainerColor, contentColor = it.disabledContentColor)
        }
    Button(
        onClick = if (reason == null) onClick else onRefusedClick,
        modifier = modifier.heightIn(min = Sizes.row).refusedBy(reason),
        colors = colors,
        shape = CircleShape,
        contentPadding = PaddingValues(start = Spacing.s20, end = Spacing.s24),
    ) {
        if (working) {
            CircularProgressIndicator(
                modifier = Modifier.size(IconSizes.large),
                color = LocalContentColor.current,
                strokeWidth = Strokes.regular,
            )
        } else {
            Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(IconSizes.large))
        }
        Spacer(Modifier.width(Spacing.s8))
        Text(text = text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** `components.squareAction`: Share and Copy next to Save copy. */
@Composable
private fun SquareAction(
    @DrawableRes icon: Int,
    label: String,
    availability: Availability,
    working: Boolean,
    onClick: () -> Unit,
    onRefusedClick: () -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    Surface(
        onClick = if (reason == null) onClick else onRefusedClick,
        modifier =
            Modifier
                .size(Sizes.row)
                .semantics { contentDescription = label }
                .refusedBy(reason),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (reason == null) MaterialTheme.colorScheme.onSecondaryContainer else CensorkaTheme.colors.onSurfaceDisabled,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (working) {
                CircularProgressIndicator(
                    modifier = Modifier.size(IconSizes.large),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    strokeWidth = Strokes.regular,
                )
            } else {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.large))
            }
        }
    }
}

/** A refused action reads as such to TalkBack, with its reason, while it still takes the tap that shows the reason. */
private fun Modifier.refusedBy(reason: String?): Modifier = if (reason == null) this else semantics { stateDescription = reason }

private const val MAX_QUALITY = 100f

/** As long as the platform's short toast. */
private const val TOAST_MILLIS = 2000L
