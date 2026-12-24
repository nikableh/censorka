package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape

/** What a run of moves, resizes and turns did to a layer: the shape it [start]ed from and the [degrees] it turned since. */
data class TransformRun(
    val start: LayerShape,
    val degrees: Float,
)

/**
 * The run of moves, resizes and turns of the layer [id] that ends at the current step, going back no further than step
 * [from]. Another change of its shape, such as a stroke or a corner edit, ends the run before it.
 */
fun History.transformRun(
    id: LayerId,
    from: Int,
): TransformRun? {
    var start = document.layer(id)?.shape ?: return null
    var degrees = 0f
    for (i in current downTo from + 1) {
        val before = steps[i - 1].document.layer(id)?.shape ?: break
        if (before == start) continue
        degrees +=
            when (val label = steps[i].label) {
                is HistoryLabel.Move, is HistoryLabel.Resize -> 0f
                is HistoryLabel.Rotate -> label.degrees
                is HistoryLabel.Transform -> label.degrees
                else -> break
            }
        start = before
    }
    return TransformRun(start, degrees)
}
