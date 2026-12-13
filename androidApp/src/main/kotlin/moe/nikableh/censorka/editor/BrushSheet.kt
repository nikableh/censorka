package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.theme.Spacing
import kotlin.math.roundToInt

/** Callbacks of the brush sheet, frame 4. */
data class BrushSheetActions(
    val onSizeChange: (Float) -> Unit = {},
    val onCapsSelect: (EndCaps) -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** Frame 4, without its preview box and its switch. */
@Composable
fun BrushSheet(
    brush: Brush,
    actions: BrushSheetActions,
    modifier: Modifier = Modifier,
    inPanel: Boolean = false,
) {
    EditorBottomSheet(onDismiss = actions.onDismiss, modifier = modifier, inPanel = inPanel) {
        SheetTitle(stringResource(R.string.brush_title))
        val sizeLabel = stringResource(R.string.brush_size)
        val size = brush.sizePercent.roundToInt()
        ValueLabel(sizeLabel, stringResource(R.string.editor_brush_size, size), Modifier.padding(top = Spacing.s16))
        SheetSlider(
            value = Brush.sizeScale.position(brush.sizePercent),
            onValueChange = {
                val percent = Brush.sizeScale.valueAt(it).roundToInt()
                actions.onSizeChange(percent.toFloat())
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
    }
}
