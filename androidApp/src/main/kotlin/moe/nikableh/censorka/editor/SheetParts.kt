package moe.nikableh.censorka.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.PaletteColour
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.barsAndCutout

/**
 * `components.sheet`: the editor's bottom sheets, over the image with no scrim. The sheet is its own window, so it
 * hosts [snackbar] itself when a message has to stay tappable. The message goes under the content, which may be too
 * short to hold it without losing the title.
 *
 * [inPanel] fills the side panel of a wide window instead. There is no handle to drag down there, so a [closable] one
 * gets a close button.
 *
 * [footer] stays at the sheet's bottom edge while the content above it scrolls or changes height. A panel hangs from its
 * top edge and draws no footer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState? = null,
    inPanel: Boolean = false,
    closable: Boolean = true,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (inPanel) {
        SidePanel(modifier = modifier, onClose = if (closable) onDismiss else null) {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = Spacing.s20, end = Spacing.s20, bottom = Sizes.bottomInset),
                content = content,
            )
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Radii.extraLargeIncreased, topEnd = Radii.extraLargeIncreased),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = Color.Transparent,
        tonalElevation = Elevations.none,
        dragHandle = { SheetHandle() },
    ) {
        val showsMessage = snackbar?.currentSnackbarData != null
        val bottomInset = if (showsMessage) Spacing.s14 else Sizes.bottomInset
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = Spacing.s20, end = Spacing.s20, bottom = if (footer == null) bottomInset else Spacing.s0),
            content = content,
        )
        if (footer != null) {
            Column(Modifier.padding(start = Spacing.s20, end = Spacing.s20, bottom = bottomInset), content = footer)
        }
        if (snackbar != null && showsMessage) MessageHost(snackbar, bottomOffset = Sizes.bottomInset)
    }
}

/** The panel at the right of a wide window, in the sheets' colour and corners. */
@Composable
fun SidePanel(
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxHeight(),
        shape = RoundedCornerShape(topStart = Radii.extraLargeIncreased, bottomStart = Radii.extraLargeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .windowInsetsPadding(
                        WindowInsets.barsAndCutout.only(WindowInsetsSides.Vertical + WindowInsetsSides.Right),
                    ).width(Layout.sidePanelWidth)
                    .padding(top = if (onClose == null) Spacing.s20 else Spacing.s8),
        ) {
            if (onClose != null) {
                Box(Modifier.align(Alignment.End).padding(end = Spacing.s8)) {
                    EditorIconButton(icon = R.drawable.ic_close, label = stringResource(R.string.action_close), onClick = onClose)
                }
            }
            content()
        }
    }
}

@Composable
fun SheetTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmallEmphasized,
        modifier = modifier.semantics { heading() },
    )
}

/** A label with its value at the end, as "Strength 60%" and "Colour Black, #000000" in frames 3 and 32. */
@Composable
fun ValueLabel(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        val labelStyle = MaterialTheme.typography.labelLarge
        Text(
            text = label,
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            // The frames set the value in mono at the label's weight
            Text(
                text = value,
                style = CensorkaTheme.extras.monoMedium.copy(fontWeight = labelStyle.fontWeight),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** `components.slider`, which is Material 3's own slider at these tokens. */
@Composable
fun SheetSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(Sizes.control).semantics { contentDescription = label },
    )
}

/**
 * `components.segmented`: connected buttons with small inner corners, where the selected one turns fully round.
 */
@Composable
fun SegmentedRow(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val padding = with(density) { (Spacing.s14 * 2).roundToPx() }
        val gap = with(density) { Spacing.s2.roundToPx() }
        val needed =
            options.sumOf { measurer.measure(it, style, maxLines = 1).size.width + padding } + gap * (options.size - 1)
        // A long language gets two rows of two rather than labels cut short
        val rows = if (needed > constraints.maxWidth && options.size > 2) options.chunked(2) else listOf(options)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            var start = 0
            rows.forEach { row ->
                val first = start
                SegmentedGroup(row, selected - first, { onSelect(first + it) }, enabled)
                start += row.size
            }
        }
    }
}

@Composable
private fun SegmentedGroup(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s2)) {
        options.forEachIndexed { index, option ->
            val on = index == selected
            val inner = Radii.small
            val outer = Sizes.controlLarge / 2
            val shape =
                when {
                    on -> {
                        CircleShape
                    }

                    index == 0 -> {
                        RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                    }

                    index == options.lastIndex -> {
                        RoundedCornerShape(
                            topStart = inner,
                            bottomStart = inner,
                            topEnd = outer,
                            bottomEnd = outer,
                        )
                    }

                    else -> {
                        RoundedCornerShape(inner)
                    }
                }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(Sizes.controlLarge)
                        .clip(shape)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .selectable(selected = on, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    style = MaterialTheme.typography.labelLarge,
                    color =
                        when {
                            !enabled -> CensorkaTheme.colors.onSurfaceDisabled
                            on -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Spacing.s4),
                )
            }
        }
    }
}

