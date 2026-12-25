package moe.nikableh.censorka.data.image

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.id.IdGenerator

enum class OpenFailure {
    /** The URI could not be read, or its bytes could not be copied into app storage. */
    NotReadable,

    /** The copy does not decode as an image. */
    NotAnImage,

    /** The draft that was there could not be deleted, so it stays and the new image does not open. */
    DraftNotDeleted,
}

sealed interface OpenResult {
    data class Opened(
        val id: DraftId,
    ) : OpenResult

    data class Failed(
        val reason: OpenFailure,
    ) : OpenResult
}

/**
 * Starts a new draft from an opened, taken, pasted or shared image. The editor then loads it from the draft like a restore,
 * so both paths are one. Any draft that was there before is replaced.
 */
@Inject
class ImageOpener(
    private val importer: SourceImporter,
    private val decoder: PhotoDecoder,
    private val drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val ids: IdGenerator,
) {
    /** [takenHere] marks a photo that came from Take photo, see [moe.nikableh.censorka.domain.draft.SourceInfo]. */
    suspend fun open(
        uri: String,
        takenHere: Boolean = false,
    ): OpenResult {
        // Opened before anything is deleted, so a URI that no longer reads leaves the old draft restorable
        val imported = importer.open(uri) ?: return OpenResult.Failed(OpenFailure.NotReadable)
        val id = DraftId(ids.newId())
        var sourceHandedOver = false
        try {
            // The old draft goes before the copy, so a kill in between never pairs old layers with the new image
            if (!discardKept()) return OpenResult.Failed(OpenFailure.DraftNotDeleted)
            sourceHandedOver = true
            if (!drafts.writeSource(id, imported.source)) return failed(id, OpenFailure.NotReadable)
        } finally {
            if (!sourceHandedOver) imported.source.close()
        }
        val size = decoder.readSize(drafts.files(id).sourcePath) ?: return failed(id, OpenFailure.NotAnImage)
        // Nothing of it has been exported yet, so back keeps it for the restore card like an edited image
        val draft = Draft(imported.info.copy(takenHere = takenHere), History.start(Document(size)), hasUnexportedChanges = true)
        // Through the autosaver, so its failure flag starts this image from the result of this write
        autosaver.submit(id, draft)
        autosaver.flush()
        return if (autosaver.lastWriteFailed.value) failed(id, OpenFailure.NotReadable) else OpenResult.Opened(id)
    }

    private suspend fun discardKept(): Boolean = drafts.drafts.first().all { it !is StoredDraft.Restorable || autosaver.discard(it.id) }

    /** Leaves no copy of an image that did not open, since it may be the very image the user wants redacted. */
    private suspend fun failed(
        id: DraftId,
        reason: OpenFailure,
    ): OpenResult {
        autosaver.discard(id)
        return OpenResult.Failed(reason)
    }
}
