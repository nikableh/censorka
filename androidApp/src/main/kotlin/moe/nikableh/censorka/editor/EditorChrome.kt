package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.TextTooltip
import moe.nikableh.censorka.ui.text

/** `elevation.level1`, which the dark theme leaves out. */
@Composable
internal fun level1(): Dp = if (CensorkaTheme.colors.isDark) Elevations.none else Elevations.level1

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
                    Badge(Modifier.align(Alignment.TopEnd).offset(x = Spacing.s2, y = -Spacing.s2)) {
                        Text(
                            text = "$layerCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = Spacing.s6),
                        )
                    }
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
internal fun Badge(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            modifier
                .defaultMinSize(minWidth = ComponentSizes.badgeMin, minHeight = ComponentSizes.badgeMin)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) { content() }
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
            if (reason != null) TextTooltip(reason)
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

/** Opens crop. It stands beside the zoom chip and looks like it. */
@Composable
fun CropButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.editor_crop)
    Surface(
        onClick = onClick,
        modifier = modifier.size(Sizes.control).semantics { contentDescription = label },
        shape = CircleShape,
        color = CensorkaTheme.colors.floatingSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = level1(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_crop), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
        }
    }
}

/**
 * The Original button while the Hand is picked. On a phone it stands across from the zoom chip as a [pill], and in a
 * wide window in the options row. A finger held on it shows the original
 * until every finger lifts or the gesture is cancelled, and it takes the chip's selected look meanwhile. It is no toggle
 * to touch. TalkBack cannot hold, so its double tap turns [comparing] on and off and the state says when the original
 * shows. Leaving the screen, as picking a tool does, ends the compare. Export's preview shows its original with it too.
 */
@Composable
fun OriginalButton(
    comparing: Boolean,
    onCompareChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    pill: Boolean = false,
) {
    val current by rememberUpdatedState(onCompareChange)
    DisposableEffect(Unit) { onDispose { current(false) } }
    val shown = stringResource(R.string.editor_original_shown)
    OptionChip(
        onClick = null,
        on = comparing,
        pill = pill,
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
        IconAndLabel(R.drawable.ic_visibility, stringResource(R.string.editor_original))
    }
}

/** Turns the drawing magnifier [on] and off. It stands across from the zoom chip while the brush or the eraser can draw. */
@Composable
fun MagnifierButton(
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OptionChip(
        onClick = onClick,
        on = on,
        pill = true,
        modifier =
            modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(on)
            },
    ) {
        IconAndLabel(R.drawable.ic_magnifier, stringResource(R.string.editor_magnifier))
    }
}

/** The label goes where the line has no room for it, which leaves the icon to name what it stands on. */
@Composable
private fun IconAndLabel(
    @DrawableRes icon: Int,
    label: String,
    iconSize: Dp = IconSizes.small,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    colour: Color = LocalContentColor.current,
) {
    Layout(
        content = {
            Icon(painterResource(icon), contentDescription = label, tint = colour, modifier = Modifier.size(iconSize))
            Text(text = label, style = style, color = colour, maxLines = 1)
        },
    ) { (iconMeasurable, labelMeasurable), constraints ->
        val iconPlaceable = iconMeasurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val labelPlaceable = labelMeasurable.measure(Constraints())
        val labelStart = iconPlaceable.width + Spacing.s8.roundToPx()
        val whole = labelStart + labelPlaceable.width
        val fits = whole <= constraints.maxWidth
        val height = if (fits) maxOf(iconPlaceable.height, labelPlaceable.height) else iconPlaceable.height
        layout(if (fits) whole else iconPlaceable.width, height) {
            iconPlaceable.placeRelative(0, (height - iconPlaceable.height) / 2)
            if (fits) labelPlaceable.placeRelative(labelStart, (height - labelPlaceable.height) / 2)
        }
    }
}

/** The Original pill of frame 17, shown while compare is held in a wide window, whose button is at the bottom. */
@Composable
fun ComparePill(modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .height(Sizes.pill)
                .background(CensorkaTheme.colors.overlay.pill, CircleShape)
                .padding(start = Spacing.s10, end = Spacing.s14),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAndLabel(
            R.drawable.ic_visibility,
            stringResource(R.string.editor_original),
            iconSize = IconSizes.xsmall,
            style = MaterialTheme.typography.labelLargeEmphasized,
            colour = CensorkaTheme.colors.overlay.paper,
        )
    }
}

/** The button that finishes crop, its Corners step or typing. */
@Composable
internal fun CheckButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(Sizes.controlLarge),
        contentPadding = PaddingValues(start = Spacing.s14, end = Spacing.s20),
    ) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(IconSizes.small))
        Text(text = label, style = MaterialTheme.typography.labelLargeEmphasized, modifier = Modifier.padding(start = Spacing.s8))
    }
}
