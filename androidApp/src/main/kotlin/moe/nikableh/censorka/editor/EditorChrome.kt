package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.SpecGaps
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/** `elevation.level1`, which the dark theme leaves out. */
@Composable
private fun level1(): Dp = if (CensorkaTheme.colors.isDark) Elevations.none else Elevations.level1

/** `components.editorTopBar`: back, the undo, redo and compare pill, layers and Export. */
@Composable
fun EditorTopBar(
    undo: Availability,
    redo: Availability,
    layerCount: Int,
    comparing: Boolean,
    onCloseClick: () -> Unit,
    onUndoClick: () -> Unit,
    onUndoLongClick: (() -> Unit)?,
    onRedoClick: () -> Unit,
    onCompareChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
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
                CompareButton(comparing = comparing, onCompareChange = onCompareChange)
            }
        }
        Box {
            RoundSurface {
                EditorIconButton(
                    icon = R.drawable.ic_layers,
                    label = stringResource(R.string.editor_layers, layerCount),
                    onClick = {},
                )
            }
            // Frame 16 draws no badge while the image has no layers
            if (layerCount > 0) {
                Badge(count = layerCount, modifier = Modifier.align(Alignment.TopEnd).offset(x = Spacing.s2, y = -Spacing.s2))
            }
        }
        // Export arrives with milestone 5. It draws as frame 2 does and does nothing yet.
        Button(
            onClick = {},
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

/** Frame 17. The layers hide while a finger holds this button and come back on release. */
@Composable
private fun CompareButton(
    comparing: Boolean,
    onCompareChange: (Boolean) -> Unit,
) {
    val currentOnChange by rememberUpdatedState(onCompareChange)
    val label = stringResource(R.string.editor_compare)
    Box(
        modifier =
            Modifier
                .size(Sizes.controlLarge)
                .background(if (comparing) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            currentOnChange(true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                currentOnChange(false)
                            }
                        },
                    )
                }.semantics {
                    contentDescription = label
                    role = Role.Button
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_compare),
            contentDescription = null,
            tint = if (comparing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(IconSizes.large),
        )
    }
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
            modifier = Modifier.padding(horizontal = Spacing.s14).semantics(mergeDescendants = true) { contentDescription = reset },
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
                .padding(start = SpecGaps.comparePillPaddingStart, end = Spacing.s14),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
    ) {
        val paper = CensorkaTheme.colors.overlay.paper
        Icon(painterResource(R.drawable.ic_visibility), contentDescription = null, tint = paper, modifier = Modifier.size(IconSizes.xsmall))
        Text(text = stringResource(R.string.editor_original), style = MaterialTheme.typography.labelLargeEmphasized, color = paper)
    }
}

/**
 * The options row above the toolbar for the brush: size, tip and the Snap pair. It scrolls sideways when a long
 * language does not fit. Size and tip open brush settings, frame 4.
 */
@Composable
fun BrushOptionsRow(
    brush: Brush,
    snapToLayers: Boolean,
    onBrushOptionsClick: () -> Unit,
    onSnapToLayersClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Layout.screenMargin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
        ) { BrushOptions(brush, snapToLayers, onBrushOptionsClick, onSnapToLayersClick) }
    }
}

@Composable
private fun RowScope.BrushOptions(
    brush: Brush,
    snapToLayers: Boolean,
    onBrushOptionsClick: () -> Unit,
    onSnapToLayersClick: () -> Unit,
) {
    val width = brush.width.roundToInt()
    val dotShape: Shape = if (brush.tip == TipShape.Round) CircleShape else CensorkaTheme.extras.glyph
    OptionChip(
        description =
            pluralStringResource(R.plurals.editor_brush_size_description, width, width) + ", " +
                stringResource(R.string.editor_brush_options),
        onClick = onBrushOptionsClick,
    ) {
        Box(Modifier.size(SpecGaps.brushDot).background(MaterialTheme.colorScheme.onSurface, dotShape))
        Text(text = stringResource(R.string.editor_brush_size, width), style = MaterialTheme.typography.labelLarge)
    }
    val tip = brush.tip.text()
    OptionChip(description = tip + ", " + stringResource(R.string.editor_brush_options), onClick = onBrushOptionsClick) {
        Text(text = tip, style = MaterialTheme.typography.labelLarge)
    }
    Text(
        text = stringResource(R.string.editor_snap),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Spacing.s4),
    )
    OptionChip(
        description = stringResource(R.string.editor_snap_layers_description),
        onClick = onSnapToLayersClick,
        selected = snapToLayers,
    ) {
        Text(text = stringResource(R.string.editor_snap_layers), style = MaterialTheme.typography.labelLarge)
    }
}

/** `components.chip`. */
@Composable
private fun OptionChip(
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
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
                .minimumInteractiveComponentSize()
                .height(Sizes.control)
                .semantics {
                    if (description != null) contentDescription = description
                    if (selected != null) this.selected = selected
                },
        shape = CensorkaTheme.extras.chip,
        color = if (on) MaterialTheme.colorScheme.secondaryContainer else CensorkaTheme.colors.floatingSurface,
        contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(Strokes.hairline, borderColor),
        shadowElevation = level1(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
        ) { content() }
    }
}

/**
 * `components.toolbar` and `components.styleButton`, frame 2. The style button opens frame 3. Select, Ruler and Crop
 * draw as drawn and do nothing until their milestones.
 */
@Composable
fun EditorToolbar(
    tool: EditorTool,
    newLayerStyle: RedactionStyle,
    onStyleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level3,
        ) {
            Row(
                modifier = Modifier.height(Sizes.bar).padding(Spacing.s8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s4),
            ) {
                ToolItem(R.drawable.ic_brush, stringResource(R.string.editor_tool_brush), selected = tool == EditorTool.Brush)
                ToolItem(R.drawable.ic_select, stringResource(R.string.editor_tool_select), selected = tool == EditorTool.Select)
                ToolbarDivider()
                ToolItem(R.drawable.ic_ruler, stringResource(R.string.editor_ruler), selected = false)
                ToolbarDivider()
                ToolItem(R.drawable.ic_crop, stringResource(R.string.editor_crop), selected = false)
            }
        }
        StyleButton(newLayerStyle, onStyleClick)
    }
}

@Composable
private fun ToolItem(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
) {
    val shape = if (selected) MaterialTheme.shapes.large else CircleShape
    Box(
        modifier =
            Modifier
                .size(width = if (selected) ComponentSizes.toolbarSelectedItemWidth else Sizes.controlLarge, height = Sizes.controlLarge)
                .clip(shape)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                .combinedClickable(role = Role.Button, onClick = {})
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

@Composable
private fun ToolbarDivider() {
    Box(
        Modifier
            .padding(horizontal = Spacing.s6)
            .size(width = Strokes.hairline, height = ComponentSizes.toolbarDividerHeight)
            .background(MaterialTheme.colorScheme.outlineVariant),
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
