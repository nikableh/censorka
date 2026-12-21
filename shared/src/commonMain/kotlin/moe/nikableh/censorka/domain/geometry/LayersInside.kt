package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape

/**
 * The visible, unlocked layers that lie whole inside [frame], bottom first. [frame] is the four corners, in order, of a
 * rectangle turned any way, in source pixels. A layer goes by what it shows, so what erases took off it or the crop
 * cuts away may lie outside, and a layer with nothing left to show is never inside.
 */
fun Document.layersInside(frame: List<Point>): List<LayerId> {
    require(frame.size == 4) { "A rectangle has four corners" }
    // A frame with no width or no height holds nothing, and its sides face nowhere
    if (frame[0].distanceTo(frame[1]) < MIN_LAYER_SIZE || frame[1].distanceTo(frame[2]) < MIN_LAYER_SIZE) return emptyList()
    val shown = shownOutline(imageSize, transform)
    return layers.filter { !it.hidden && !it.locked && it.shape.liesInside(frame, shown) }.map(Layer::id)
}

private fun LayerShape.liesInside(
    frame: List<Point>,
    shown: List<Point>,
): Boolean {
    val box = bounds() ?: return false
    if (!box.meets(Rect.of(frame)) || !isLeftInside(shown)) return false
    // Most layers are settled by their box, which spares them the search
    return box.corners().all { windingNumber(frame, it) != 0 } || !isLeftOutside(frame, shown)
}
