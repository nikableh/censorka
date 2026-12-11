package moe.nikableh.censorka.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * [lead] then [trail] on one line, [lead] taking the width left over. When [lead] would have to wrap or cut its text
 * to fit, [trail] moves to a line of its own under it, at the end, so a long language never cuts a label.
 */
@Composable
fun EndWrapRow(
    gap: Dp,
    lineGap: Dp,
    lead: @Composable () -> Unit,
    trail: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(lead, trail), modifier = modifier) { (leadMeasurables, trailMeasurables), constraints ->
        val gapPx = gap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val trailMeasurable = trailMeasurables.single()
        // A trail that wraps by itself measures narrower once wrapped, so its one line width decides
        val trailWidth = trailMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val trailPlaceable = trailMeasurable.measure(loose)
        val leadMeasurable = leadMeasurables.single()
        val width = constraints.maxWidth
        val besideWidth = width - gapPx - trailPlaceable.width
        val oneLine = leadMeasurable.maxIntrinsicWidth(Constraints.Infinity) <= width - gapPx - trailWidth
        if (oneLine) {
            val leadPlaceable = leadMeasurable.measure(loose.copy(minWidth = besideWidth, maxWidth = besideWidth))
            val height = maxOf(leadPlaceable.height, trailPlaceable.height, constraints.minHeight)
            layout(width, height) {
                leadPlaceable.place(0, (height - leadPlaceable.height) / 2)
                trailPlaceable.place(width - trailPlaceable.width, (height - trailPlaceable.height) / 2)
            }
        } else {
            val leadPlaceable = leadMeasurable.measure(loose.copy(minWidth = width, maxWidth = width))
            val trailTop = leadPlaceable.height + lineGap.roundToPx()
            val height = maxOf(trailTop + trailPlaceable.height, constraints.minHeight)
            layout(width, height) {
                leadPlaceable.place(0, 0)
                trailPlaceable.place(width - trailPlaceable.width, trailTop)
            }
        }
    }
}
