package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.text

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

/** `components.zoomChip`. A tap resets the view. Crop has no [rotation], since its view does not turn. */
@Composable
fun ZoomChip(
    zoomPercent: Int,
    rotation: Int?,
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
            if (rotation != null) Text(text = stringResource(R.string.editor_rotation, rotation), style = CensorkaTheme.extras.monoSmall)
        }
    }
}

/**
 * The options row's Original button while the Hand is picked (DraftCompareRowChip). A finger held on it shows the original
 * until every finger lifts or the gesture is cancelled, and it takes the chip's selected look meanwhile. It is no toggle
 * to touch. TalkBack cannot hold, so its double tap turns [comparing] on and off and the state says when the original
 * shows. Leaving the screen, as picking a tool does, ends the compare. Export's preview shows its original with it too.
 */
@Composable
fun OriginalButton(
    comparing: Boolean,
    onCompareChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current by rememberUpdatedState(onCompareChange)
    DisposableEffect(Unit) { onDispose { current(false) } }
    val shown = stringResource(R.string.editor_original_shown)
    OptionChip(
        onClick = null,
        on = comparing,
        modifier =
            modifier
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        current(true)
                        try {
                            do {
                                val event = awaitPointerEvent()
                            } while (event.changes.any { it.pressed })
                        } finally {
                            current(false)
                        }
                    }
                }.semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (comparing) stateDescription = shown
                    onClick {
                        current(!comparing)
                        true
                    }
                },
    ) {
        Icon(painterResource(R.drawable.ic_visibility), contentDescription = null, modifier = Modifier.size(IconSizes.small))
        Text(text = stringResource(R.string.editor_original), style = MaterialTheme.typography.labelLarge)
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

/** What the brush options row calls. */
data class BrushOptionsActions(
    val onLayersClick: () -> Unit = {},
    val onNewLayerClick: () -> Unit = {},
    val onSnapToLayersClick: () -> Unit = {},
    val onLoupeClick: () -> Unit = {},
)

/**
 * The options row above the toolbar for the brush: the current layer, which opens the layers sheet, New layer and the
 * Loupe toggle. When the current layer takes no brush strokes, a note says why in its place and New layer stands out,
 * since it is the way on. [snapToLayers] is null while the ruler is off, since snapping acts only on ruler strokes. The
 * brush size lives in the Redaction style sheet, which the style button opens.
 */
@Composable
fun BrushOptionsRow(
    currentLayer: LayerRef,
    draw: Availability,
    newLayer: Availability,
    loupe: Boolean,
    actions: BrushOptionsActions,
    modifier: Modifier = Modifier,
    snapToLayers: Boolean? = null,
    end: (@Composable () -> Unit)? = null,
) {
    OptionsRow(modifier, end = end) {
        if (snapToLayers !=
            null
        ) {
            ToggleChip(R.drawable.ic_magnet, stringResource(R.string.editor_snap), snapToLayers, actions.onSnapToLayersClick)
        }
        val refusal = (draw as? Availability.Unavailable)?.reason?.text()
        if (refusal != null) {
            RefusalNote(refusal)
        } else {
            OptionChip(onClick = actions.onLayersClick) {
                Icon(painterResource(R.drawable.ic_layers), contentDescription = null, modifier = Modifier.size(IconSizes.small))
                Text(
                    text = currentLayer.displayName(),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        NewLayerChip(newLayer, actions.onNewLayerClick, standOut = refusal != null)
        ToggleChip(R.drawable.ic_loupe, stringResource(R.string.editor_loupe), loupe, actions.onLoupeClick)
    }
}

/** Why a brush stroke would go nowhere, in the inverse colours of a snackbar so it reads as a note, not a control. */
@Composable
private fun RefusalNote(text: String) {
    Surface(
        modifier = Modifier.height(Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CensorkaTheme.extras.chip,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = level1(),
    ) {
        Box(Modifier.padding(horizontal = Spacing.s14), contentAlignment = Alignment.Center) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

/** Makes a new empty layer above the current one. While the current layer is empty already, it is greyed and says why. */
@Composable
private fun NewLayerChip(
    availability: Availability,
    onClick: () -> Unit,
    standOut: Boolean,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    ReasonTooltip(reason) { showReason ->
        OptionChip(
            onClick = if (reason == null) onClick else showReason,
            on = standOut && reason == null,
            disabled = reason != null,
            modifier = Modifier.semantics { if (reason != null) stateDescription = reason },
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(IconSizes.small))
            Text(text = stringResource(R.string.editor_new_layer), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** An icon and a label that switch a setting, in the chip's selected look while [on]. */
@Composable
private fun ToggleChip(
    @DrawableRes icon: Int,
    label: String,
    on: Boolean,
    onToggle: () -> Unit,
) {
    OptionChip(
        onClick = onToggle,
        on = on,
        modifier =
            Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(on)
            },
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.small))
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The ruler button at the end of the options row and its menu: Type angle, Match angle, Reset ruler and a Step row
 * with the current [snapStep]. The Step row swaps the menu's rows for frame 45's step choices.
 */
@Composable
fun RulerMenuButton(
    snapStep: Int?,
    actions: RulerActions,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var steps by remember { mutableStateOf(false) }
    val description = stringResource(R.string.ruler_actions)
    Box(modifier) {
        OptionChip(
            onClick = {
                // Reset on open, not on close, so the rows do not swap while the menu fades out
                steps = false
                open = true
            },
            on = open,
            square = true,
            modifier =
                Modifier.semantics {
                    contentDescription = description
                    selected = open
                },
        ) {
            Icon(painterResource(R.drawable.ic_ruler), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
        }
        EditorMenu(expanded = open, onDismiss = { open = false }, offset = ChipMenuOffset) {
            if (steps) {
                // Frame 45's choices: Off, a divider, then every step with a check on the current one
                val pick = { value: Int? ->
                    open = false
                    actions.onSnapStepSelect(value)
                }
                SnapStepItem(stringResource(R.string.snap_off), checked = snapStep == null) { pick(null) }
                MenuDivider()
                SnapSteps.all.forEach { value ->
                    SnapStepItem(stringResource(R.string.editor_angle, value), checked = snapStep == value) { pick(value) }
                }
            } else {
                listOf(
                    Triple(R.drawable.ic_keyboard, R.string.ruler_type_angle, actions.onAngleClick),
                    Triple(R.drawable.ic_match_angle, R.string.match_angle, actions.onMatchAngleClick),
                    Triple(R.drawable.ic_reset, R.string.ruler_reset, actions.onReset),
                ).forEach { (icon, label, onClick) ->
                    MenuRow(
                        icon,
                        stringResource(label),
                        onClick = {
                            open = false
                            onClick()
                        },
                    )
                }
                MenuDivider()
                MenuRow(R.drawable.ic_magnet, stringResource(R.string.editor_snap_step), onClick = { steps = true }) {
                    Text(
                        text = if (snapStep == null) stringResource(R.string.snap_off) else stringResource(R.string.editor_angle, snapStep),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        modifier = Modifier.size(IconSizes.xsmall),
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuRow(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    DropdownMenuItem(
        text = { Text(text = label, style = MaterialTheme.typography.bodyLarge, maxLines = 1) },
        onClick = onClick,
        modifier = Modifier.height(Sizes.controlLarge).clip(MaterialTheme.shapes.medium),
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.small)) },
        trailingIcon =
            trailing?.let {
                {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8), verticalAlignment = Alignment.CenterVertically) { it() }
                }
            },
        colors =
            MenuDefaults.itemColors(
                textColor = MaterialTheme.colorScheme.onSurface,
                leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    )
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = Spacing.s4, vertical = Spacing.s4),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

// A menu over the options row opens above its chip, so a negative y widens the gap to frame 45's
private val ChipMenuOffset = DpOffset(-Spacing.s16, -Spacing.s8)

/** What the options row's place holds while the pointer is picked and no layer is selected. */
@Composable
fun PointerHint(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(Sizes.control).semantics { liveRegion = LiveRegionMode.Polite },
        shape = CircleShape,
        color = CensorkaTheme.colors.floatingSurface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = level1(),
    ) {
        Box(Modifier.padding(horizontal = Spacing.s16), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.editor_pointer_hint),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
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
 * `components.chip`, in its selected look while [on]. A [square] one holds a single icon. Callers give the semantics,
 * and with no [onClick] their own input.
 */
@Composable
private fun OptionChip(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    square: Boolean = false,
    disabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val borderColor =
        when {
            !on -> MaterialTheme.colorScheme.outlineVariant
            CensorkaTheme.colors.isDark -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    val size =
        modifier
            .minimumInteractiveComponentSize()
            .height(Sizes.control)
            .then(if (square) Modifier.width(Sizes.control) else Modifier)
    val shape = CensorkaTheme.extras.chip
    val color = if (on) MaterialTheme.colorScheme.secondaryContainer else CensorkaTheme.colors.floatingSurface
    val contentColor =
        when {
            disabled -> CensorkaTheme.colors.onSurfaceDisabled
            on -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }
    val border = BorderStroke(Strokes.hairline, borderColor)
    val row: @Composable () -> Unit = {
        Row(
            modifier = if (square) Modifier else Modifier.padding(horizontal = Spacing.s14),
            horizontalArrangement = if (square) Arrangement.Center else Arrangement.spacedBy(Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
    if (onClick != null) {
        Surface(onClick, size, shape = shape, color = color, contentColor = contentColor, border = border, shadowElevation = level1()) {
            row()
        }
    } else {
        Surface(size, shape = shape, color = color, contentColor = contentColor, border = border, shadowElevation = level1()) { row() }
    }
}

/**
 * `components.toolbar` and `components.styleButton`, frame 2. The style button opens frame 3 and Ruler toggles the
 * ruler, frame 5. Hand, Brush, Select and Pointer pick the tool. Crop opens frame 12. [vertical] stands it at the side of
 * a wide window. A bar longer than its room scrolls beside the style button, which stays in place, and shades the ends
 * that hide something.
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
    val scroll = rememberScrollState()
    Along(vertical = vertical, gap = Spacing.s12, modifier = modifier) { shrinking ->
        Surface(
            modifier = shrinking,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level3,
        ) {
            Along(
                vertical = vertical,
                gap = Spacing.s2,
                modifier =
                    Modifier
                        .shadedEnds(scroll, vertical, MaterialTheme.colorScheme.outlineVariant)
                        .then(if (vertical) Modifier.verticalScroll(scroll) else Modifier.horizontalScroll(scroll))
                        .then(if (vertical) Modifier.width(Sizes.bar) else Modifier.height(Sizes.bar))
                        .padding(Spacing.s8),
            ) {
                listOf(
                    Triple(EditorTool.Hand, R.drawable.ic_hand, R.string.editor_tool_hand),
                    Triple(EditorTool.Brush, R.drawable.ic_brush, R.string.editor_tool_brush),
                    Triple(EditorTool.Select, R.drawable.ic_select, R.string.editor_tool_select),
                    Triple(EditorTool.Pointer, R.drawable.ic_pointer, R.string.editor_tool_pointer),
                ).forEach { (option, icon, label) ->
                    ToolItem(
                        icon = icon,
                        label = stringResource(label),
                        selected = tool == option,
                        onClick = { onToolSelect(option) },
                        modifier = Modifier.scrolledIntoView(tool == option),
                    )
                }
                ToolbarDivider(vertical)
                RulerToggle(on = rulerOn, onClick = onRulerClick)
                ToolbarDivider(vertical)
                ToolItem(
                    icon = R.drawable.ic_crop,
                    label = stringResource(R.string.editor_crop),
                    selected = false,
                    onClick = onCropClick,
                )
            }
        }
        StyleButton(newLayerStyle, onStyleClick)
    }
}

/** Scrolls the bar until this item is clear of its shaded ends, whenever it becomes the [picked] one. */
@Composable
private fun Modifier.scrolledIntoView(picked: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val shade = with(LocalDensity.current) { ComponentSizes.toolbarShade.toPx() }
    val size = with(LocalDensity.current) { Sizes.controlLarge.toPx() }
    LaunchedEffect(picked) { if (picked) requester.bringIntoView(Rect(-shade, -shade, size + shade, size + shade)) }
    return bringIntoViewRequester(requester)
}

/**
 * Shades each end the bar can still scroll to, since on a common phone the bar's edge falls between two icons and
 * nothing looks cut off. The shade grows with the first pixels scrolled, so it never pops in.
 */
private fun Modifier.shadedEnds(
    scroll: ScrollState,
    vertical: Boolean,
    shade: Color,
): Modifier =
    drawWithContent {
        drawContent()
        val length = if (vertical) size.height else size.width
        val full = ComponentSizes.toolbarShade.toPx()
        val start = minOf(full, scroll.value.toFloat())
        val end = minOf(full, (scroll.maxValue - scroll.value).toFloat())
        val clear = shade.copy(alpha = 0f)

        fun shadeBand(
            from: Float,
            to: Float,
            colors: List<Color>,
        ) {
            val topLeft = if (vertical) Offset(0f, from) else Offset(from, 0f)
            val band = if (vertical) Size(size.width, to - from) else Size(to - from, size.height)
            val brush = if (vertical) Brush.verticalGradient(colors, from, to) else Brush.horizontalGradient(colors, from, to)
            drawRect(brush, topLeft, band)
        }
        if (start > 0f) shadeBand(0f, start, listOf(shade, clear))
        if (end > 0f) shadeBand(length - end, length, listOf(clear, shade))
    }

/**
 * A centred row, or a centred column when [vertical]. An item with the given modifier takes only the room the others
 * leave.
 */
@Composable
private fun Along(
    vertical: Boolean,
    gap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable (shrinking: Modifier) -> Unit,
) {
    val items = remember(content) { movableContentOf(content) }
    if (vertical) {
        Column(modifier, Arrangement.spacedBy(gap), Alignment.CenterHorizontally) { items(Modifier.weight(1f, fill = false)) }
    } else {
        Row(modifier, Arrangement.spacedBy(gap), Alignment.CenterVertically) { items(Modifier.weight(1f, fill = false)) }
    }
}

/** How tall the whole vertical toolbar is: the bar with its six items and two dividers, and the style button. */
internal val SideToolbarLength =
    Spacing.s8 * 2 + Sizes.controlLarge * 6 + Spacing.s2 * 7 + Strokes.hairline * 2 + Spacing.s12 + Sizes.bar

@Composable
private fun ToolItem(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = if (selected) MaterialTheme.shapes.large else CircleShape
    Box(
        modifier =
            modifier
                .size(Sizes.controlLarge)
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
                    Modifier.size(ComponentSizes.toolbarDividerHeight, Strokes.hairline)
                } else {
                    Modifier.size(Strokes.hairline, ComponentSizes.toolbarDividerHeight)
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
