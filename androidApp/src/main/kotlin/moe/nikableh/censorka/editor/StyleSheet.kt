package moe.nikableh.censorka.editor

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.theme.ArtColors
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.StyleSheetState
import moe.nikableh.censorka.ui.editor.StyleTarget
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/** Callbacks of the style sheet, frames 3, 4 and 32. */
data class StyleSheetActions(
    val onKindSelect: (StyleKind) -> Unit = {},
    val onStrengthChange: (Float) -> Unit = {},
    val onColourSelect: (Int) -> Unit = {},
    val onBrushCapsSelect: (EndCaps) -> Unit = {},
    val onCustomColourClick: () -> Unit = {},
    val onEyedropperClick: () -> Unit = {},
    val onStrengthPickClick: () -> Unit = {},
    val onHintDismiss: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/**
 * Frames 3, 4 and 32, the style the next stroke or shape gets, or the selected shape's, and the end caps. Solid shows the colour row, blur and
 * pixelate the strength slider and the hint, smart fill nothing more. The end caps come under them.
 * [StyleSheetState.target] leaves the end caps out for shapes, and the style out for the eraser.
 *
 * The four styles sit at the edge the container hangs from, so they stay under the finger while the controls of each
 * style change height. That is the bottom of a sheet and the top of a side panel.
 *
 * A drag anywhere but around a slider moves the sheet, see [holdsSheet]. A panel does not move, and there the same drag
 * scrolls.
 *
 * [onTallestHeightChange] gets the height a sheet for shapes has with the style that makes it tallest, whichever is
 * selected.
 */
@Composable
fun StyleSheet(
    state: StyleSheetState,
    recentColours: List<Int>,
    showHint: Boolean,
    actions: StyleSheetActions,
    modifier: Modifier = Modifier,
    inPanel: Boolean = false,
    onTallestHeightChange: (Int) -> Unit = {},
) {
    val hasStrength = state.style.hasStrength
    val hint = showHint && hasStrength
    val title =
        stringResource(
            when (state.target) {
                StyleTarget.Shapes -> R.string.style_title
                StyleTarget.Brush -> R.string.editor_tool_brush
                StyleTarget.Eraser -> R.string.editor_tool_eraser
            },
        )
    if (state.target == StyleTarget.Eraser) {
        EditorBottomSheet(onDismiss = actions.onDismiss, modifier = modifier, inPanel = inPanel) {
            SheetTitle(title)
            BrushRows(state, actions)
        }
    } else if (inPanel) {
        EditorBottomSheet(onDismiss = actions.onDismiss, modifier = modifier, inPanel = true) {
            SheetTitle(title)
            StyleCards(state.style.kind, actions.onKindSelect, Modifier.padding(top = Spacing.s16))
            StyleControls(state, recentColours, actions, inPanel = true)
            if (hint) StyleHint(actions.onHintDismiss)
            BrushRows(state, actions)
        }
    } else {
        // The content is measured before the sheet reports its size, so the two belong together
        var toTallest by remember { mutableIntStateOf(0) }
        EditorBottomSheet(
            onDismiss = actions.onDismiss,
            modifier = modifier.onSizeChanged { onTallestHeightChange(it.height + toTallest) },
            footer = {
                SectionGap(holdsSheet = hasStrength && state.target == StyleTarget.Shapes)
                StyleCards(state.style.kind, actions.onKindSelect)
            },
        ) {
            SheetTitle(title)
            if (state.target == StyleTarget.Shapes) {
                MeasuredForEveryStyle(state.style, onRoomChange = { toTallest = it }) { style ->
                    if (showHint && style.hasStrength) StyleHint(actions.onHintDismiss)
                    StyleControls(state.copy(style = style), recentColours, actions, inPanel = false)
                }
            } else {
                if (hint) StyleHint(actions.onHintDismiss)
                StyleControls(state, recentColours, actions, inPanel = false)
                BrushRows(state, actions, underStrength = hasStrength)
            }
        }
    }
}

private val RedactionStyle.hasStrength get() = this is RedactionStyle.Blur || this is RedactionStyle.Pixelate

private val EveryStyle = listOf(RedactionStyle.Solid(), RedactionStyle.Blur(), RedactionStyle.Pixelate(), RedactionStyle.SmartFill)

/**
 * Shows [content] for [selected] and measures it for every other style without placing it. [onRoomChange] gets how much
 * taller than the shown one the tallest is.
 */
@Composable
private fun MeasuredForEveryStyle(
    selected: RedactionStyle,
    onRoomChange: (Int) -> Unit,
    content: @Composable ColumnScope.(RedactionStyle) -> Unit,
) {
    Layout(
        content = {
            (listOf(selected) + EveryStyle).forEachIndexed { index, style ->
                Column(if (index == 0) Modifier else Modifier.clearAndSetSemantics {}) { content(style) }
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val shown = placeables.first()
        onRoomChange(placeables.maxOf { it.height } - shown.height)
        layout(shown.width, shown.height) { shown.place(0, 0) }
    }
}

/** What only the selected style has: a colour, a strength or nothing. */
@Composable
private fun ColumnScope.StyleControls(
    state: StyleSheetState,
    recentColours: List<Int>,
    actions: StyleSheetActions,
    inPanel: Boolean,
) {
    when (val style = state.style) {
        is RedactionStyle.Solid -> {
            ValueLabel(stringResource(R.string.style_colour), colourLabel(style.rgb), Modifier.padding(top = Spacing.s20))
            ColourRow(
                selectedRgb = style.rgb,
                recentColours = recentColours,
                onColourSelect = actions.onColourSelect,
                onCustomClick = actions.onCustomColourClick,
                onEyedropperClick = actions.onEyedropperClick,
                modifier = Modifier.padding(top = Spacing.s12),
            )
        }

        is RedactionStyle.Blur -> {
            StrengthControl(style.strength, state.strengthPick, actions, inPanel)
        }

        is RedactionStyle.Pixelate -> {
            StrengthControl(style.strength, state.strengthPick, actions, inPanel)
        }

        RedactionStyle.SmartFill -> {
            Unit
        }
    }
}

private fun Modifier.aroundSlider(inPanel: Boolean): Modifier = if (inPanel) this else holdsSheet()

/** The space between two sections, which [holdsSheet] under a slider. */
@Composable
private fun SectionGap(holdsSheet: Boolean) {
    Spacer((if (holdsSheet) Modifier.holdsSheet() else Modifier).fillMaxWidth().height(Spacing.s20))
}

/** Frame 4's end caps, which shapes have none of. [underStrength] says that a sheet's strength slider is right above. */
@Composable
private fun ColumnScope.BrushRows(
    state: StyleSheetState,
    actions: StyleSheetActions,
    underStrength: Boolean = false,
) {
    if (state.target == StyleTarget.Shapes) return
    SectionGap(holdsSheet = underStrength)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        ValueLabel(stringResource(R.string.brush_caps), null)
        SegmentedRow(
            options = listOf(stringResource(R.string.brush_caps_round), stringResource(R.string.brush_caps_flat)),
            selected = EndCaps.entries.indexOf(state.brush.caps),
            onSelect = { actions.onBrushCapsSelect(EndCaps.entries[it]) },
        )
    }
}

@Composable
private fun StrengthControl(
    strength: Float,
    pick: Availability,
    actions: StyleSheetActions,
    inPanel: Boolean,
) {
    val label = stringResource(R.string.style_strength)
    Column(Modifier.aroundSlider(inPanel).padding(top = Spacing.s20)) {
        ValueLabel(label, stringResource(R.string.style_strength_value, (strength * 100).roundToInt()))
        Row(
            modifier = Modifier.padding(top = Spacing.s8),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SheetSlider(value = strength, onValueChange = actions.onStrengthChange, label = label, modifier = Modifier.weight(1f))
            SheetIconButton(R.drawable.ic_colorize, stringResource(R.string.strength_pick), actions.onStrengthPickClick, pick)
        }
    }
}

@Composable
private fun StyleHint(onDismiss: () -> Unit) {
    InfoBanner(
        text = stringResource(R.string.style_hint),
        action = stringResource(R.string.style_hint_dismiss),
        onAction = onDismiss,
        modifier = Modifier.padding(top = Spacing.s20),
    )
}

/** Frame 3's two by two grid of style cards with drawn previews. */
@Composable
private fun StyleCards(
    selected: StyleKind,
    onSelect: (StyleKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s12)) {
        StyleKind.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
                pair.forEach { kind ->
                    StyleCard(kind, kind == selected, { onSelect(kind) }, Modifier.weight(1f))
                }
            }
        }
    }
}

