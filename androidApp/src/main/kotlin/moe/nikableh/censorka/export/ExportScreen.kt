package moe.nikableh.censorka.export

import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.percentOf
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.MetadataKind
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
import moe.nikableh.censorka.ui.DockedBar
import moe.nikableh.censorka.ui.ExpandIcon
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ImageThumbnail
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.MessageEffect
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.PillToast
import moe.nikableh.censorka.ui.SquareAction
import moe.nikableh.censorka.ui.SwitchRow
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.aboveAnchor
import moe.nikableh.censorka.ui.barsAndCutout
import moe.nikableh.censorka.ui.dockedFill
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.ExportWork
import moe.nikableh.censorka.ui.export.PreviewImage
import moe.nikableh.censorka.ui.goesOnBelow
import moe.nikableh.censorka.ui.pageBottom
import moe.nikableh.censorka.ui.pageWidth
import moe.nikableh.censorka.ui.refusedBy
import moe.nikableh.censorka.ui.refusedIf
import moe.nikableh.censorka.ui.rememberOverButtons
import moe.nikableh.censorka.ui.shape
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

data class ExportActions(
    val onBack: () -> Unit = {},
    val onHomeClick: () -> Unit = {},
    val onPreviewClick: () -> Unit = {},
    val onKeepMetadataChange: (Boolean) -> Unit = {},
    val onMetadataRemovedToggle: () -> Unit = {},
    val onShowHiddenLayersClick: () -> Unit = {},
    val onFormatSelect: (ExportFormat) -> Unit = {},
    val onQualityChange: (Int) -> Unit = {},
    val onResizeClick: () -> Unit = {},
    val resize: ResizeActions = ResizeActions(),
    val onSaveClick: () -> Unit = {},
    val onShareClick: () -> Unit = {},
    val onCopyClick: () -> Unit = {},
    val onUserMessageShown: () -> Unit = {},
    val onUserMessageAction: () -> Unit = {},
)

/**
 * Frame 13 and its states 26, 30 and 47. The back bar and the actions stay put while the rest scrolls, so two
 * warnings and a long language never squeeze anything. [thumbnail] is the redacted image for the file card, and [result]
 * is the file Save copy would write now.
 */
@Composable
fun ExportScreen(
    state: ExportUiState,
    thumbnail: ImageBitmap?,
    actions: ExportActions,
    modifier: Modifier = Modifier,
    result: PreviewImage = PreviewImage.Encoding,
) {
    val snackbar = remember { SnackbarHostState() }
    val ready = state as? ExportUiState.Ready
    val over = rememberOverButtons()
    val refusal = rememberExportRefusal(ready)
    val scroll = rememberScrollState()
    MessageEffect(
        message = ready?.userMessage,
        hostState = snackbar,
        onConsume = actions.onUserMessageShown,
        onAction = actions.onUserMessageAction,
    )
    // A Surface rather than a background, so text outside the cards takes onBackground in both themes
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                ExportHeader(
                    state = ready,
                    actions = actions,
                    refusal = refusal,
                    modifier =
                        Modifier
                            .background(dockedFill(scroll.canScrollBackward))
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .pageWidth(WindowInsets.barsAndCutout)
                            .padding(start = Layout.screenMargin, end = Layout.screenMargin, bottom = Spacing.s8),
                )
                when (state) {
                    // Reading the draft takes a moment, and the header alone avoids a flash of an empty page
                    ExportUiState.Loading -> {}

                    is ExportUiState.Failed -> {
                        Text(
                            text = stringResource(R.string.editor_failed_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Layout.screenMargin, vertical = Spacing.s6),
                        )
                    }

                    is ExportUiState.Ready -> {
                        ExportContent(state, thumbnail, result, actions, scroll, Modifier.weight(1f))
                        DockedBar(scrolledUnder = scroll.goesOnBelow) {
                            ExportActionRow(state, actions, refusal, toastGap = over.toastGap, onHeightChange = { over.buttonsHeight = it })
                        }
                    }
                }
            }
            MessageHost(
                hostState = snackbar,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.pageBottom)
                        .pageWidth(WindowInsets.barsAndCutout)
                        .onSizeChanged { over.messageHeight = it.height },
                bottomOffset = over.messageOffset,
                sideMargin = Layout.screenMargin,
            )
        }
    }
    ready?.resizeDialog?.let { ResizeDialog(it, actions.resize) }
}

