package moe.nikableh.censorka.domain.draft

import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.history.History

/**
 * What Export needs to know about the original. The draft keeps its own copy of the source bytes and no link back to
 * the file they came from.
 */
data class SourceInfo(
    val mimeType: String?,
    /**
     * Taken through Take photo, so the draft may hold the only copy. The start screen asks before it goes, and Export
     * says when it will.
     */
    val takenHere: Boolean = false,
)

/** Everything autosave keeps for the open image, the whole undo history included. */
data class Draft(
    val source: SourceInfo,
    val history: History,
    /** Format, quality and metadata picked on Export for this image. */
    val export: ExportChoices = ExportChoices(),
) {
    /**
     * Whether the draft stays once the user leaves the image. An image with no edit goes, so one opened by mistake is not
     * kept, unless it was taken here. An edit that was undone still counts, since redo can bring it back. An export
     * changes nothing here, so an edited draft goes only when the user deletes it.
     */
    val staysWhenLeft: Boolean get() = history.steps.size > 1 || source.takenHere
}
