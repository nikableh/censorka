package moe.nikableh.censorka.domain.draft

import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.history.History

/**
 * What Export needs to know about the original. The draft keeps its own copy of the source bytes and no link back to
 * the file they came from.
 */
data class SourceInfo(
    val mimeType: String?,
)

/** Everything autosave keeps for the open image, the whole undo history included. */
data class Draft(
    val source: SourceInfo,
    val history: History,
    /**
     * Set for a new image and by every committed step, and cleared only by a successful export. Back from the editor
     * keeps the draft for the restore card only while it is set.
     */
    val hasUnexportedChanges: Boolean,
    /** The template chip was dismissed or a template was saved from this image, so no template is offered to it again. */
    val templateOfferClosed: Boolean = false,
    /** Format and quality picked on Export for this image. Not an edit, so it never sets [hasUnexportedChanges]. */
    val export: ExportChoices = ExportChoices(),
)