/** `components.styleCard`. */
@Composable
private fun StyleCard(
    kind: StyleKind,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .height(ComponentSizes.styleCardHeight)
                .clip(CensorkaTheme.extras.panel)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = CensorkaTheme.extras.panel,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = if (selected) BorderStroke(Strokes.regular, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(modifier = Modifier.padding(Spacing.s8), verticalArrangement = Arrangement.spacedBy(Spacing.s6)) {
            val edge = MaterialTheme.colorScheme.outlineVariant
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(ComponentSizes.styleCardTile)
                    .clip(MaterialTheme.shapes.large)
                    .border(Strokes.hairline, edge, MaterialTheme.shapes.large),
            ) { styleTile(kind) }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = kind.title(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(IconSizes.small),
                    )
                }
            }
        }
    }
}

// The tiles are drawn on a 156 unit wide card, as frame 3 draws them, and scaled to the card's width.
private const val TILE_UNITS = 156f

/** Frame 3's CSS blur(3.5px) as a mask filter radius, which Skia turns into sigma as 0.57735 r + 0.5. */
private const val BLUR_RADIUS = 5.2f

private fun DrawScope.styleTile(kind: StyleKind) {
    val unit = size.width / TILE_UNITS
    drawRect(ArtColors.tilePaper)
    scale(unit, pivot = Offset.Zero) {
        val corner = CornerRadius(2f)
        drawRoundRect(ArtColors.tileText, Offset(12f, 22f), Size(30f, 9f), corner)
        drawRoundRect(ArtColors.tileText, Offset(116f, 22f), Size(28f, 9f), corner)
        when (kind) {
            StyleKind.Solid -> {
                drawRect(ArtColors.bar, Offset(48f, 15f), Size(62f, 22f))
            }

            StyleKind.Blur -> {
                drawIntoCanvas { canvas ->
                    val paint =
                        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = ArtColors.tileText.toArgb()
                            maskFilter = BlurMaskFilter(BLUR_RADIUS, BlurMaskFilter.Blur.NORMAL)
                        }
                    listOf(50f, 82f).forEach { x -> canvas.nativeCanvas.drawRoundRect(x, 22f, x + 26f, 31f, 2f, 2f, paint) }
                }
            }

            StyleKind.Pixelate -> {
                ArtColors.tileBlocks.forEachIndexed { i, colour ->
                    drawRect(colour, Offset(49f + (i % 6) * 10f, 16f + (i / 6) * 10f), Size(10f, 10f))
                }
            }

            StyleKind.SmartFill -> {
                drawRect(ArtColors.tileSmartFill, Offset(48f, 15f), Size(62f, 22f))
                drawRect(
                    ArtColors.tileSmartFillEdge,
                    Offset(48.5f, 15.5f),
                    Size(61f, 21f),
                    style = Stroke(width = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f))),
                )
            }
        }
    }
}

@Composable
fun StyleKind.title(): String =
    stringResource(
        when (this) {
            StyleKind.Solid -> R.string.style_name_solid
            StyleKind.Blur -> R.string.style_name_blur
            StyleKind.Pixelate -> R.string.style_name_pixelate
            StyleKind.SmartFill -> R.string.style_name_smart_fill
        },
    )
