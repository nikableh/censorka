package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Point

/** Where the next brush stroke goes. */
sealed interface PaintTarget {
    /** Into [layer], as one more path. */
    data class Join(
        val layer: Layer,
    ) : PaintTarget

    /** Into a new layer, which takes [number]. */
    data class Start(
        val number: Int,
    ) : PaintTarget
}

/**
 * The stroke joins the [open] layer only while that layer could have been drawn by this stroke: it is the top layer,
 * a visible and unlocked brush stroke of the same [width], [caps] and [style]. Anything else starts a new layer, so a
 * bar, a region, a duplicate or a reorder above it, a lock, a hide or a brush change ends the layer, and an undo that
 * puts the state back opens it again. A [ruler] bar is always its own layer.
 */
fun Document.paintTarget(
    open: LayerId?,
    width: Float,
    caps: EndCaps,
    style: RedactionStyle,
    ruler: Boolean,
): PaintTarget {
    val top = layers.lastOrNull()
    val stroke = top?.shape as? LayerShape.Stroke
    val joins =
        !ruler && top != null && stroke != null && top.id == open && !top.hidden && !top.locked && top.style == style &&
            !stroke.ruler && stroke.width == width && stroke.caps == caps
    return if (joins) PaintTarget.Join(top) else PaintTarget.Start(nextStrokeNumber)
}

/** Adds [path] to the stroke layer [id] as its newest path. Any other layer stays as it is. */
fun Document.addPath(
    id: LayerId,
    path: List<Point>,
): Document =
    updateLayer(id) { layer ->
        val stroke = layer.shape as? LayerShape.Stroke ?: return@updateLayer layer
        layer.copy(shape = stroke.copy(paths = stroke.paths + listOf(path)))
    }
