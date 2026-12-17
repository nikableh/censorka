package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/** `elevation.level1`, which the dark theme leaves out. */
@Composable
private fun level1(): Dp = if (CensorkaTheme.colors.isDark) Elevations.none else Elevations.level1

/**
 * `components.editorTopBar`: back, the undo and redo pill, layers and Export. In a wide window [layerCount] is
 * null, since the layers are always open there, and [zoom] joins the bar.
 */
@Composable
fun EditorTopBar(
    undo: Availability,
    redo: Availability,
    layerCount: Int?,
    onCloseClick: () -> Unit,
    onUndoClick: () -> Unit,
    onUndoLongClick: (() -> Unit)?,
    onRedoClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLayersClick: () -> Unit = {},
    onExportClick: () -> Unit = {},
    zoom: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(Sizes.controlLarge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s6),
    ) {
        RoundSurface {
            EditorIconButton(
                icon = R.drawable.ic_arrow_back,
                label = stringResource(R.string.editor_close_image),
                onClick = onCloseClick,
            )
        }
        zoom?.invoke()
        Spacer(Modifier.weight(1f))
        RoundSurface {
            Row {
                EditorIconButton(
                    icon = R.drawable.ic_undo,
                    label = stringResource(R.string.editor_undo),
                    availability = undo,
                    onClick = onUndoClick,
                    onLongClick = onUndoLongClick,
                )
                EditorIconButton(
                    icon = R.drawable.ic_redo,
                    label = stringResource(R.string.editor_redo),
                    availability = redo,
                    onClick = onRedoClick,
                )
            }
        }
        if (layerCount != null) {
            Box {
                RoundSurface {
                    EditorIconButton(
                        icon = R.drawable.ic_layers,
                        label = stringResource(R.string.editor_layers, layerCount),
                        onClick = onLayersClick,
                    )
                }
                // Frame 16 draws no badge while the image has no layers
                if (layerCount > 0) {
                    Badge(count = layerCount, modifier = Modifier.align(Alignment.TopEnd).offset(x = Spacing.s2, y = -Spacing.s2))
                }
            }
        }
        Button(
            onClick = onExportClick,
            modifier = Modifier.width(ComponentSizes.topBarButtonWidth).height(Sizes.controlLarge),
            contentPadding = PaddingValues(Spacing.s0),
        ) {
            Text(text = stringResource(R.string.editor_export), style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}

@Composable
private fun RoundSurface(content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = level1(),
        content = content,
    )
}

/** `components.badge`. */
@Composable
private fun Badge(
    count: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .defaultMinSize(minWidth = ComponentSizes.badgeMin, minHeight = ComponentSizes.badgeMin)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .padding(horizontal = Spacing.s6),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "$count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
    }
}

/**
 * A 48 dp round icon button. An unavailable one draws greyed and shows its reason in a tooltip on tap or long press,
 * as frame 2 draws on Redo. [onLongClick] runs instead of the tooltip when given.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EditorIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    availability: Availability = Availability.Available,
    onLongClick: (() -> Unit)? = null,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    val tooltip = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()
    val showReason: () -> Unit = { scope.launch { tooltip.show() } }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below, Spacing.s6),
        tooltip = {
            if (reason != null) {
                PlainTooltip(
                    shape = MaterialTheme.shapes.extraSmall,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                ) {
                    Text(text = reason, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        state = tooltip,
        enableUserInput = false,
    ) {
        Box(
            modifier =
                modifier
                    .size(Sizes.controlLarge)
                    .clip(CircleShape)
                    .reasonOnHover(tooltip, reason != null)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = if (reason == null) onClick else showReason,
                        onLongClick = onLongClick ?: if (reason != null) showReason else null,
                    ).semantics {
                        contentDescription = label
                        if (reason != null) stateDescription = reason
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (reason == null) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
                modifier = Modifier.size(IconSizes.large),
            )
        }
    }
}

/** A mouse resting on an unavailable control shows its reason, as a tap does. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Modifier.reasonOnHover(
    tooltip: TooltipState,
    unavailable: Boolean,
): Modifier {
    if (!unavailable) return this
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    LaunchedEffect(hovered) { if (hovered) tooltip.show() else tooltip.dismiss() }
    return hoverable(source)
}

/** `components.zoomChip`. A tap resets the view. */
@Composable
fun ZoomChip(
    zoomPercent: Int,
    rotation: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(Sizes.control),
        shape = CircleShape,
        color = CensorkaTheme.colors.floatingSurface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = level1(),
    ) {
        val reset = stringResource(R.string.editor_reset_view)
        Row(
            modifier = Modifier.padding(horizontal = Spacing.s14).semantics { contentDescription = reset },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s10),
        ) {
            Text(text = stringResource(R.string.editor_zoom, zoomPercent), style = CensorkaTheme.extras.monoSmall)
            Text(text = stringResource(R.string.editor_rotation, rotation), style = CensorkaTheme.extras.monoSmall)
        }
    }
}

