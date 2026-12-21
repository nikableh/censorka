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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import kotlinx.coroutines.launch
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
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

/**
 * `components.toolbar` and `components.styleButton`, frame 2. The style button opens frame 3 and Ruler toggles the
 * ruler, frame 5. Hand, Brush, Select and Pointer pick the tool, and Brush shows as the eraser while [erasing]. Crop opens frame 12. [vertical] stands it at the side of
 * a wide window. A bar longer than its room scrolls beside the style button, which stays in place, and shades the ends
 * that hide something.
 */
@Composable
fun EditorToolbar(
    tool: EditorTool,
    newLayerStyle: RedactionStyle,
    onStyleClick: () -> Unit,
    modifier: Modifier = Modifier,
    erasing: Boolean = false,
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
                    if (erasing) {
                        Triple(EditorTool.Brush, R.drawable.ic_eraser, R.string.editor_tool_eraser)
                    } else {
                        Triple(EditorTool.Brush, R.drawable.ic_brush, R.string.editor_tool_brush)
                    },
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
