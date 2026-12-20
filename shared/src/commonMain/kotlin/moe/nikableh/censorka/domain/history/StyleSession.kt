package moe.nikableh.censorka.domain.history

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.styles

/**
 * One open Change style sheet on one layer. Edits change [document] but stay out of history, so the whole sheet
 * records as one step on [commit], however many fields it changed. The label keeps the style kind the sheet opened
 * with, which [document] alone no longer knows.
 */
data class StyleSession(
    val start: Document,
    val layerId: LayerId,
    val document: Document = start,
) {
    fun edit(change: (Layer) -> Layer): StyleSession = copy(document = document.updateLayer(layerId, change))

    /** Records the sheet as one step. Nothing is recorded if the layer is gone or the sheet changed nothing. */
    fun commit(history: History): History {
        val before = start.layer(layerId) ?: return history
        val after = document.layer(layerId) ?: return history
        return history.record(
            HistoryLabel.ChangeStyle(
                before.ref,
                before.shape.styles
                    .first()
                    .kind,
                after.shape.styles
                    .first()
                    .kind,
            ),
            document,
        )
    }
}
