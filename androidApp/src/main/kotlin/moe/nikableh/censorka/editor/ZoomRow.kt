package moe.nikableh.censorka.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/**
 * The line under the top bar, or over crop's ruler with the angle as its pill: [zoom] at the start and [pill] centred in the width after [startInset], and
 * [end] at the end. Any may be empty. The zoom chip widens with its numbers, so [pill] moves towards the end rather than under it. [end] gives way to a
 * [pill] that does not fit between the two, and is offered no more room than [zoom] leaves.
 */
@Composable
internal fun ZoomRow(
    zoom: @Composable () -> Unit,
    pill: @Composable () -> Unit,
    startInset: Dp,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit = {},
) {
    Layout(contents = listOf(zoom, pill, end), modifier = modifier) { (zoomMeasurables, pillMeasurables, endMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val zoomPlaceable = zoomMeasurables.firstOrNull()?.measure(loose)
        val pillMin = if (zoomPlaceable == null) 0 else zoomPlaceable.width + Spacing.s8.roundToPx()
        val width = constraints.maxWidth
        val pillPlaceable = pillMeasurables.firstOrNull()?.measure(loose.copy(maxWidth = (width - pillMin).coerceAtLeast(0)))
        val endPlaceable = endMeasurables.firstOrNull()?.measure(loose.copy(maxWidth = (width - pillMin).coerceAtLeast(0)))
        val endRoom = if (endPlaceable == null) 0 else endPlaceable.width + Spacing.s8.roundToPx()
        val endShows = pillPlaceable == null || pillMin + pillPlaceable.width + endRoom <= width
        val pillMax = width - (if (endShows) endRoom else 0) - (pillPlaceable?.width ?: 0)
        val height = Sizes.control.roundToPx()
        layout(width, height) {
            zoomPlaceable?.placeRelative(0, (height - zoomPlaceable.height) / 2)
            pillPlaceable?.placeRelative(
                x = ((width + startInset.roundToPx() - pillPlaceable.width) / 2).coerceIn(pillMin, pillMax.coerceAtLeast(pillMin)),
                y = (height - pillPlaceable.height) / 2,
            )
            if (endPlaceable != null && endShows) {
                endPlaceable.placeRelative(width - endPlaceable.width, (height - endPlaceable.height) / 2)
            }
        }
    }
}
