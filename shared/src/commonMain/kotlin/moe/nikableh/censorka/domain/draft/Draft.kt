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
    /**
     * Set for a new image and by every committed step, and cleared only by a successful export.
     */
    val hasUnexportedChanges: Boolean,
    /** Format and quality picked on Export for this image. Not an edit, so it never sets [hasUnexportedChanges]. */
    val export: ExportChoices = ExportChoices(),
) {
    /**
     * Whether the draft stays once the user leaves the image. An image with no edit goes, so one opened by mistake is not
     * kept, unless it was taken here. An edit that was undone still counts, since redo can bring it back.
     */
    val staysWhenLeft: Boolean get() = hasUnexportedChanges && (history.steps.size > 1 || source.takenHere)
}