/** The frames' 48 dp round back button beside the large title, and Home at the end once the draft is read. */
@Composable
private fun ExportHeader(
    state: ExportUiState.Ready?,
    actions: ExportActions,
    refusal: ExportRefusal,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(Sizes.controlLarge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        HeaderButton(icon = R.drawable.ic_arrow_back, label = stringResource(R.string.export_back), onClick = actions.onBack)
        Text(
            text = stringResource(R.string.export_title),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (state != null) {
            HeaderButton(
                icon = R.drawable.ic_home,
                label = stringResource(R.string.export_home),
                onClick = if (state.home.isAvailable) actions.onHomeClick else refusal.onRefusedClick,
                refusal = refusal.drawn,
            )
        }
    }
}

/** 48 dp and round on `surfaceContainer`. With a [refusal] it draws greyed but still takes the tap. */
@Composable
private fun HeaderButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    refusal: String? = null,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(Sizes.controlLarge).semantics { contentDescription = label }.refusedBy(refusal),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (refusal == null) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.large))
        }
    }
}

@Composable
private fun ExportContent(
    state: ExportUiState.Ready,
    thumbnail: ImageBitmap?,
    result: PreviewImage,
    actions: ExportActions,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .pageWidth(WindowInsets.barsAndCutout)
                .padding(start = Layout.screenMargin, end = Layout.screenMargin, top = Spacing.s6, bottom = Spacing.s2),
        verticalArrangement = Arrangement.spacedBy(Spacing.s14),
    ) {
        if (state.hiddenLayerCount > 0) {
            WarningBanner(
                text = pluralStringResource(R.plurals.export_hidden_layers, state.hiddenLayerCount, state.hiddenLayerCount),
                action = stringResource(R.string.export_show),
                onAction = actions.onShowHiddenLayersClick,
            )
        }
        FileCard(state, thumbnail, result, actions.onPreviewClick)
        FormatChoice(state.format, actions.onFormatSelect)
        state.quality?.let { quality -> QualitySlider(state.format, quality, actions.onQualityChange) }
        ResizeRow(state, result, actions.onResizeClick)
        MetadataGroup(state, actions)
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
    result: PreviewImage,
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
            ImageThumbnail(
                thumbnail = thumbnail,
                modifier =
                    Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .clickable(
                            onClickLabel = stringResource(R.string.export_preview_row),
                            role = Role.Button,
                            onClick = onPreviewClick,
                        ).semantics { contentDescription = thumbnailLabel },
            )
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
                Text(
                    text = fileSizeText(state, result),
                    style = compact,
                    color = if (result is PreviewImage.Failed) MaterialTheme.colorScheme.error else muted,
                )
                Text(text = stringResource(R.string.export_file_detail), style = compact, color = muted)
            }
        }
        ListRow(
            title = stringResource(R.string.export_preview_row),
            position = GroupPosition.Last,
            leadingIcon = R.drawable.ic_open_in_full,
            outerRadius = Radii.panel,
            interactionModifier = Modifier.clickable(onClick = onPreviewClick),
        ) {
            TrailingIcon(R.drawable.ic_chevron_right)
        }
    }
}

/** The size in pixels and the file size. The first is known at once, unless a file size limit still has to find it. */
@Composable
private fun fileSizeText(
    state: ExportUiState.Ready,
    result: PreviewImage,
): String =
    when (result) {
        PreviewImage.Encoding -> {
            if (state.maxKilobytes == null) {
                stringResource(R.string.export_file_size, state.size.text(), "…")
            } else {
                stringResource(R.string.export_finding_size)
            }
        }

        is PreviewImage.Failed -> {
            result.reason.text()
        }

        is PreviewImage.Ready -> {
            stringResource(
                R.string.export_file_size,
                ImageSize(result.width, result.height).text(),
                Formatter.formatShortFileSize(LocalContext.current, result.bytes),
            )
        }
    }

