package moe.nikableh.censorka.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.theme.ArtColors
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Spacing
import kotlin.math.roundToInt

/** Callbacks of the brush sheet, frame 4. */
data class BrushSheetActions(
    val onWidthChange: (Float) -> Unit = {},
    val onCapsSelect: (EndCaps) -> Unit = {},
    val onFixedSizeToggle: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** Frame 4. The preview stroke crosses a line of text at the brush's width with its end caps. */
@Composable
fun BrushSheet(
    brush: Brush,
    actions: BrushSheetActions,
    modifier: Modifier = Modifier,
    inPanel: Boolean = false,
) {
    EditorBottomSheet(onDismiss = actions.onDismiss, modifier = modifier, inPanel = inPanel) {
        SheetTitle(stringResource(R.string.brush_title))
        BrushPreview(brush, Modifier.padding(top = Spacing.s16))
        val sizeLabel = stringResource(R.string.brush_size)
        val width = brush.width.roundToInt()
        ValueLabel(sizeLabel, stringResource(R.string.editor_brush_size, width), Modifier.padding(top = Spacing.s20))
        SheetSlider(
            value = Brush.widthScale.position(brush.width),
            onValueChange = {
                actions.onWidthChange(
                    Brush.widthScale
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
                onSelect = { actions.onCapsSelect(EndCaps.entries[it]) },
            )
        }
        SwitchRow(
            title = stringResource(R.string.brush_fixed_size),
            supporting = stringResource(R.string.brush_fixed_size_supporting),
            checked = brush.fixedSizeOnScreen,
            onToggle = actions.onFixedSizeToggle,
            modifier = Modifier.padding(top = Spacing.s20),
        )
    }
}

// Drawn on a 350 by 80 unit box, as in frame 4, and scaled to the sheet's width
private const val PREVIEW_UNITS = 350f
private const val PREVIEW_MIDDLE = 40f

/** The largest stroke the 80 unit box shows whole, leaving 8 above and below. */
private const val PREVIEW_MAX_WIDTH = 64f

/** Up to here the preview is at the brush's own width, which covers frame 4's 24 px. */
private const val PREVIEW_EXACT_WIDTH = 32f

/**
 * The preview's stroke for a brush of [width]. Wide brushes do not fit the box, so past [PREVIEW_EXACT_WIDTH] the
 * rest of the box is spread over the rest of the slider, and every step of the slider still grows the stroke.
 */
internal fun brushPreviewWidth(width: Float): Float {
    if (width <= PREVIEW_EXACT_WIDTH) return width.coerceAtLeast(1f)
    val start = Brush.widthScale.position(PREVIEW_EXACT_WIDTH)
    val past = (Brush.widthScale.position(width) - start) / (1f - start)
    return PREVIEW_EXACT_WIDTH + past * (PREVIEW_MAX_WIDTH - PREVIEW_EXACT_WIDTH)
}

@Composable
private fun BrushPreview(
    brush: Brush,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier
            .fillMaxWidth()
            .height(ComponentSizes.brushPreviewHeight)
            .clip(CensorkaTheme.extras.panel)
            .clearAndSetSemantics {},
    ) {
        drawRect(ArtColors.tilePaper)
        scale(size.width / PREVIEW_UNITS, pivot = Offset.Zero) {
            val corner = CornerRadius(2f)
            listOf(24f to 46f, 78f to 72f, 158f to 52f, 218f to 82f, 308f to 18f).forEach { (x, w) ->
                drawRoundRect(ArtColors.tileText, Offset(x, 36f), Size(w, 9f), corner)
            }
            val width = brushPreviewWidth(brush.width)
            val cap = if (brush.caps == EndCaps.Round) StrokeCap.Round else StrokeCap.Butt
            val inset = if (cap == StrokeCap.Round) width / 2 else 0f
            drawLine(ArtColors.bar, Offset(70f + inset, PREVIEW_MIDDLE), Offset(240f - inset, PREVIEW_MIDDLE), width, cap)
        }
    }
}
