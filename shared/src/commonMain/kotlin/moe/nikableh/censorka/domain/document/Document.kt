package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.ImageSize

/**
 * One state of the open image. [layers] run bottom first, so the last one draws on top. The original image is not a
 * layer here, even though the layers panel draws it as one.
 *
 * The counters live in the document so undo puts them back with the layers.
 */
data class Document(
    val imageSize: ImageSize,
    val transform: ImageTransform = ImageTransform(),
    val layers: List<Layer> = emptyList(),
    val nextLayerId: Long = 1,
    val nextStrokeNumber: Int = 1,
    val nextBarNumber: Int = 1,
    val nextRegionNumber: Int = 1,
) {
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
                number = nextNumber(shape.kind),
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
                number = nextNumber(source.kind),
                name = null,
            )
        val list = layers.toMutableList().apply { add(index + 1, copy) }
        return withCounters(copy).copy(layers = list) to copy
    }

    /**
     * Merges the layer [id] into the one below, which keeps its place, id and name and takes the higher preview opacity of
     * the two. When that was an area or a bar, it gets the next stroke number. Null for the bottom layer.
     */
    fun mergeDown(id: LayerId): Pair<Document, Layer>? {
        val index = layers.indexOfFirst { it.id == id }
        if (index < 1) return null
        val upper = layers[index]
        val lower = layers[index - 1]
        val shape = lower.shape.mergedWith(upper.shape)
        val renumbered = shape.kind != lower.kind
        val merged =
            lower.copy(
                number = if (renumbered) nextNumber(shape.kind) else lower.number,
                shape = shape,
                previewOpacity = maxOf(lower.previewOpacity, upper.previewOpacity),
            )
        val counted = if (renumbered) withNumberUsed(shape.kind) else this
        return counted.copy(layers = layers.take(index - 1) + merged + layers.drop(index + 1)) to merged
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

    private fun nextNumber(kind: LayerKind): Int =
        when (kind) {
            LayerKind.Stroke -> nextStrokeNumber
            LayerKind.Bar -> nextBarNumber
            LayerKind.Region -> nextRegionNumber
        }

    private fun withNumberUsed(kind: LayerKind): Document =
        when (kind) {
            LayerKind.Stroke -> copy(nextStrokeNumber = nextStrokeNumber + 1)
            LayerKind.Bar -> copy(nextBarNumber = nextBarNumber + 1)
            LayerKind.Region -> copy(nextRegionNumber = nextRegionNumber + 1)
        }

    private fun withCounters(added: Layer): Document = withNumberUsed(added.kind).copy(nextLayerId = nextLayerId + 1)
}
