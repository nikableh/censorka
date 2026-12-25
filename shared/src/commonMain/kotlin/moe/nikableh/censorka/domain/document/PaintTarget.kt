package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.isLeftUnder
import moe.nikableh.censorka.domain.geometry.shownOutline
import moe.nikableh.censorka.domain.geometry.showsOnImage

/**
 * The layer the editor works on, picked by a row tap or by the pointer. Brush strokes go into it, and a new shape
 * goes just above it.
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

/**
 * What is current once the layers [gone] are deleted: the nearest layer left below the [current] one, or else above it.
 * With none left it stays as it is, which [resolve] then makes a pending layer, and an undo brings it back. A current
 * layer that is not deleted stays.
 */
fun Document.currentWithout(
    gone: Set<LayerId>,
    current: CurrentLayer,
): CurrentLayer {
    val index = layers.indexOfFirst { it.id in gone && CurrentLayer.Existing(it.id) == current }
    if (index < 0) return current
    val left = { layer: Layer -> layer.id !in gone }
    val next = layers.subList(0, index).lastOrNull(left) ?: layers.subList(index, layers.size).firstOrNull(left)
    return next?.let { CurrentLayer.Existing(it.id) } ?: current
}

/** The layer a new shape or stroke layer goes just above, or null for the top. */
fun Document.anchor(current: CurrentLayer): LayerId? =
    when (val resolved = resolve(current)) {
        is CurrentLayer.Existing -> resolved.id
        is CurrentLayer.Pending -> resolved.below
    }

/** Where the next brush stroke goes. */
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
 * paths have. A pending layer becomes a new stroke layer. A region, an added image or a text takes no brush strokes, and the brush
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
                layer.shape is LayerShape.Image -> PaintTarget.Refused(UnavailableReason.LayerIsAnImage)
                layer.shape is LayerShape.Text -> PaintTarget.Refused(UnavailableReason.LayerIsAText)
                stroke == null -> PaintTarget.Refused(UnavailableReason.LayerIsNotAStroke)
                layer.hidden -> PaintTarget.Refused(UnavailableReason.LayerHidden)
                layer.locked -> PaintTarget.Refused(UnavailableReason.LayerLocked)
                else -> PaintTarget.Join(layer)
            }
        }
    }

/**
 * Why the [current] layer takes no erase, or null when it takes one. Having nothing to erase is no reason, so a pending
 * layer and a layer erased whole take one that changes nothing.
 */
fun Document.eraseRefusal(current: CurrentLayer): UnavailableReason? {
    val reason = (paintTarget(current) as? PaintTarget.Refused)?.reason
    return when (reason) {
        UnavailableReason.LayerIsNotAStroke, UnavailableReason.LayerIsAnImage, UnavailableReason.LayerIsAText -> {
            UnavailableReason.OnlyStrokesErase
        }

        else -> {
            reason
        }
    }
}

/** Why Merge down refuses the [current] layer, or null when it can go into the one below. */
fun Document.mergeRefusal(current: CurrentLayer): UnavailableReason? {
    val id = (resolve(current) as? CurrentLayer.Existing)?.id ?: return UnavailableReason.LayerStillEmpty
    val index = layers.indexOfFirst { it.id == id }
    val upper = layers[index]
    val lower = layers.getOrNull(index - 1)
    return when {
        lower == null -> UnavailableReason.NoLayerBelow
        upper.hidden -> UnavailableReason.LayerHidden
        upper.locked -> UnavailableReason.LayerLocked
        lower.hidden -> UnavailableReason.LayerBelowHidden
        lower.locked -> UnavailableReason.LayerBelowLocked
        upper.shape is LayerShape.Image || lower.shape is LayerShape.Image -> UnavailableReason.ImagesDoNotMerge
        upper.shape is LayerShape.Text || lower.shape is LayerShape.Text -> UnavailableReason.TextDoesNotMerge
        else -> null
    }
}

/** This document with a shape drawn into it: the [layer] it is in, which it [joined] or started. */
data class Drawn(
    val document: Document,
    val layer: Layer,
    val joined: Boolean,
)

/**
 * [shape], a new stroke, area or image, drawn where it goes with [current] picked: a brush stroke as [paintTarget] says,
 * any other as a new layer just above the current one. Null when the current layer refuses it or none of it shows on
 * the image. The canvas shows this while the finger moves, and the ViewModel records it on lift.
 */
fun Document.draw(
    shape: LayerShape,
    current: CurrentLayer,
): Drawn? {
    if (!shape.showsOnImage(imageSize, transform)) return null
    val target = if (shape is LayerShape.Stroke) paintTarget(current) else PaintTarget.Start(anchor(current))
    return when (target) {
        is PaintTarget.Join -> {
            val paths = (shape as LayerShape.Stroke).paths
            val document = paths.fold(this) { document, path -> document.addPath(target.layer.id, path) }
            Drawn(document, document.layer(target.layer.id)!!, joined = true)
        }

        is PaintTarget.Start -> {
            addLayer(shape, above = target.above).let { (document, layer) -> Drawn(document, layer, joined = false) }
        }

        is PaintTarget.Refused -> {
            null
        }
    }
}

/**
 * [path], an erase, added to the [current] layer. Null when the layer refuses it as [eraseRefusal] says, is
 * pending, or shows nothing on the image where the erase goes.
 */
fun Document.erase(
    path: StrokePath,
    current: CurrentLayer,
): Drawn? {
    val layer = (paintTarget(current) as? PaintTarget.Join)?.layer ?: return null
    if (!(layer.shape as LayerShape.Stroke).isLeftUnder(path, shownOutline(imageSize, transform))) return null
    val document = addPath(layer.id, path)
    return Drawn(document, document.layer(layer.id)!!, joined = true)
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