/** The Original pill of frame 17, shown only while compare is held. */
@Composable
fun ComparePill(modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .height(Sizes.pill)
                .background(CensorkaTheme.colors.overlay.pill, CircleShape)
                .padding(start = Spacing.s10, end = Spacing.s14),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
    ) {
        val paper = CensorkaTheme.colors.overlay.paper
        Icon(painterResource(R.drawable.ic_visibility), contentDescription = null, tint = paper, modifier = Modifier.size(IconSizes.xsmall))
        Text(text = stringResource(R.string.editor_original), style = MaterialTheme.typography.labelLargeEmphasized, color = paper)
    }
}

/** What the options row shows of the ruler, frames 5 and 38. Null while the ruler is off. */
data class RulerOptions(
    /** The active snap step, or null while angle snap is off. */
    val snapStep: Int?,
    /** Match angle is measuring, and its strip has the way out, so the ruler button hides. */
    val matching: Boolean = false,
)

/**
 * The options row above the toolbar for the brush: size and the Snap group. With the ruler on, frame 5 adds the snap
 * step chip to the group and the ruler button at the end, outside the part that scrolls sideways when a long language
 * does not fit. Size opens the Redaction style sheet, which holds frame 4's brush rows, the step chip opens frame 45's
 * menu and the ruler button the menu with Type angle, Match angle and Reset ruler.
 */
@Composable
fun BrushOptionsRow(
    brush: Brush,
    imageSize: ImageSize,
    snapToLayers: Boolean,
    onBrushOptionsClick: () -> Unit,
    onSnapToLayersClick: () -> Unit,
    modifier: Modifier = Modifier,
    ruler: RulerOptions? = null,
    rulerActions: RulerActions = RulerActions(),
) {
    val menu = ruler != null && !ruler.matching
    Row(
        modifier = modifier.padding(end = if (menu) Layout.screenMargin else Spacing.s0),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                modifier =
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(start = Layout.screenMargin, end = if (menu) Spacing.s0 else Layout.screenMargin),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
            ) { BrushOptions(brush, imageSize, snapToLayers, onBrushOptionsClick, onSnapToLayersClick, ruler, rulerActions) }
        }
        if (menu) {
            // Outside the scroll, so a long row stops short of the button instead of running under it
            Spacer(Modifier.width(Spacing.s8))
            RulerMenuButton(rulerActions)
        }
    }
}

