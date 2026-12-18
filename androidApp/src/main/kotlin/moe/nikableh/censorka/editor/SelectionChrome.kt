package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.LayerSelection
import moe.nikableh.censorka.ui.editor.SelectionCombine
import moe.nikableh.censorka.ui.editor.SelectionState
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/** A row of options above the toolbar that scrolls sideways when a long language does not fit. */
@Composable
fun OptionsRow(
    modifier: Modifier = Modifier,
    gap: Dp = Spacing.s8,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Layout.screenMargin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) { content() }
    }
}

/**
 * Frame 8: the four shapes the next drag draws. Only the chosen one shows its name. Rectangle and Ellipse show which
 * of their two forms they draw, the second being Square and Circle.
 */
@Composable
fun SelectShapeRow(
    shape: SelectionShape,
    squareForms: Set<SelectionShape>,
    onSelect: (SelectionShape) -> Unit,
    modifier: Modifier = Modifier,
) {
    OptionsRow(modifier) { ShapeSegments(shape, squareForms, onSelect) }
}

@Composable
private fun ShapeSegments(
    shape: SelectionShape,
    squareForms: Set<SelectionShape>,
    onSelect: (SelectionShape) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s2)) {
        val shapes = SelectionShape.entries
        shapes.forEachIndexed { index, option ->
            val on = option == shape
            val square = option in squareForms
            val name = option.label(square)
            OptionSegment(
                selected = on,
                shape = segmentShape(index, shapes.lastIndex, on),
                description = name,
                floating = true,
                onClick = { onSelect(option) },
            ) {
                AnimatedContent(
                    targetState = square,
                    transitionSpec = { formChange(down = targetState) },
                    contentAlignment = Alignment.CenterStart,
                    label = "shape form",
                ) { form ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s6)) {
                        Icon(painterResource(option.icon(form)), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
                        if (on) Text(text = option.label(form), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
                if (option.hasSquareForm) FormDots(square)
            }
        }
    }
}

/**
 * The icon and name move with the lit dot: down and out, the new form in from above, for Square or Circle, and up for
 * the first form. The chip's width follows over the same 200 ms.
 */
private fun formChange(down: Boolean): ContentTransform {
    val spec = tween<IntOffset>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    val fade = tween<Float>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    val sign = if (down) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInVertically(spec) { -sign * it / 2 } + fadeIn(fade),
        initialContentExit = slideOutVertically(spec) { sign * it / 2 } + fadeOut(fade),
        sizeTransform = SizeTransform(clip = false) { _, _ -> tween(FORM_SLIDE_MILLIS, easing = StandardEasing) },
    )
}

/** Two dots stacked at the end of a Rectangle or Ellipse chip. The lit one slides down for Square or Circle. */
@Composable
private fun FormDots(second: Boolean) {
    val lit =
        animateDpAsState(
            targetValue = if (second) Spacing.s4 + Spacing.s2 else Spacing.s0,
            animationSpec = tween(FORM_SLIDE_MILLIS, easing = StandardEasing),
            label = "form dot",
        )
    val colour = LocalContentColor.current
    Box {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            repeat(2) { Box(Modifier.size(Spacing.s4).background(colour.copy(alpha = DIM_DOT_ALPHA), CircleShape)) }
        }
        Box(Modifier.offset { IntOffset(0, lit.value.roundToPx()) }.size(Spacing.s4).background(colour, CircleShape))
    }
}

/**
 * Frame 9: how the next shape joins and Fill. The shape picker of frame 8 follows Fill in the same row, since the row
 * cannot hold both and the next Add or Subtract part needs a shape.
 */