/** Opens the Resize dialog, and says what it holds. */
@Composable
private fun ResizeRow(
    state: ExportUiState.Ready,
    result: PreviewImage,
    onClick: () -> Unit,
) {
    val limit = state.maxKilobytes
    val percent = state.size.percentOf(state.imageSize)
    val choice =
        when {
            limit != null -> stringResource(R.string.resize_up_to, limit)
            state.size == state.imageSize -> stringResource(R.string.resize_original)
            percent != null -> stringResource(R.string.resize_percent, percent)
            else -> stringResource(R.string.resize_stretched)
        }
    val size = if (limit == null) state.size else (result as? PreviewImage.Ready)?.run { ImageSize(width, height) }
    ListRow(
        title = stringResource(R.string.export_resize),
        position = GroupPosition.Single,
        supporting = if (size == null) choice else stringResource(R.string.resize_summary, choice, size.text()),
        leadingIcon = R.drawable.ic_resize,
        outerRadius = Radii.panel,
        interactionModifier = Modifier.clickable(onClick = onClick),
    ) {
        TrailingIcon(R.drawable.ic_chevron_right)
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

/** The switch that keeps the photo's metadata, and what goes either way. */
@Composable
private fun MetadataGroup(
    state: ExportUiState.Ready,
    actions: ExportActions,
) {
    val refusal = (state.metadataSwitch as? Availability.Unavailable)?.reason?.text()
    val hidden = if (state.metadata.locationHidden) stringResource(R.string.export_location_hidden) else null
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
        SwitchRow(
            title = stringResource(R.string.export_keep_metadata),
            checked = state.keepMetadata,
            onCheckedChange = actions.onKeepMetadataChange,
            position = GroupPosition.First,
            supporting = listOfNotNull(refusal ?: state.metadata.kinds.listed(), hidden).joinToString("\n"),
            enabled = refusal == null,
            outerRadius = Radii.panel,
        )
        RemovedCard(removedLines(state), state.metadataRemovedOpen, actions.onMetadataRemovedToggle)
    }
}

/** "Location, dates and times", in one order whatever the photo has. */
@Composable
private fun Set<MetadataKind>.listed(): String =
    sorted()
        .map {
            stringResource(
                when (it) {
                    MetadataKind.Location -> R.string.export_metadata_location
                    MetadataKind.Dates -> R.string.export_metadata_dates
                    MetadataKind.Camera -> R.string.export_metadata_device
                    MetadataKind.Author -> R.string.export_metadata_author
                    MetadataKind.Other -> R.string.export_metadata_other
                },
            )
        }.mapIndexed { i, name -> if (i == 0) name else name.replaceFirstChar(Char::lowercase) }
        .joinToString()

/** One line of What is removed. Keep metadata crosses out what it [kept]. */
private class RemovedLine(
    val text: String,
    val kept: Boolean = false,
)

@Composable
private fun removedLines(state: ExportUiState.Ready): List<RemovedLine> =
    buildList {
        val keep = state.keepMetadata
        // A location Android removed is not in the copy either way
        add(RemovedLine(stringResource(R.string.export_metadata_location), kept = keep && !state.metadata.locationHidden))
        add(RemovedLine(stringResource(R.string.export_metadata_device), kept = keep))
        add(RemovedLine(stringResource(R.string.export_metadata_dates), kept = keep))
        add(RemovedLine(stringResource(R.string.export_removed_thumbnail)))
        add(RemovedLine(stringResource(R.string.export_removed_xmp), kept = keep))
        add(RemovedLine(stringResource(R.string.export_removed_maker_notes), kept = keep))
        add(RemovedLine(stringResource(R.string.export_removed_credentials)))
        add(RemovedLine(stringResource(R.string.export_removed_file_name), kept = keep))
        if (keep && state.format in state.metadata.losingFormats) {
            add(RemovedLine(stringResource(R.string.export_removed_unfit, state.format.label())))
        }
        add(RemovedLine(stringResource(if (state.format.holdsHdr) R.string.export_removed_depth else R.string.export_removed_hdr)))
    }

/** What export drops, folded to its title until opened. The arrow turns as it opens. */
@Composable
private fun RemovedCard(
    lines: List<RemovedLine>,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(GroupPosition.Last.shape(Radii.panel))
                .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        ListRow(
            title = stringResource(R.string.export_metadata_removed),
            position = GroupPosition.Last,
            leadingIcon = R.drawable.ic_verified_user,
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
            ExpandIcon(open, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(visible = open, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s16, bottom = Spacing.s16),
                verticalArrangement = Arrangement.spacedBy(Spacing.s10),
            ) {
                Column {
                    lines.dropLast(1).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
                            pair.forEach { RemovedItem(it, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    // The longest item takes the whole row, as the frames draw it
                    RemovedItem(lines.last(), Modifier.fillMaxWidth())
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

@Composable
private fun RemovedItem(
    line: RemovedLine,
    modifier: Modifier = Modifier,
) {
    val muted = CensorkaTheme.colors.onSurfaceMuted
    val keptState = stringResource(R.string.export_metadata_kept)
    val style = MaterialTheme.typography.bodyMedium
    // The bullet centres on the first line, so an item that wraps in Russian keeps it beside its first word
    val bulletTop = with(LocalDensity.current) { (style.lineHeight.toDp() - ComponentSizes.bullet) / 2 }
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        Box(
            Modifier
                .padding(top = bulletTop)
                .size(ComponentSizes.bullet)
                .background(if (line.kept) muted else MaterialTheme.colorScheme.primary, CensorkaTheme.extras.glyph),
        )
        Text(
            text = line.text,
            style = style,
            color = if (line.kept) muted else MaterialTheme.colorScheme.onSurfaceVariant,
            textDecoration = if (line.kept) TextDecoration.LineThrough else null,
            // A screen reader does not say that a text is crossed out
            modifier = if (line.kept) Modifier.semantics { stateDescription = keptState } else Modifier,
        )
    }
}

/** Why the export buttons and Home refuse, for as long as an export runs. */
private class ExportRefusal(
    val reason: String?,
    /** The reason once the buttons draw greyed for it. */
    val drawn: String?,
    /** Counts up each time the toast has to show. */
    val shows: Int,
    val onRefusedClick: () -> Unit,
)

/**
 * An export that ends within [RUNNING_SHOWS_AFTER_MILLIS] changes nothing on screen, since the file is often ready from
 * the preview and the buttons would only flash. A tap on a refused button shows the toast at once.
 */
@Composable
private fun rememberExportRefusal(state: ExportUiState.Ready?): ExportRefusal {
    val reason =
        listOfNotNull(state?.save, state?.share, state?.copy, state?.home)
            .firstNotNullOfOrNull { (it as? Availability.Unavailable)?.reason }
            ?.text()
    var shows by remember { mutableIntStateOf(0) }
    var outlasted by remember { mutableStateOf(false) }
    LaunchedEffect(reason != null) {
        outlasted = false
        if (reason != null) {
            delay(RUNNING_SHOWS_AFTER_MILLIS)
            outlasted = true
            shows++
        }
    }
    return ExportRefusal(reason, drawn = reason.takeIf { outlasted }, shows = shows, onRefusedClick = { shows++ })
}

/**
 * Save copy, then Share and Copy. When they cannot run, they draw greyed and a toast above the row says why, so the row
 * keeps its place while an export runs. The toast also answers for Home in the header.
 */
@Composable
private fun ExportActionRow(
    state: ExportUiState.Ready,
    actions: ExportActions,
    refusal: ExportRefusal,
    toastGap: Dp,
    onHeightChange: (Int) -> Unit,
) {
    val working = state.working.takeIf { refusal.drawn != null }
    Box(
        modifier = Modifier.padding(horizontal = Layout.screenMargin),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            modifier = Modifier.onSizeChanged { onHeightChange(it.height) },
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
        ) {
            SaveButton(
                text = stringResource(R.string.export_save_copy),
                onClick = if (state.save.isAvailable) actions.onSaveClick else refusal.onRefusedClick,
                working = working == ExportWork.Saving,
                refusal = refusal.drawn,
                modifier = Modifier.weight(1f),
            )
            SquareAction(
                icon = R.drawable.ic_share,
                label = stringResource(R.string.export_share),
                onClick = if (state.share.isAvailable) actions.onShareClick else refusal.onRefusedClick,
                working = working == ExportWork.Sharing,
                refusal = refusal.drawn,
            )
            SquareAction(
                icon = R.drawable.ic_content_copy,
                label = stringResource(R.string.export_copy),
                onClick = if (state.copy.isAvailable) actions.onCopyClick else refusal.onRefusedClick,
                working = working == ExportWork.Copying,
                refusal = refusal.drawn,
            )
        }
        PillToast(text = refusal.reason, shows = refusal.shows, modifier = Modifier.aboveAnchor(toastGap))
    }
}

/** `components.buttonLarge` with the download icon, which turns into progress while the save runs. */
@Composable
private fun SaveButton(
    text: String,
    onClick: () -> Unit,
    working: Boolean,
    refusal: String?,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = Sizes.row).refusedBy(refusal),
        colors = ButtonDefaults.buttonColors().refusedIf(refusal != null),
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

private const val MAX_QUALITY = 100f

private const val RUNNING_SHOWS_AFTER_MILLIS = 300L
