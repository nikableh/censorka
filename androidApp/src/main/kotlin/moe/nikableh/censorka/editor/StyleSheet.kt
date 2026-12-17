package moe.nikableh.censorka.editor

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.theme.ArtColors
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.BrushControls
import moe.nikableh.censorka.ui.editor.StyleSheetState
import moe.nikableh.censorka.ui.editor.StyleTarget
import moe.nikableh.censorka.ui.text
import kotlin.math.roundToInt

/** Callbacks of the style sheets, frames 3, 4, 32 and 35. */
data class StyleSheetActions(
    val onKindSelect: (StyleKind) -> Unit = {},
    val onStrengthChange: (Float) -> Unit = {},
    val onColourSelect: (Int) -> Unit = {},
    val onWidthChange: (Float) -> Unit = {},
    /** The brush size in whole percent. */
    val onBrushSizeChange: (Float) -> Unit = {},
    val onBrushCapsSelect: (EndCaps) -> Unit = {},
    val onCustomColourClick: () -> Unit = {},
    /** Null leaves the eyedropper out. */
    val onEyedropperClick: (() -> Unit)? = {},
    val onHintDismiss: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/**
 * Frames 3, 4 and 32 for the new layer style and the brush, frame 35 for one layer. Solid shows the colour row, blur
 * and pixelate the strength slider and the hint, smart fill nothing more. The brush size and end caps come under them.
 * A locked layer shows why and every control stays still.
 *
 * The four styles sit at the edge the container hangs from, so they stay under the finger while the controls of each
 * style change height. That is the bottom of a sheet and the top of a side panel.
 */
@Composable
fun StyleSheet(
    state: StyleSheetState,
    recentColours: List<Int>,
    showHint: Boolean,
    actions: StyleSheetActions,
    modifier: Modifier = Modifier,
    inPanel: Boolean = false,
) {
    val hint = showHint && (state.style is RedactionStyle.Blur || state.style is RedactionStyle.Pixelate)
    if (inPanel) {
        EditorBottomSheet(onDismiss = actions.onDismiss, modifier = modifier, inPanel = true) {
            StyleHeading(state.target)
            StylePicker(state, actions.onKindSelect, Modifier.padding(top = Spacing.s16))
            LockedReason(state.edit)
            WidthControl(state, actions.onWidthChange)
            StyleControls(state, recentColours, actions)
            if (hint) StyleHint(actions.onHintDismiss)
            BrushRows(state.brush, actions)
        }
    } else {
        EditorBottomSheet(
            onDismiss = actions.onDismiss,
            modifier = modifier,
            footer = {
                WidthControl(state, actions.onWidthChange)
                LockedReason(state.edit)
                StylePicker(state, actions.onKindSelect, Modifier.padding(top = Spacing.s20))
            },
        ) {
            StyleHeading(state.target)
            if (hint) StyleHint(actions.onHintDismiss)
            StyleControls(state, recentColours, actions)
            BrushRows(state.brush, actions)
        }
    }
}

@Composable
private fun ColumnScope.StyleHeading(target: StyleTarget) {
    when (target) {
        StyleTarget.NewLayers -> {
            SheetTitle(stringResource(R.string.style_title))
        }

        is StyleTarget.Layer -> {
            SheetTitle(target.layer.displayName())
            Text(
                text = stringResource(R.string.layer_style_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.s4),
            )
        }
    }
}

/** Cards for the new layer style, a segmented row for one layer. */
@Composable
private fun StylePicker(
    state: StyleSheetState,
    onSelect: (StyleKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = state.style.kind
    val enabled = state.edit.isAvailable
    when (state.target) {
        StyleTarget.NewLayers -> {
            StyleCards(selected, enabled, onSelect, modifier)
        }

        is StyleTarget.Layer -> {
            SegmentedRow(
                options = StyleKind.entries.map { it.title() },
                selected = StyleKind.entries.indexOf(selected),
                onSelect = { onSelect(StyleKind.entries[it]) },
                enabled = enabled,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun LockedReason(edit: Availability) {
    (edit as? Availability.Unavailable)?.let { ReasonText(it.reason.text(), Modifier.padding(top = Spacing.s8)) }
}

@Composable
private fun ColumnScope.WidthControl(
    state: StyleSheetState,
    onWidthChange: (Float) -> Unit,
) {
    val (width, scale) = state.strokeWidth ?: return
    val label = stringResource(R.string.style_width)
    ValueLabel(label, stringResource(R.string.editor_pixels, width.roundToInt()), Modifier.padding(top = Spacing.s20))
    SheetSlider(
        value = scale.position(width),
        onValueChange = { onWidthChange(scale.valueAt(it).roundToInt().toFloat()) },
        label = label,
        enabled = state.edit.isAvailable,
        modifier = Modifier.padding(top = Spacing.s6),
    )
}

/** What only the selected style has: a colour, a strength or nothing. */
@Composable
private fun ColumnScope.StyleControls(
    state: StyleSheetState,
    recentColours: List<Int>,
    actions: StyleSheetActions,
) {
    val enabled = state.edit.isAvailable
    when (val style = state.style) {
        is RedactionStyle.Solid -> {
            ValueLabel(stringResource(R.string.style_colour), colourLabel(style.rgb), Modifier.padding(top = Spacing.s20))
            ColourRow(
                selectedRgb = style.rgb,
                recentColours = recentColours,
                onColourSelect = actions.onColourSelect,
                onCustomClick = actions.onCustomColourClick,
                onEyedropperClick = actions.onEyedropperClick,
                enabled = enabled,
                modifier = Modifier.padding(top = Spacing.s12),
            )
        }

        is RedactionStyle.Blur -> {
            StrengthControl(style.strength, enabled, actions.onStrengthChange)
        }

        is RedactionStyle.Pixelate -> {
            StrengthControl(style.strength, enabled, actions.onStrengthChange)
        }

        RedactionStyle.SmartFill -> {
            Unit
        }
    }
}

/** Frame 4's rows. The size reads in image pixels in the editor and as a share of the image in Settings. */
@Composable
private fun ColumnScope.BrushRows(
    controls: BrushControls?,
    actions: StyleSheetActions,
) {
    val (brush, imageSize) = controls ?: return
    val sizeLabel = stringResource(R.string.brush_size)
    val percent = brush.sizePercent.roundToInt()
    val size =
        if (imageSize == null) {
            stringResource(R.string.brush_size_of_image, percent)
        } else {
            stringResource(R.string.editor_pixels, brush.imageWidth(imageSize).roundToInt())
        }
    ValueLabel(sizeLabel, size, Modifier.padding(top = Spacing.s20))
    SheetSlider(
        value = Brush.sizeScale.position(brush.sizePercent),
        onValueChange = {
            actions.onBrushSizeChange(
                Brush.sizeScale
                    .valueAt(it)
                    .roundToInt()
                    .toFloat(),
            )
        },
        label = sizeLabel,
        modifier = Modifier.padding(top = Spacing.s6),
    )
    Column(Modifier.padding(top = Spacing.s20), verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        ValueLabel(stringResource(R.string.brush_caps), null)
        SegmentedRow(
            options = listOf(stringResource(R.string.brush_caps_round), stringResource(R.string.brush_caps_flat)),
            selected = EndCaps.entries.indexOf(brush.caps),
            onSelect = { actions.onBrushCapsSelect(EndCaps.entries[it]) },
        )
    }
}

@Composable
private fun ColumnScope.StrengthControl(
    strength: Float,
    enabled: Boolean,
    onStrengthChange: (Float) -> Unit,
) {
    val label = stringResource(R.string.style_strength)
    ValueLabel(
        label,
        stringResource(R.string.style_strength_value, (strength * 100).roundToInt()),
        Modifier.padding(top = Spacing.s20),
    )
    SheetSlider(
        value = strength,
        onValueChange = onStrengthChange,
        label = label,
        enabled = enabled,
        modifier = Modifier.padding(top = Spacing.s8),
    )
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
    enabled: Boolean,
    onSelect: (StyleKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s12)) {
        StyleKind.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
                pair.forEach { kind ->
                    StyleCard(kind, kind == selected, enabled, { onSelect(kind) }, Modifier.weight(1f))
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
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .height(ComponentSizes.styleCardHeight)
                .clip(CensorkaTheme.extras.panel)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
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