@Composable
private fun RowScope.BrushOptions(
    brush: Brush,
    imageSize: ImageSize,
    snapToLayers: Boolean,
    onBrushOptionsClick: () -> Unit,
    onSnapToLayersClick: () -> Unit,
    ruler: RulerOptions?,
    rulerActions: RulerActions,
) {
    val size = brush.imageWidth(imageSize).roundToInt()
    val dotShape: Shape = if (brush.caps == EndCaps.Round) CircleShape else CensorkaTheme.extras.glyph
    OptionChip(
        description =
            stringResource(R.string.editor_brush_size_description, size) + ", " +
                stringResource(R.string.editor_brush_options),
        onClick = onBrushOptionsClick,
    ) {
        Box(Modifier.size(ComponentSizes.chipBrushMark).background(MaterialTheme.colorScheme.onSurface, dotShape))
        Text(text = stringResource(R.string.editor_pixels, size), style = MaterialTheme.typography.labelLarge)
    }
    SnapGroup {
        if (ruler != null) SnapStepChip(ruler.snapStep, rulerActions.onSnapStepSelect)
        OptionChip(
            description = stringResource(R.string.editor_snap_layers_description),
            onClick = onSnapToLayersClick,
            selected = snapToLayers,
            grouped = true,
        ) {
            Text(text = stringResource(R.string.editor_snap_layers), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The Snap group: its label and its chips inside one outline, as a group for TalkBack. */
@Composable
private fun SnapGroup(content: @Composable RowScope.() -> Unit) {
    val label = stringResource(R.string.editor_snap)
    Row(
        modifier =
            Modifier
                .height(Sizes.control)
                .shadow(level1(), CensorkaTheme.extras.chip)
                .background(CensorkaTheme.colors.floatingSurface, CensorkaTheme.extras.chip)
                .border(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant, CensorkaTheme.extras.chip)
                .padding(Spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s2),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.s8, end = Spacing.s6),
        )
        content()
    }
}

/** The ruler button at the end of the options row and its menu: Type angle, Match angle and Reset ruler. */
@Composable
private fun RulerMenuButton(actions: RulerActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        OptionChip(
            description = stringResource(R.string.ruler_actions),
            onClick = { open = true },
            selected = open,
            square = true,
        ) {
            Icon(painterResource(R.drawable.ic_ruler), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
        }
        EditorMenu(expanded = open, onDismiss = { open = false }) {
            listOf(
                Triple(R.drawable.ic_keyboard, R.string.ruler_type_angle, actions.onAngleClick),
                Triple(R.drawable.ic_match_angle, R.string.match_angle, actions.onMatchAngleClick),
                Triple(R.drawable.ic_reset, R.string.ruler_reset, actions.onReset),
            ).forEach { (icon, label, onClick) ->
                DropdownMenuItem(
                    text = { Text(text = stringResource(label), style = MaterialTheme.typography.bodyLarge, maxLines = 1) },
                    onClick = {
                        open = false
                        onClick()
                    },
                    modifier = Modifier.height(Sizes.controlLarge).clip(MaterialTheme.shapes.medium),
                    leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.small)) },
                    colors =
                        MenuDefaults.itemColors(
                            textColor = MaterialTheme.colorScheme.onSurface,
                            leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    contentPadding = PaddingValues(horizontal = Spacing.s12),
                )
            }
        }
    }
}

/** `components.menu`, the look of frame 45's menu, opening above its anchor. */
@Composable
private fun EditorMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        // A long item, such as Russian Reset ruler, widens the menu instead of wrapping
        modifier = Modifier.widthIn(min = ComponentSizes.menuWidth).padding(horizontal = Spacing.s8),
        // The menu opens above the chip, so a negative y widens the gap to frame 45's
        offset = DpOffset(-Spacing.s16, -Spacing.s8),
        shape = MaterialTheme.shapes.largeIncreased,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/** What the options row's place holds while no tool is picked and no layer is selected. */
@Composable
fun ViewHint(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CircleShape,
        color = CensorkaTheme.colors.floatingSurface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = level1(),
    ) {
        Box(Modifier.padding(horizontal = Spacing.s16), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.editor_view_hint),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

/** The angle half of the Snap pair, frame 45. Its menu turns angle snap off or picks a step, which Settings keeps. */
@Composable
private fun SnapStepChip(
    step: Int?,
    onSelect: (Int?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OptionChip(
            description =
                if (step == null) {
                    stringResource(R.string.snap_angle_off_description)
                } else {
                    pluralStringResource(R.plurals.snap_angle_description, step, step)
                },
            onClick = { open = true },
            selected = step != null,
            grouped = true,
        ) {
            Text(
                text = if (step == null) stringResource(R.string.snap_off) else stringResource(R.string.editor_angle, step),
                style = MaterialTheme.typography.labelLarge,
            )
            Icon(
                painterResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                contentDescription = null,
                modifier = Modifier.size(IconSizes.xsmall),
            )
        }
        SnapStepMenu(
            expanded = open,
            step = step,
            onSelect = {
                open = false
                onSelect(it)
            },
            onDismiss = { open = false },
        )
    }
}

/** `components.menu`, frame 45: Off, a divider, then every step with a check on the current one. */
@Composable
private fun SnapStepMenu(
    expanded: Boolean,
    step: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    EditorMenu(expanded = expanded, onDismiss = onDismiss) {
        SnapStepItem(stringResource(R.string.snap_off), checked = step == null) { onSelect(null) }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Spacing.s4, vertical = Spacing.s4),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        SnapSteps.all.forEach { value ->
            SnapStepItem(stringResource(R.string.editor_angle, value), checked = step == value) { onSelect(value) }
        }
    }
}