@Composable
fun SelectEditRow(
    selection: SelectionState,
    newLayerStyle: RedactionStyle,
    onCombineSelect: (SelectionCombine) -> Unit,
    onFillClick: () -> Unit,
    onShapeSelect: (SelectionShape) -> Unit,
    modifier: Modifier = Modifier,
) {
    OptionsRow(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            val options = SelectionCombine.entries
            options.forEachIndexed { index, option ->
                val on = option == selection.combine
                val label = option.label()
                val availability = if (option == SelectionCombine.Subtract) selection.subtract else Availability.Available
                OptionSegment(
                    selected = on,
                    shape = segmentShape(index, options.lastIndex, on),
                    description = label,
                    availability = availability,
                    onClick = { onCombineSelect(option) },
                ) {
                    option.icon()?.let { Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(IconSizes.xsmall)) }
                    Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        FillButton(newLayerStyle, selection.fill, onFillClick)
        ShapeSegments(selection.shape, selection.squareForms, onShapeSelect)
    }
}

/** `components.button` in the tertiary colour of the style button, with the style's swatch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FillButton(
    style: RedactionStyle,
    availability: Availability,
    onClick: () -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    ReasonTooltip(reason) { showReason ->
        val description = stringResource(R.string.selection_fill_description, style.text())
        Surface(
            onClick = if (reason == null) onClick else showReason,
            modifier =
                Modifier.minimumInteractiveComponentSize().height(Sizes.control).semantics {
                    contentDescription = description
                    if (reason != null) stateDescription = reason
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiary,
            contentColor = if (reason == null) MaterialTheme.colorScheme.onTertiary else CensorkaTheme.colors.onSurfaceDisabled,
        ) {
            Row(
                modifier = Modifier.padding(start = Spacing.s14, end = Spacing.s20),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
            ) {
                val glyph =
                    when (style) {
                        is RedactionStyle.Solid -> Color(OPAQUE or style.rgb)
                        else -> MaterialTheme.colorScheme.onTertiary
                    }
                Box(Modifier.size(IconSizes.small).background(glyph, RoundedCornerShape(IconSizes.small / 4)))
                Text(text = stringResource(R.string.selection_fill), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}

/**
 * `components.segmented` at the options row's height. Frame 8 draws the shape buttons [floating] over the photo with a
 * hairline, frame 9 the combine buttons on the plain container.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OptionSegment(
    selected: Boolean,
    shape: Shape,
    description: String,
    onClick: () -> Unit,
    floating: Boolean = false,
    availability: Availability = Availability.Available,
    content: @Composable () -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    // The floating look is the light theme's edge. In dark the plain container stands off the photo by colour
    val edge = floating && !CensorkaTheme.colors.isDark
    ReasonTooltip(reason) { showReason ->
        val container =
            when {
                selected -> MaterialTheme.colorScheme.primary
                edge -> CensorkaTheme.colors.floatingSurface
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            }
        val contentColor =
            when {
                reason != null -> CensorkaTheme.colors.onSurfaceDisabled
                selected -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurface
            }
        Row(
            modifier =
                Modifier
                    .minimumInteractiveComponentSize()
                    .height(Sizes.control)
                    .clip(shape)
                    .background(container)
                    .then(
                        if (edge &&
                            !selected
                        ) {
                            Modifier.border(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant, shape)
                        } else {
                            Modifier
                        },
                    ).combinedClickable(
                        role = Role.RadioButton,
                        onClick =
                            if (reason ==
                                null
                            ) {
                                onClick
                            } else {
                                showReason
                            },
                        onLongClick = reason?.let { showReason },
                    ).semantics {
                        contentDescription = description
                        this.selected = selected
                        if (reason != null) stateDescription = reason
                    }.padding(horizontal = Spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s6),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides contentColor) {
                content()
            }
        }
    }
}

private fun segmentShape(
    index: Int,
    last: Int,
    selected: Boolean,
): Shape {
    val outer = Sizes.control / 2
    val inner = Radii.small
    return when {
        selected -> CircleShape
        index == 0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
        index == last -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

/** A plain tooltip below its anchor that shows an unavailable control's reason, as frame 2 draws on Redo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReasonTooltip(
    reason: String?,
    modifier: Modifier = Modifier,
    content: @Composable (showReason: () -> Unit) -> Unit,
) {
    val tooltip = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above, Spacing.s6),
        tooltip = {
            if (reason != null) {
                PlainTooltip(
                    shape = MaterialTheme.shapes.extraSmall,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                ) { Text(text = reason, style = MaterialTheme.typography.bodySmall) }
            }
        },
        state = tooltip,
        modifier = modifier,
        enableUserInput = false,
    ) { Box(Modifier.reasonOnHover(tooltip, reason != null)) { content { scope.launch { tooltip.show() } } } }
}

/** What the layer row and the adjust panel call. */
data class LayerOptionsActions(
    val onStyleClick: () -> Unit = {},
    val onAdjustClick: () -> Unit = {},
    val onDuplicateClick: () -> Unit = {},
    val onHiddenToggle: () -> Unit = {},
    val onDeleteClick: () -> Unit = {},
    /** Pixels in the image as shown, 1 on tap and [LayerSelection.LONG_NUDGE] on long press. */
    val onNudge: (Point) -> Unit = {},
    val onGrowClick: () -> Unit = {},
    val onShrinkClick: () -> Unit = {},
    /** The slider was released. */
    val onOpacityChange: (Float) -> Unit = {},
)

/**
 * Frames 10 and 19: the selected layer's name and detail, then Change style, Adjust, duplicate, hide and delete.
 * Controls a lock refuses stay tappable and show the lock reason. A [lockedDrag] on the image shows it over the name.
 */
@Composable
fun LayerOptionsRow(
    selection: LayerSelection,
    actions: LayerOptionsActions,
    modifier: Modifier = Modifier,
    lockedDrag: Boolean = false,
    onLockedDragShow: () -> Unit = {},
) {
    val layer = selection.layer ?: return
    OptionsRow(modifier, gap = Spacing.s2) {
        ReasonTooltip((selection.edit as? Availability.Unavailable)?.reason?.text()) { showReason ->
            val currentOnShown by rememberUpdatedState(onLockedDragShow)
            LaunchedEffect(lockedDrag) {
                if (lockedDrag) {
                    showReason()
                    currentOnShown()
                }
            }
            Column(
                modifier =
                    Modifier
                        .padding(end = Spacing.s4)
                        .widthIn(max = OneOffSizes.layerPillMaxWidth)
                        .heightIn(min = Sizes.control)
                        .background(MaterialTheme.colorScheme.secondaryContainer, CensorkaTheme.extras.chip)
                        .padding(horizontal = Spacing.s14),
                verticalArrangement = Arrangement.Center,
            ) {
                val content = MaterialTheme.colorScheme.onSecondaryContainer
                Text(
                    text = layer.ref.displayName(),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = layer.styleDetail(),
                    style = MaterialTheme.typography.bodySmall,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RowIconButton(R.drawable.ic_drop, stringResource(R.string.layer_change_style), actions.onStyleClick, availability = selection.edit)
        RowIconButton(
            R.drawable.ic_adjust,
            stringResource(R.string.layer_adjust),
            actions.onAdjustClick,
            pressed = selection.adjustOpen,
        )
        RowIconButton(R.drawable.ic_duplicate, stringResource(R.string.layer_duplicate_layer), actions.onDuplicateClick)
        if (layer.hidden) {
            RowIconButton(R.drawable.ic_visibility_off, stringResource(R.string.layer_show), actions.onHiddenToggle)
        } else {
            RowIconButton(R.drawable.ic_visibility, stringResource(R.string.layer_hide), actions.onHiddenToggle)
        }
        RowIconButton(R.drawable.ic_delete, stringResource(R.string.layer_delete), actions.onDeleteClick, availability = selection.delete)
    }
}

/** `components.iconButtonRow`: 44 round with a hairline, a 48 hit area, the chip colours while [pressed]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RowIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    availability: Availability = Availability.Available,
    pressed: Boolean = false,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    ReasonTooltip(reason, modifier) { showReason ->
        val borderColor =
            when {
                !pressed -> MaterialTheme.colorScheme.outlineVariant
                CensorkaTheme.colors.isDark -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.primary
            }
        Box(
            modifier =
                Modifier
                    .minimumInteractiveComponentSize()
                    .size(Sizes.control)
                    .clip(CircleShape)
                    .background(if (pressed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                    .border(Strokes.hairline, borderColor, CircleShape)
                    .combinedClickable(
                        role = Role.Button,
                        onClick =
                            if (reason ==
                                null
                            ) {
                                onClick
                            } else {
                                showReason
                            },
                        onLongClick = reason?.let { showReason },
                    ).semantics {
                        contentDescription = label
                        if (reason != null) stateDescription = reason
                        selected = pressed
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint =
                    when {
                        reason != null -> CensorkaTheme.colors.onSurfaceDisabled
                        pressed -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                modifier = Modifier.size(IconSizes.medium),
            )
        }
    }
}

/**
 * Frame 19, above the options row: nudge arrows (1 image pixel per tap, 10 on long press), the grow and shrink stepper,
 * the box in the image as shown and the preview opacity slider, which reports once on release.
 */
@Composable
fun AdjustPanel(
    selection: LayerSelection,
    actions: LayerOptionsActions,
    modifier: Modifier = Modifier,
) {
    val layer = selection.layer ?: return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CensorkaTheme.extras.panel,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = Spacing.s14, vertical = Spacing.s12)) {
            PanelLine(stringResource(R.string.adjust_move)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s2)) {
                    NudgeKey(R.drawable.ic_nudge_left, R.string.adjust_left, Point(-1f, 0f), selection.edit, actions.onNudge)
                    NudgeKey(R.drawable.ic_nudge_up, R.string.adjust_up, Point(0f, -1f), selection.edit, actions.onNudge)
                    NudgeKey(R.drawable.ic_nudge_down, R.string.adjust_down, Point(0f, 1f), selection.edit, actions.onNudge)
                    NudgeKey(R.drawable.ic_nudge_right, R.string.adjust_right, Point(1f, 0f), selection.edit, actions.onNudge)
                }
            }
            PanelLine(stringResource(R.string.adjust_grow_or_shrink), Modifier.padding(top = Spacing.s8)) {
                GrowStepper(selection, actions)
            }
            selection.box?.let { box ->
                Row(
                    modifier = Modifier.padding(top = Spacing.s10),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
                ) {
                    BoxValue(stringResource(R.string.adjust_x), box.left.roundToInt())
                    BoxValue(stringResource(R.string.adjust_y), box.top.roundToInt())
                    BoxValue(stringResource(R.string.adjust_width), box.width.roundToInt())
                    BoxValue(stringResource(R.string.adjust_height), box.height.roundToInt())
                }
            }
            OpacitySlider(
                opacity = layer.previewOpacity,
                label = stringResource(R.string.preview_opacity),
                onChange = actions.onOpacityChange,
                modifier = Modifier.padding(top = Spacing.s10),
            )
        }
    }
}

