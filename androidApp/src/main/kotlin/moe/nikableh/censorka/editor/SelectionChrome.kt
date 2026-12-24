package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.OneOffSizes
import moe.nikableh.censorka.theme.Radii
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.TextTooltip
import moe.nikableh.censorka.ui.editor.LayerSelection
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/**
 * A row of options above the toolbar that scrolls sideways when it does not fit, with a shade at the ends that hide
 * something. An [end] control stays at the right end outside the scroll, so a long row stops short of it.
 */
@Composable
fun OptionsRow(
    modifier: Modifier = Modifier,
    gap: Dp = Spacing.s8,
    end: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    OptionsPlace(modifier, end) { padding ->
        Row(
            modifier = Modifier.shadedScroll(rememberScrollState(), vertical = false, onControls = true).padding(padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) { content() }
    }
}

/**
 * The options row's place: [content] centred in the room left of [end], given the screen margins as its padding so a
 * scrolling row can run to the edge.
 */
@Composable
fun OptionsPlace(
    modifier: Modifier = Modifier,
    end: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(end = if (end != null) Layout.screenMargin else Spacing.s0),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            content(PaddingValues(start = Layout.screenMargin, end = if (end != null) Spacing.s0 else Layout.screenMargin))
        }
        if (end != null) {
            Spacer(Modifier.width(Spacing.s8))
            end()
        }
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
    end: (@Composable () -> Unit)? = null,
) {
    OptionsRow(modifier, end = end) { ShapeSegments(shape, squareForms, onSelect) }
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
                onClick = { onSelect(option) },
                modifier = Modifier.scrolledIntoView(on).formSwipe(enabled = on && option.hasSquareForm) { onSelect(option) },
            ) {
                FormSwitch(second = square, twoForms = option.hasSquareForm) { form ->
                    Icon(painterResource(option.icon(form)), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
                    if (on) Text(text = option.label(form), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/**
 * `components.segmented` at the options row's height. Frame 8 draws the shape buttons floating over the photo with a
 * hairline.
 */
@Composable
private fun OptionSegment(
    selected: Boolean,
    shape: Shape,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // The floating look is the light theme's edge. In dark the plain container stands off the photo by colour
    val edge = !CensorkaTheme.colors.isDark
    val container =
        when {
            selected -> MaterialTheme.colorScheme.primary
            edge -> CensorkaTheme.colors.floatingSurface
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .height(Sizes.control)
                .widthIn(min = SegmentWidth)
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
                ).clickable(role = Role.RadioButton, onClick = onClick)
                .semantics {
                    contentDescription = description
                    this.selected = selected
                }.padding(horizontal = Spacing.s14),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        ) {
            content()
        }
    }
}

/** An icon with the form dots, so the unselected shapes without dots are as wide as those with them. */
private val SegmentWidth = Spacing.s14 + IconSizes.medium + FormDotsRoom + Spacing.s14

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

/** A plain tooltip above its anchor that shows an unavailable control's reason, as frame 2 draws on Redo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReasonTooltip(
    reason: String?,
    modifier: Modifier = Modifier,
    content: @Composable (showReason: () -> Unit) -> Unit,
) {
    val tooltip = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()
    ReasonTooltipBox(reason, tooltip, modifier) {
        Box(Modifier.reasonOnHover(tooltip, reason != null)) { content { scope.launch { tooltip.show() } } }
    }
}

/** The tooltip of [ReasonTooltip], centred above [content] and shown through [state]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReasonTooltipBox(
    reason: String?,
    state: TooltipState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above, Spacing.s6),
        tooltip = {
            if (reason != null) TextTooltip(reason)
        },
        state = state,
        modifier = modifier,
        enableUserInput = false,
        content = content,
    )
}

/** What the layer row and the adjust panel call. */
data class LayerOptionsActions(
    /** Shows only for a shape. */
    val onStyleClick: () -> Unit = {},
    val onAdjustClick: () -> Unit = {},
    /** Shows only while a polygon's corners do. */
    val onRemoveCornerClick: () -> Unit = {},
    val onHiddenToggle: () -> Unit = {},
    val onDeleteClick: () -> Unit = {},
    /** Pixels in the image as shown, 1 on tap and [LayerSelection.LONG_NUDGE] on long press. */
    val onNudge: (Point) -> Unit = {},
    val onGrowClick: () -> Unit = {},
    val onShrinkClick: () -> Unit = {},
    /** The step between Shrink and Grow opens the grow step dialog. */
    val onGrowStepClick: () -> Unit = {},
    /** The preview opacity slider moved. */
    val onOpacityChange: (Float) -> Unit = {},
    val onOpacityRelease: () -> Unit = {},
)

/**
 * Frames 10 and 19: the selected layer's name and detail, then Change style for a shape, Adjust, Remove corner while a
 * polygon's corners show, hide and delete.
 * Controls a lock refuses stay tappable and show the lock reason. A [lockedDrag] on the image shows it centred over
 * the row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerOptionsRow(
    selection: LayerSelection,
    actions: LayerOptionsActions,
    modifier: Modifier = Modifier,
    lockedDrag: Boolean = false,
    onLockedDragShow: () -> Unit = {},
    end: (@Composable () -> Unit)? = null,
) {
    val layer = selection.layer ?: return
    val lockReason = (selection.edit as? Availability.Unavailable)?.reason?.text()
    val tooltip = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()
    val currentOnShown by rememberUpdatedState(onLockedDragShow)
    LaunchedEffect(lockedDrag) {
        if (lockedDrag) {
            // Outside this effect, which restarts once the drag is marked shown
            scope.launch { tooltip.show() }
            currentOnShown()
        }
    }
    // Anchored to the whole row, so the reason sits over its middle and not clamped to the screen edge over the pill
    ReasonTooltipBox(lockReason, tooltip, modifier) {
        OptionsRow(gap = Spacing.s2, end = end) {
            SelectionPill(
                title = layer.ref.displayName(),
                detail = layer.styleDetail(),
                modifier = Modifier.reasonOnHover(tooltip, lockReason != null),
            )
            selection.restyle?.let { restyle ->
                RowIconButton(
                    R.drawable.ic_drop,
                    stringResource(R.string.layer_change_style),
                    actions.onStyleClick,
                    availability = restyle,
                )
            }
            RowIconButton(
                R.drawable.ic_adjust,
                stringResource(R.string.layer_adjust),
                actions.onAdjustClick,
                pressed = selection.adjustOpen,
            )
            if (selection.corners) {
                RowIconButton(
                    R.drawable.ic_remove,
                    stringResource(R.string.layer_remove_corner),
                    actions.onRemoveCornerClick,
                    availability = selection.removeCorner,
                )
            }
            if (layer.hidden) {
                RowIconButton(R.drawable.ic_visibility_off, stringResource(R.string.layer_show), actions.onHiddenToggle)
            } else {
                RowIconButton(R.drawable.ic_visibility, stringResource(R.string.layer_hide), actions.onHiddenToggle)
            }
            RowIconButton(
                R.drawable.ic_delete,
                stringResource(R.string.layer_delete),
                actions.onDeleteClick,
                availability = selection.delete,
            )
        }
    }
}

/**
 * The options row of several layers selected together: how many, the eye and delete. The eye is closed while every one
 * of them is [hidden]. None of them is locked.
 */
@Composable
fun GroupOptionsRow(
    count: Int,
    hidden: Boolean,
    onHiddenToggle: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    end: (@Composable () -> Unit)? = null,
) {
    OptionsRow(modifier = modifier, gap = Spacing.s2, end = end) {
        SelectionPill(
            title = pluralStringResource(R.plurals.layers_selected, count, count),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (hidden) {
            RowIconButton(R.drawable.ic_visibility_off, stringResource(R.string.group_show), onHiddenToggle)
        } else {
            RowIconButton(R.drawable.ic_visibility, stringResource(R.string.group_hide), onHiddenToggle)
        }
        RowIconButton(R.drawable.ic_delete, stringResource(R.string.group_delete), onDeleteClick)
    }
}

/** What the options row's buttons act on. */
@Composable
private fun SelectionPill(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    Column(
        modifier =
            Modifier
                .padding(end = Spacing.s4)
                .widthIn(max = OneOffSizes.layerPillMaxWidth)
                .heightIn(min = Sizes.control)
                .background(MaterialTheme.colorScheme.secondaryContainer, CensorkaTheme.extras.chip)
                .then(modifier)
                .padding(horizontal = Spacing.s14),
        verticalArrangement = Arrangement.Center,
    ) {
        val content = MaterialTheme.colorScheme.onSecondaryContainer
        Text(
            text = title,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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

/** Frame 19 as a card over a wide window's options row, `components.panel`. */
@Composable
fun AdjustPanel(
    selection: LayerSelection,
    actions: LayerOptionsActions,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CensorkaTheme.extras.panel,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        AdjustControls(selection, actions, Modifier.padding(horizontal = Spacing.s14, vertical = Spacing.s12))
    }
}

/**
 * Nudge arrows (1 image pixel per tap, 10 on long press), the grow and shrink stepper, the box in the image as shown
 * and the preview opacity slider, which reports once on release.
 */
@Composable
internal fun AdjustControls(
    selection: LayerSelection,
    actions: LayerOptionsActions,
    modifier: Modifier = Modifier,
) {
    val layer = selection.layer ?: return
    Column(modifier) {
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
            onRelease = actions.onOpacityRelease,
            modifier = Modifier.padding(top = Spacing.s10),
        )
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
    val step = selection.growStep
    val stepLabel = pluralStringResource(R.plurals.adjust_grow_step, step, step)
    Row(
        modifier = Modifier.height(Sizes.control).background(MaterialTheme.colorScheme.surfaceContainerHighest, CensorkaTheme.extras.chip),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperKey(R.drawable.ic_remove, pluralStringResource(R.plurals.adjust_shrink, step, step), selection.shrink, actions.onShrinkClick)
        Box(
            modifier =
                Modifier
                    .height(Sizes.control)
                    .widthIn(min = Sizes.controlLarge)
                    .clip(CensorkaTheme.extras.chip)
                    .clickable(role = Role.Button, onClick = actions.onGrowStepClick)
                    .semantics { contentDescription = stepLabel },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.editor_pixels, step),
                style = CensorkaTheme.extras.monoMedium,
                modifier = Modifier.padding(horizontal = Spacing.s6).clearAndSetSemantics {},
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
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
 * reports every move, so the canvas follows it, and [onRelease] makes the moves one step.
 */
@Composable
fun OpacitySlider(
    opacity: Float,
    label: String,
    onChange: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // A slider that leaves mid-move, with its menu or panel, still makes its moves a step
    val release by rememberUpdatedState(onRelease)
    DisposableEffect(Unit) { onDispose { release() } }
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
            Text(
                text = stringResource(R.string.preview_opacity),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.style_strength_value, (opacity * PERCENT).roundToInt()),
                style = CensorkaTheme.extras.monoMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        SheetSlider(value = opacity, onValueChange = onChange, label = label, onRelease = onRelease)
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

private const val PERCENT = 100
