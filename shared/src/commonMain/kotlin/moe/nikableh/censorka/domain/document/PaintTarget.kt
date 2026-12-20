package moe.nikableh.censorka.domain.document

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
 * The stroke joins the [open] layer wherever it lies, while it is a visible and unlocked brush stroke of the same
 * [style]. Its paths may differ in width and caps. Anything else starts a new layer, so a hide, a lock, a delete or a
 * style change ends the layer, and an undo or a change back that puts the state back opens it again. A [ruler] bar is
 * always its own layer.
 */
fun Document.paintTarget(
    open: LayerId?,
    style: RedactionStyle,
    ruler: Boolean,
): PaintTarget {
    val layer = open?.let(::layer)
    val stroke = layer?.shape as? LayerShape.Stroke
    val joins =
        !ruler && layer != null && stroke != null && !stroke.ruler && !layer.hidden && !layer.locked && stroke.styles == listOf(style)
    return if (joins) PaintTarget.Join(layer) else PaintTarget.Start(nextStrokeNumber)
}

/** Adds [path] to the stroke layer [id] as its newest path. Any other layer stays as it is. */
fun Document.addPath(
    id: LayerId,
    path: StrokePath,
): Document =
    updateLayer(id) { layer ->
        val stroke = layer.shape as? LayerShape.Stroke ?: return@updateLayer layer
        layer.copy(shape = stroke.copy(paths = stroke.paths + listOf(path)))
    }