@Composable
private fun PanelLine(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = Sizes.control),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
    ) {
        Text(
            text = label,
            style = CensorkaTheme.extras.bodyCompact,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        content()
    }
}

/** A 48 by 44 key. A tap nudges 1 pixel and a long press [LayerSelection.LONG_NUDGE]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NudgeKey(
    @DrawableRes icon: Int,
    label: Int,
    direction: Point,
    availability: Availability,
    onNudge: (Point) -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    val description = stringResource(label)
    ReasonTooltip(reason) { showReason ->
        Box(
            modifier =
                Modifier
                    .minimumInteractiveComponentSize()
                    .size(width = Sizes.controlLarge, height = Sizes.control)
                    .clip(CensorkaTheme.extras.chip)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { if (reason == null) onNudge(direction) else showReason() },
                        onLongClick = { if (reason == null) onNudge(direction * LayerSelection.LONG_NUDGE) else showReason() },
                    ).semantics {
                        contentDescription = description
                        if (reason != null) stateDescription = reason
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (reason == null) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
                modifier = Modifier.size(IconSizes.medium),
            )
        }
    }
}

@Composable
private fun GrowStepper(
    selection: LayerSelection,
    actions: LayerOptionsActions,
) {
    val step = LayerSelection.GROW_STEP.roundToInt()
    Row(
        modifier = Modifier.height(Sizes.control).background(MaterialTheme.colorScheme.surfaceContainerHighest, CensorkaTheme.extras.chip),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperKey(R.drawable.ic_remove, pluralStringResource(R.plurals.adjust_shrink, step, step), selection.shrink, actions.onShrinkClick)
        Text(
            text = stringResource(R.string.editor_pixels, step),
            style = CensorkaTheme.extras.monoMedium,
            modifier = Modifier.widthIn(min = Sizes.controlLarge),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        StepperKey(R.drawable.ic_add, pluralStringResource(R.plurals.adjust_grow, step, step), selection.grow, actions.onGrowClick)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StepperKey(
    @DrawableRes icon: Int,
    label: String,
    availability: Availability,
    onClick: () -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    ReasonTooltip(reason) { showReason ->
        Box(
            modifier =
                Modifier
                    .size(width = Sizes.controlLarge, height = Sizes.control)
                    .clip(CensorkaTheme.extras.chip)
                    .combinedClickable(
                        role = Role.Button,
                        onClick =
                            if (reason ==
                                null
                            ) {
                                onClick
                            } else {
                                showReason
                            },
                        onLongClick = reason?.let { showReason },
                    ).semantics {
                        contentDescription = label
                        if (reason != null) stateDescription = reason
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (reason == null) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceDisabled,
                modifier = Modifier.size(IconSizes.medium),
            )
        }
    }
}

@Composable
private fun BoxValue(
    label: String,
    value: Int,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s6)) {
        Text(text = label, style = CensorkaTheme.extras.monoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = "$value", style = CensorkaTheme.extras.monoSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Frames 19 and 20: "Preview opacity" with the percentage, the slider and the note that export stays opaque. The slider
 * keeps its value while dragged and reports once, on release.
 */
