package moe.nikableh.censorka.domain.draft

import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.history.History

/**
 * Where the open image came from. The draft keeps its own copy of the source bytes, so editing never depends on the
 * original staying readable. [uri], [displayName] and [relativePath] let Export offer Same folder and Overwrite after a
 * restore, when the platform still grants access.
 */
data class SourceInfo(
    val mimeType: String?,
    val displayName: String? = null,
    val uri: String? = null,
    val relativePath: String? = null,
    /** The MediaStore volume [relativePath] is on, such as "external_primary" or an SD card's "1234-5678". */
    val volume: String? = null,
)

/** Everything autosave keeps for the open image, the whole undo history included. */
data class Draft(
    val source: SourceInfo,
    val history: History,
    /** Set by every committed step and cleared only by a successful export. Back from the editor asks first only while it is set. */
    val hasUnexportedChanges: Boolean,
    /** The template chip was dismissed or a template was saved from this image, so no template is offered to it again. */
    val templateOfferClosed: Boolean = false,
    /** Save to, format and quality picked on Export for this image. Not an edit, so it never sets [hasUnexportedChanges]. */
    val export: ExportChoices = ExportChoices(),
)