@Composable
private fun SnapStepItem(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = text, style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        modifier =
            Modifier
                .height(Sizes.controlLarge)
                .clip(MaterialTheme.shapes.medium)
                .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .semantics {
                    role = Role.RadioButton
                    selected = checked
                },
        leadingIcon = {
            Box(Modifier.size(IconSizes.large), contentAlignment = Alignment.Center) {
                if (checked) Icon(painterResource(R.drawable.ic_check), null, modifier = Modifier.size(IconSizes.medium))
            }
        },
        colors =
            MenuDefaults.itemColors(
                textColor = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    )
}

/**
 * `components.chip`. A [grouped] chip sits inside a group's outline, so it draws no edge or shadow of its own until
 * it is on. A [square] one holds a single icon.
 */
@Composable
private fun OptionChip(
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    grouped: Boolean = false,
    square: Boolean = false,
    content: @Composable () -> Unit,
) {
    val on = selected == true
    val borderColor =
        when {
            !on -> MaterialTheme.colorScheme.outlineVariant
            CensorkaTheme.colors.isDark -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .then(if (grouped) Modifier.fillMaxHeight() else Modifier.minimumInteractiveComponentSize().height(Sizes.control))
                .then(if (square) Modifier.width(Sizes.control) else Modifier)
                .semantics {
                    if (description != null) contentDescription = description
                    if (selected != null) this.selected = selected
                },
        shape = if (grouped) MaterialTheme.shapes.medium else CensorkaTheme.extras.chip,
        color =
            when {
                on -> MaterialTheme.colorScheme.secondaryContainer
                grouped -> Color.Transparent
                else -> CensorkaTheme.colors.floatingSurface
            },
        contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = if (grouped && !on) null else BorderStroke(Strokes.hairline, borderColor),
        shadowElevation = if (grouped) Elevations.none else level1(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (square) Spacing.s0 else Spacing.s14),
            horizontalArrangement = if (square) Arrangement.Center else Arrangement.spacedBy(Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

/**
 * `components.toolbar` and `components.styleButton`, frame 2. The style button opens frame 3 and Ruler toggles the
 * ruler, frame 5. Brush and Select pick the tool. Crop opens frame 12. [vertical] stands it at the side of a wide
 * window.
 */
@Composable
fun EditorToolbar(
    tool: EditorTool,
    newLayerStyle: RedactionStyle,
    onStyleClick: () -> Unit,
    modifier: Modifier = Modifier,
    rulerOn: Boolean = false,
    onRulerClick: () -> Unit = {},
    onToolSelect: (EditorTool) -> Unit = {},
    onCropClick: () -> Unit = {},
    vertical: Boolean = false,
) {
    Along(vertical = vertical, gap = Spacing.s12, modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level3,
        ) {
            Along(
                vertical = vertical,
                gap = Spacing.s4,
                modifier = (if (vertical) Modifier.width(Sizes.bar) else Modifier.height(Sizes.bar)).padding(Spacing.s8),
            ) {
                ToolItem(
                    icon = R.drawable.ic_brush,
                    label = stringResource(R.string.editor_tool_brush),
                    selected = tool == EditorTool.Brush,
                    vertical = vertical,
                    onClick = { onToolSelect(EditorTool.Brush) },
                )
                ToolItem(
                    icon = R.drawable.ic_select,
                    label = stringResource(R.string.editor_tool_select),
                    selected = tool == EditorTool.Select,
                    vertical = vertical,
                    onClick = { onToolSelect(EditorTool.Select) },
                )
                ToolbarDivider(vertical)
                RulerToggle(on = rulerOn, onClick = onRulerClick)
                ToolbarDivider(vertical)
                ToolItem(
                    icon = R.drawable.ic_crop,
                    label = stringResource(R.string.editor_crop),
                    selected = false,
                    vertical = vertical,
                    onClick = onCropClick,
                )
            }
        }
        StyleButton(newLayerStyle, onStyleClick)
    }
}

/** A centred row, or a centred column when [vertical]. */
@Composable
private fun Along(
    vertical: Boolean,
    gap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val items = remember(content) { movableContentOf(content) }
    if (vertical) {
        Column(modifier, Arrangement.spacedBy(gap), Alignment.CenterHorizontally) { items() }
    } else {
        Row(modifier, Arrangement.spacedBy(gap), Alignment.CenterVertically) { items() }
    }
}

/** How tall the vertical toolbar is: the bar with one tool drawn longer, as the selected one is, and the style button. */
internal val SideToolbarLength =
    Spacing.s8 * 2 + Sizes.controlLarge * 3 + ComponentSizes.toolbarSelectedItemWidth + Spacing.s4 * 5 +
        (Spacing.s6 * 2 + Strokes.hairline) * 2 + Spacing.s12 + Sizes.bar

@Composable
private fun ToolItem(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
    vertical: Boolean,
    onClick: () -> Unit,
) {
    val shape = if (selected) MaterialTheme.shapes.large else CircleShape
    val length = if (selected) ComponentSizes.toolbarSelectedItemWidth else Sizes.controlLarge
    Box(
        modifier =
            Modifier
                .size(width = if (vertical) Sizes.controlLarge else length, height = if (vertical) length else Sizes.controlLarge)
                .clip(shape)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                .combinedClickable(role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(IconSizes.large),
        )
    }
}

/** Frame 5's pressed Ruler: a tonal square with a primary ring in light, the ring left out in dark like the chip border. */
@Composable
private fun RulerToggle(
    on: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.editor_ruler)
    val shape = if (on) MaterialTheme.shapes.large else CircleShape
    Box(
        modifier =
            Modifier
                .size(Sizes.controlLarge)
                .clip(shape)
                .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .then(
                    if (on && !CensorkaTheme.colors.isDark) {
                        Modifier.border(Strokes.regular, MaterialTheme.colorScheme.primary, shape)
                    } else {
                        Modifier
                    },
                ).toggleable(value = on, role = Role.Switch, onValueChange = { onClick() })
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_ruler),
            contentDescription = null,
            tint = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(IconSizes.large),
        )
    }
}

