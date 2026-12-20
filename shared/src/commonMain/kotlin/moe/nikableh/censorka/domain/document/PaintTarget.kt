package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.UnavailableReason

/**
 * The layer the editor works on, picked by a row tap or by the pointer. Brush strokes go into it, and a new shape or
 * bar goes just above it.
 */
sealed interface CurrentLayer {
    data class Existing(
        val id: LayerId,
    ) : CurrentLayer

    /**
     * A new empty stroke layer that is no document layer yet. It sits just above [below], or on top for null. The first
     * stroke drawn into it makes it a layer.
     */
    data class Pending(
        val below: LayerId? = null,
    ) : CurrentLayer
}

/**
 * [current] as this document has it. A layer an undo or a delete took away becomes a pending layer on top, so a redo
 * that brings it back makes it current again. A pending layer whose [CurrentLayer.Pending.below] is gone goes on top.
 */
fun Document.resolve(current: CurrentLayer): CurrentLayer =
    when (current) {
        is CurrentLayer.Existing -> if (layer(current.id) != null) current else CurrentLayer.Pending()
        is CurrentLayer.Pending -> if (current.below == null || layer(current.below) != null) current else CurrentLayer.Pending()
    }

/** The layer a new shape, bar or stroke layer goes just above, or null for the top. */
fun Document.anchor(current: CurrentLayer): LayerId? =
    when (val resolved = resolve(current)) {
        is CurrentLayer.Existing -> resolved.id
        is CurrentLayer.Pending -> resolved.below
    }

/** Where the next brush stroke goes with the ruler off. */
sealed interface PaintTarget {
    /** Into [layer], as one more path. */
    data class Join(
        val layer: Layer,
    ) : PaintTarget

    /** Into a new stroke layer just above [above], or on top for null. */
    data class Start(
        val above: LayerId?,
    ) : PaintTarget

    data class Refused(
        val reason: UnavailableReason,
    ) : PaintTarget
}

/**
 * A brush stroke joins the [current] layer while it is a visible, unlocked brush stroke layer, whatever styles its
 * paths have. A pending layer becomes a new stroke layer. A region or a ruler bar takes no brush strokes, and the brush
 * never starts a layer on its own, so the user picks New layer or another row.
 */
fun Document.paintTarget(current: CurrentLayer): PaintTarget =
    when (val resolved = resolve(current)) {
        is CurrentLayer.Pending -> {
            PaintTarget.Start(resolved.below)
        }

        is CurrentLayer.Existing -> {
            val layer = layer(resolved.id)!!
            val stroke = layer.shape as? LayerShape.Stroke
            when {
                stroke == null || stroke.ruler -> PaintTarget.Refused(UnavailableReason.LayerIsNotAStroke)
                layer.hidden -> PaintTarget.Refused(UnavailableReason.LayerHidden)
                layer.locked -> PaintTarget.Refused(UnavailableReason.LayerLocked)
                else -> PaintTarget.Join(layer)
            }
        }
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
