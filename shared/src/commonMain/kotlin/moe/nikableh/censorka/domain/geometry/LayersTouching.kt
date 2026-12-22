package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId

/**
 * The visible, unlocked layers that [frame] touches, bottom first. [frame] is the four corners, in order, of a rectangle
 * turned any way, in source pixels. A layer touches it where it draws, strokes with their width and caps, so the gaps
 * between its strokes, what erases took off it and what the crop cuts away touch nothing.
 */
fun Document.layersTouching(frame: List<Point>): List<LayerId> {
    require(frame.size == 4) { "A rectangle has four corners" }
    // A frame with no width or no height holds nothing, and its sides face nowhere
    if (frame[0].distanceTo(frame[1]) < MIN_LAYER_SIZE || frame[1].distanceTo(frame[2]) < MIN_LAYER_SIZE) return emptyList()
    val shown = shownOutline(imageSize, transform)
    val reach = Rect.of(frame)
    return layers
        .filter { layer ->
            !layer.hidden && !layer.locked && layer.shape.bounds()?.meets(reach) == true &&
                layer.shape.isLeftWithin(frame, shown)
        }.map(Layer::id)
}
