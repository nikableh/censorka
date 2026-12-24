package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerRef

/**
 * The layers panel, frames 11 and 20. Filled whenever the editor is ready, because wide layouts keep the panel
 * open. The checked rows are also the layers Pointer edits together on the image, see [SelectionState.group]. Delete
 * takes them, and the current layer without any.
 */
data class LayersPanelState(
    /** Top layer first. The original image row is drawn by the app and is not in this list. */
    val rows: List<LayerRow>,
    val checked: Set<LayerId> = emptySet(),
    /** The checked rows, or the current layer with none checked. */
    val delete: Availability,
    /** Merge down of the current layer. The app shows it with none checked. */
    val merge: Availability,
    /** The current layer while it is a new empty one, which is no document layer and so not in [rows]. */
    val pending: PendingRow? = null,
)

/** One row, with what its row menu may refuse. Hide, lock, rename, reorder and preview opacity are never refused. */
data class LayerRow(
    val layer: Layer,
    val delete: Availability,
    /** The current layer, which brush strokes go into and new shapes go above. A tap on any row makes it current. */
    val current: Boolean = false,
    /** The draft's copy of an added image, which the app decodes for the row's thumbnail. */
    val imagePath: String? = null,
)

/** The empty current layer's row. It goes before `rows[index]`, or after the last row for an index past them. */
data class PendingRow(
    val ref: LayerRef,
    val index: Int,
)