@Composable
fun OpacitySlider(
    opacity: Float,
    label: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragged by remember(opacity) { mutableFloatStateOf(opacity) }
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            Text(
                text = stringResource(R.string.preview_opacity),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.style_strength_value, (dragged * PERCENT).roundToInt()),
                style = CensorkaTheme.extras.monoMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        androidx.compose.material3.Slider(
            value = dragged,
            onValueChange = { dragged = it },
            onValueChangeFinished = { onChange(dragged) },
            modifier = Modifier.fillMaxWidth().height(Sizes.control).semantics { contentDescription = label },
        )
        Text(
            text = stringResource(R.string.preview_opacity_note),
            style = CensorkaTheme.extras.bodyCompact,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** With [square], the icon of Square or Circle instead of Rectangle or Ellipse. */
@DrawableRes
fun SelectionShape.icon(square: Boolean = false): Int =
    when (this) {
        SelectionShape.Rectangle -> if (square) R.drawable.ic_shape_square else R.drawable.ic_shape_rectangle
        SelectionShape.Ellipse -> if (square) R.drawable.ic_shape_circle else R.drawable.ic_shape_ellipse
        SelectionShape.Lasso -> R.drawable.ic_shape_lasso
        SelectionShape.Polygon -> R.drawable.ic_shape_polygon
    }

@Composable
private fun SelectionCombine.label(): String =
    stringResource(
        when (this) {
            SelectionCombine.New -> R.string.selection_new
            SelectionCombine.Add -> R.string.selection_add
            SelectionCombine.Subtract -> R.string.selection_subtract
        },
    )

@DrawableRes
private fun SelectionCombine.icon(): Int? =
    when (this) {
        SelectionCombine.New -> null
        SelectionCombine.Add -> R.drawable.ic_add
        SelectionCombine.Subtract -> R.drawable.ic_remove
    }

private const val OPAQUE = 0xFF000000.toInt()
private const val PERCENT = 100

/** Kept equal to motion.formSlide in docs/theme-tokens.json by hand, since the tests cannot read a private value. */
private const val FORM_SLIDE_MILLIS = 200
private val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** The unlit form dot, as the design draws it. The theme has no token for it. */
private const val DIM_DOT_ALPHA = 0.3f
