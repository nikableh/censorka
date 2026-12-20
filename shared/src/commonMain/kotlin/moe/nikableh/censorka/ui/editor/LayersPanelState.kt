package moe.nikableh.censorka.ui.editor

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId

/**
 * The layers panel, frames 11 and 20. Filled whenever the editor is ready, because wide layouts keep the panel
 * open. Checked rows exist for Delete only.
 */
data class LayersPanelState(
    /** Top layer first. The original image row is drawn by the app and is not in this list. */
    val rows: List<LayerRow>,
    val checked: Set<LayerId> = emptySet(),
    val deleteChecked: Availability,
)

/** One row, with what its row menu may refuse. Hide, lock, rename, reorder and preview opacity are never refused. */
data class LayerRow(
    val layer: Layer,
    val changeStyle: Availability,
    val delete: Availability,
    /** The brush's open layer, which the next brush stroke joins. */
    val painting: Boolean = false,
    /**
     * A tap on the row: a brush stroke layer opens for the brush, refused while hidden or locked, and a region or a bar
     * is selected for the pointer.
     */
    val open: Availability = Availability.Available,
)
