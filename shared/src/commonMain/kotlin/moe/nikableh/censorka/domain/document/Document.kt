package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageChange
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.outputSize

/**
 * One state of the open image. [layers] run bottom first, so the last one draws on top. The original image is not a
 * layer here, even though the layers panel draws it as one.
 *
 * The counters live in the document so undo puts them back with the layers.
 */
data class Document(
    /** The size of the opened photo. */
    val photoSize: ImageSize,
    val transform: ImageTransform = ImageTransform(),
    val layers: List<Layer> = emptyList(),
    val nextLayerId: Long = 1,
    val nextStrokeNumber: Int = 1,
    val nextRegionNumber: Int = 1,
    val nextImageNumber: Int = 1,
    val nextTextNumber: Int = 1,
    /** The page the photo is flattened to. Null keeps the photo as it is. */
    val corners: PageCorners? = null,
) {
    /**
     * The size of the image that the layers and the transform are in: the flat page, or the photo without [corners]. The
     * rest of the app calls its pixels the source, since only opening a page of the photo tells the two apart.
     */
    val imageSize: ImageSize = corners?.flatSize(photoSize) ?: photoSize

    /** The size of the image as the user sees it, cropped and turned. */
    val outputSize: ImageSize get() = outputSize(imageSize, transform)

    /** This document on another page of its photo, with its layers over the same places. */
    fun withCorners(corners: PageCorners?): Document {
        if (corners == this.corners) return this
        val change = PageChange.between(photoSize, this.corners, corners)
        return copy(corners = corners, layers = layers.mapNotNull { layer -> change.apply(layer.shape)?.let { layer.copy(shape = it) } })
    }

    /** Whether a picture of this one and a picture of [other] show the photo in the same place. */
    fun framedAs(other: Document): Boolean = corners == other.corners && transform == other.transform

    fun layer(id: LayerId): Layer? = layers.firstOrNull { it.id == id }

    /**
     * Adds a layer just above [above], or on top when [above] is null or gone, and returns it with the new document.
     */
    fun addLayer(
        shape: LayerShape,
        above: LayerId? = null,
    ): Pair<Document, Layer> {
        val layer =
            Layer(
                id = LayerId(nextLayerId),
                number = nextNumber(shape),
                shape = shape,
            )
        val index = layers.indexOfFirst { it.id == above }.takeIf { it >= 0 } ?: layers.lastIndex
        val list = layers.toMutableList().apply { add(index + 1, layer) }
        return withCounters(layer).copy(layers = list) to layer
    }

    /** Puts a copy of the layer just above it, with a new id and number and the default name. */
    fun duplicate(id: LayerId): Pair<Document, Layer>? {
        val index = layers.indexOfFirst { it.id == id }
        if (index < 0) return null
        val source = layers[index]
        val copy =
            source.copy(
                id = LayerId(nextLayerId),
                number = nextNumber(source.shape),
                name = null,
            )
        val list = layers.toMutableList().apply { add(index + 1, copy) }
        return withCounters(copy).copy(layers = list) to copy
    }

    /**
     * Merges the layer [id] into the one below, which keeps its place, id and name and takes the higher preview opacity of
     * the two. When that was an area, it gets the next stroke number. Null for the bottom layer and for added images and texts.
     */
    fun mergeDown(id: LayerId): Pair<Document, Layer>? {
        val index = layers.indexOfFirst { it.id == id }
        if (index < 1) return null
        val upper = layers[index]
        val lower = layers[index - 1]
        if (upper.shape is LayerShape.Framed || lower.shape is LayerShape.Framed) return null
        val wasStroke = lower.kind == LayerKind.Stroke
        val merged =
            lower.copy(
                number = if (wasStroke) lower.number else nextStrokeNumber,
                shape = lower.shape.mergedWith(upper.shape),
                previewOpacity = maxOf(lower.previewOpacity, upper.previewOpacity),
            )
        val document =
            copy(
                layers = layers.take(index - 1) + merged + layers.drop(index + 1),
                nextStrokeNumber = if (wasStroke) nextStrokeNumber else nextStrokeNumber + 1,
            )
        return document to merged
    }

    fun removeLayers(ids: Set<LayerId>): Document = copy(layers = layers.filterNot { it.id in ids })

    fun updateLayer(
        id: LayerId,
        change: (Layer) -> Layer,
    ): Document = copy(layers = layers.map { if (it.id == id) change(it) else it })

    /** Moves a layer to [index] in the bottom-first list, clamped to the list. */
    fun moveLayer(
        id: LayerId,
        index: Int,
    ): Document {
        val from = layers.indexOfFirst { it.id == id }
        if (from < 0) return this
        val list = layers.toMutableList()
        val layer = list.removeAt(from)
        list.add(index.coerceIn(0, list.size), layer)
        return copy(layers = list)
    }

    private fun nextNumber(shape: LayerShape): Int =
        when (shape) {
            is LayerShape.Stroke -> nextStrokeNumber
            is LayerShape.Region -> nextRegionNumber
            is LayerShape.Image -> nextImageNumber
            is LayerShape.Text -> nextTextNumber
        }

    private fun withCounters(added: Layer): Document =
        copy(
            nextLayerId = nextLayerId + 1,
            nextStrokeNumber = if (added.kind == LayerKind.Stroke) nextStrokeNumber + 1 else nextStrokeNumber,
            nextRegionNumber = if (added.kind == LayerKind.Region) nextRegionNumber + 1 else nextRegionNumber,
            nextImageNumber = if (added.kind == LayerKind.Image) nextImageNumber + 1 else nextImageNumber,
            nextTextNumber = if (added.kind == LayerKind.Text) nextTextNumber + 1 else nextTextNumber,
        )
}