/**
 * Frame 32's colour row: black, white and grey, the recent colours, then custom colour and the eyedropper. The
 * selected swatch shrinks inside a primary ring and carries a check. Settings has no image to pick from, so there
 * [onEyedropperClick] is null and the button is left out.
 */
@Composable
fun ColourRow(
    selectedRgb: Int?,
    recentColours: List<Int>,
    onColourSelect: (Int) -> Unit,
    onCustomClick: () -> Unit,
    onEyedropperClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PaletteColour.entries.forEach { colour ->
            Swatch(colour.rgb, colour.displayName(), colour.rgb == selectedRgb, enabled) { onColourSelect(colour.rgb) }
        }
        recentColours.forEach { rgb ->
            Swatch(rgb, stringResource(R.string.colour_recent, rgb), rgb == selectedRgb, enabled) { onColourSelect(rgb) }
        }
        RowIconButton(R.drawable.ic_add, stringResource(R.string.colour_custom), enabled, onCustomClick)
        if (onEyedropperClick != null) {
            RowIconButton(R.drawable.ic_colorize, stringResource(R.string.colour_pick), enabled, onEyedropperClick)
        }
    }
}

@Composable
private fun Swatch(
    rgb: Int,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colour = Color(OPAQUE or rgb)
    Box(
        modifier =
            Modifier
                .size(Sizes.controlLarge)
                .clip(CircleShape)
                .then(if (selected) Modifier.border(Strokes.thick, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(if (selected) ComponentSizes.swatchSelectedDot else ComponentSizes.swatchDot)
                    .background(colour, CircleShape)
                    .border(Strokes.hairline, MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                val overlay = CensorkaTheme.colors.overlay
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = if (colour.luminance() > LIGHT_SWATCH) overlay.ink else overlay.paper,
                    modifier = Modifier.size(IconSizes.small),
                )
            }
        }
    }
}

/** The round 48 dp buttons at the end of the colour row. */
@Composable
private fun RowIconButton(
    icon: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(Sizes.controlLarge).semantics { contentDescription = label },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
        }
    }
}

/** The switch row at the bottom of frame 4. */
@Composable
fun SwitchRow(
    title: String,
    supporting: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .height(Sizes.bar)
                // Surface clips its content, not the press highlight of a modifier outside it
                .clip(MaterialTheme.shapes.largeIncreased)
                .semantics(mergeDescendants = true) {}
                .selectable(selected = checked, role = Role.Switch, onClick = onToggle),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(text = supporting, style = CensorkaTheme.extras.bodyCompact, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

/** A plain reason under a control that cannot run, as the UI state contract asks. */
@Composable
fun ReasonText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = modifier)
}

/** The tonal banner of frame 3, `components.banner` in its info variant. */
@Composable
fun InfoBanner(
    text: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = Spacing.s16, top = Spacing.s14, end = Spacing.s8, bottom = Spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Icon(painterResource(R.drawable.ic_info_outline), contentDescription = null, modifier = Modifier.size(IconSizes.large))
            Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(
                onClick = onAction,
                modifier = Modifier.height(Sizes.control),
                contentPadding = PaddingValues(horizontal = Spacing.s12),
            ) {
                Text(
                    text = action,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
fun PaletteColour.displayName(): String =
    stringResource(
        when (this) {
            PaletteColour.Black -> R.string.palette_black
            PaletteColour.White -> R.string.palette_white
            PaletteColour.Grey -> R.string.palette_grey
        },
    )

/** "Black, #000000" for a palette colour and "#1C2B3A" for any other, as frame 32's colour label shows them. */
@Composable
fun colourLabel(rgb: Int): String {
    val hex = stringResource(R.string.colour_hex, rgb and 0xFFFFFF)
    val named = PaletteColour.entries.firstOrNull { it.rgb == rgb and 0xFFFFFF } ?: return hex
    return listOf(named.displayName(), hex).joinToString(", ")
}

private const val OPAQUE = 0xFF000000.toInt()

/** Swatches lighter than this get the ink check, darker ones the white check. */
private const val LIGHT_SWATCH = 0.4f