@Composable
private fun ToolbarDivider(vertical: Boolean) {
    Box(
        Modifier
            .then(
                if (vertical) {
                    Modifier.padding(vertical = Spacing.s6).size(ComponentSizes.toolbarDividerHeight, Strokes.hairline)
                } else {
                    Modifier.padding(horizontal = Spacing.s6).size(Strokes.hairline, ComponentSizes.toolbarDividerHeight)
                },
            ).background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun StyleButton(
    style: RedactionStyle,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.editor_style_button, style.text())
    Surface(
        onClick = onClick,
        modifier = Modifier.size(Sizes.bar).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.tertiary,
        shadowElevation = Elevations.level3,
    ) {
        Box(contentAlignment = Alignment.Center) {
            val glyph =
                when (style) {
                    is RedactionStyle.Solid -> Color(0xFF000000 or style.rgb.toLong())
                    else -> MaterialTheme.colorScheme.onTertiary
                }
            // The glyph corner is a quarter of its size, per components.styleButton
            Box(
                Modifier
                    .size(ComponentSizes.styleGlyph)
                    .background(glyph, RoundedCornerShape(ComponentSizes.styleGlyph / 4)),
            )
        }
    }
}

/** Frame 34's strip in place of the toolbar while the eyedropper aims. `components.strip`. */
@Composable
fun EyedropperStrip(
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = Sizes.bar),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            // A hint that wraps in a long language makes the strip taller instead of leaving the bar
            modifier =
                Modifier
                    .heightIn(
                        min = Sizes.bar,
                    ).padding(start = Spacing.s20, end = Spacing.s8, top = Spacing.s8, bottom = Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_colorize),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(IconSizes.medium),
            )
            Column(Modifier.weight(1f)) {
                Text(text = stringResource(R.string.eyedropper_title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = stringResource(R.string.eyedropper_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier.height(Sizes.control),
                contentPadding = PaddingValues(horizontal = Spacing.s12),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * Frame 38's strip above the options row while match angle waits. The line under the title says what to do, the angle
 * a lift would set, or why the last lift set nothing.
 */
@Composable
fun MatchAngleStrip(
    liveAngle: Int?,
    lift: Availability,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = Sizes.bar),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = Sizes.bar)
                    .padding(start = Spacing.s20, end = Spacing.s8, top = Spacing.s8, bottom = Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_match_angle),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(IconSizes.medium),
            )
            Column(Modifier.weight(1f)) {
                Text(text = stringResource(R.string.match_angle), style = MaterialTheme.typography.bodyLarge)
                val reason = (lift as? Availability.Unavailable)?.reason
                Text(
                    text =
                        when {
                            liveAngle != null -> stringResource(R.string.match_angle_lift, liveAngle)
                            reason != null -> reason.text()
                            else -> stringResource(R.string.match_angle_hint)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (liveAngle == null &&
                            reason != null
                        ) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier.height(Sizes.control),
                contentPadding = PaddingValues(horizontal = Spacing.s12),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
