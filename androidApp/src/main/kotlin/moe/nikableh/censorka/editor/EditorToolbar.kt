package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.text

/** What the toolbar's buttons call. */
data class ToolbarActions(
    val onToolSelect: (EditorTool) -> Unit = {},
    val onRulerClick: () -> Unit = {},
    val onCropClick: () -> Unit = {},
    val onStyleClick: () -> Unit = {},
)

/**
 * `components.toolbar` and `components.styleButton` at the side of a wide window. A bar longer than its room scrolls
 * above the style button, which stays in place, and shades the ends that hide something.
 */
@Composable
fun SideToolbar(
    tool: EditorTool,
    newLayerStyle: RedactionStyle,
    actions: ToolbarActions,
    modifier: Modifier = Modifier,
    erasing: Boolean = false,
    rulerOn: Boolean = false,
) {
    val scroll = rememberScrollState()
    Column(modifier, Arrangement.spacedBy(Spacing.s12), Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier.weight(1f, fill = false),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = Elevations.level3,
        ) {
            Column(
                modifier = Modifier.scrollingTools(scroll, vertical = true).width(Sizes.bar).padding(Spacing.s8),
                verticalArrangement = Arrangement.spacedBy(Spacing.s2),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                toolItems(tool, erasing, rulerOn, actions, swipes = scroll.isStill, divider = { ToolbarDivider() })()
            }
        }
        StyleButton(
            style = newLayerStyle,
            onClick = actions.onStyleClick,
            size = Sizes.bar,
            glyphSize = ComponentSizes.styleGlyph,
            shape = MaterialTheme.shapes.largeIncreased,
            elevation = Elevations.level3,
        )
    }
}

/** The same buttons as the docked panel's tool row on a phone, `components.editorPanel`. */
@Composable
fun DockedToolbar(
    tool: EditorTool,
    newLayerStyle: RedactionStyle,
    actions: ToolbarActions,
    erasing: Boolean = false,
    rulerOn: Boolean = false,
) {
    PanelToolRow(
        count = TOOL_COUNT + 1,
        style = {
            StyleButton(
                style = newLayerStyle,
                onClick = actions.onStyleClick,
                size = Sizes.controlLarge,
                glyphSize = IconSizes.large,
                shape = MaterialTheme.shapes.large,
                elevation = Elevations.none,
            )
        },
        tools = toolItems(tool, erasing, rulerOn, actions),
    )
}

/**
 * Hand, Brush, Select and Pointer pick the tool. Brush shows as the eraser while [erasing]. Ruler toggles the ruler,
 * frame 5, and Crop opens frame 12. Without [swipes] an upright drag on Brush is left to the bar's scroll.
 */
private fun toolItems(
    tool: EditorTool,
    erasing: Boolean,
    rulerOn: Boolean,
    actions: ToolbarActions,
    swipes: Boolean = true,
    divider: @Composable () -> Unit = {},
): @Composable () -> Unit =
    {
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
                onClick = { actions.onToolSelect(option) },
                modifier = Modifier.scrolledIntoView(tool == option),
                // Only a picked brush switches on a tap, so only then do the dots promise it
                secondForm = erasing.takeIf { option == EditorTool.Brush && tool == option },
                swipes = swipes,
            )
        }
        divider()
        RulerToggle(on = rulerOn, onClick = actions.onRulerClick)
        divider()
        ToolItem(
            icon = R.drawable.ic_crop,
            label = stringResource(R.string.editor_crop),
            selected = false,
            onClick = actions.onCropClick,
        )
    }

/** The tools that scroll when the window is too small for them, with the ends that hide something shaded. */
@Composable
internal fun Modifier.scrollingTools(
    scroll: ScrollState,
    vertical: Boolean,
): Modifier =
    shadedEnds(scroll, vertical, MaterialTheme.colorScheme.outlineVariant)
        .then(if (vertical) Modifier.verticalScroll(scroll) else Modifier.horizontalScroll(scroll))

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

private const val TOOL_COUNT = 6

/** How tall the whole vertical toolbar is: the bar with its six items and two dividers, and the style button. */
internal val SideToolbarLength =
    Spacing.s8 * 2 + Sizes.controlLarge * TOOL_COUNT + Spacing.s2 * 7 + Strokes.hairline * 2 + Spacing.s12 + Sizes.bar

@Composable
private fun ToolItem(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondForm: Boolean? = null,
    swipes: Boolean = false,
) {
    val shape = if (selected) MaterialTheme.shapes.large else CircleShape
    val content = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        modifier =
            modifier
                .size(Sizes.controlLarge)
                .clip(shape)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                .formSwipe(enabled = swipes && secondForm != null, onSwipe = onClick)
                .combinedClickable(role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(targetState = icon, transitionSpec = { formChange(down = secondForm == true) }, label = "tool form") { shown ->
            Icon(painterResource(shown), contentDescription = null, tint = content, modifier = Modifier.size(IconSizes.large))
        }
        if (secondForm != null) {
            CompositionLocalProvider(LocalContentColor provides content) {
                FormDots(secondForm, Modifier.align(Alignment.CenterEnd).padding(end = Spacing.s4))
            }
        }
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
private fun ToolbarDivider() {
    Box(
        Modifier
            .size(ComponentSizes.toolbarDividerHeight, Strokes.hairline)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun StyleButton(
    style: RedactionStyle,
    onClick: () -> Unit,
    size: Dp,
    glyphSize: Dp,
    shape: Shape,
    elevation: Dp,
) {
    val description = stringResource(R.string.editor_style_button, style.text())
    Surface(
        onClick = onClick,
        modifier = Modifier.size(size).semantics { contentDescription = description },
        shape = shape,
        color = MaterialTheme.colorScheme.tertiary,
        shadowElevation = elevation,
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
                    .size(glyphSize)
                    .background(glyph, RoundedCornerShape(glyphSize / 4)),
            )
        }
    }
}
