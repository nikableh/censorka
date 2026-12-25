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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.LayerShape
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

/** What the layer row calls. */
data class LayerOptionsActions(
    /** Shows only for a shape. */
    val onStyleClick: () -> Unit = {},
    /** Shows only for a text. */
    val onTextSettingsClick: () -> Unit = {},
    val onTransformClick: () -> Unit = {},
    /** Shows only while a polygon's corners do. */
    val onRemoveCornerClick: () -> Unit = {},
    val onHiddenToggle: () -> Unit = {},
    val onDeleteClick: () -> Unit = {},
)

/**
 * Frames 10 and 19: the selected layer's name and detail, then Change style for a shape, Transform, Remove corner while a
 * polygon's corners show, hide and delete. Transform has a badge while a lock holds any of its controls.
 * Controls a lock refuses stay tappable and show the lock reason. A drag on the image refused for [refusedDrag] shows
 * that reason centred over the row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerOptionsRow(
    selection: LayerSelection,
    actions: LayerOptionsActions,
    modifier: Modifier = Modifier,
    refusedDrag: UnavailableReason? = null,
    onRefusedDragShow: () -> Unit = {},
    end: (@Composable () -> Unit)? = null,
) {
    val layer = selection.layer ?: return
    val lockReason = (selection.edit as? Availability.Unavailable)?.reason?.text()
    val tooltip = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()
    val currentOnShown by rememberUpdatedState(onRefusedDragShow)
    // Kept while its tooltip is up, after the drag is marked shown
    var refusal by remember(selection.id) { mutableStateOf(refusedDrag) }
    LaunchedEffect(refusedDrag) {
        if (refusedDrag != null) {
            refusal = refusedDrag
            // Outside this effect, which restarts once the drag is marked shown
            scope.launch { tooltip.show() }
            currentOnShown()
        }
    }
    // Anchored to the whole row, so the reason sits over its middle and not clamped to the screen edge over the pill
    ReasonTooltipBox(lockReason ?: refusal?.text(), tooltip, modifier) {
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
            if (layer.shape is LayerShape.Text) {
                RowIconButton(
                    R.drawable.ic_tune,
                    stringResource(R.string.text_settings),
                    actions.onTextSettingsClick,
                    availability = selection.edit,
                )
            }
            Box {
                val locked = selection.locks.isNotEmpty()
                RowIconButton(
                    R.drawable.ic_transform,
                    stringResource(if (locked) R.string.layer_transform_locked else R.string.layer_transform),
                    actions.onTransformClick,
                    pressed = selection.transform != null,
                )
                if (locked) {
                    Badge(Modifier.align(Alignment.TopEnd).offset(x = Spacing.s4, y = -Spacing.s4)) {
                        Icon(
                            painterResource(R.drawable.ic_lock),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(OneOffSizes.lockBadgeIcon),
                        )
                    }
                }
            }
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

/**
 * Frame 20: "Preview opacity" with the percentage, the slider and the note that export stays opaque. The slider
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
    // A slider that leaves mid-move, with its menu, still makes its moves a step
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
