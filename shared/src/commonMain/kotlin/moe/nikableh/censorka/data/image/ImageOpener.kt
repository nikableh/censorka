package moe.nikableh.censorka.data.image

import dev.zacsweers.metro.Inject
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.history.History

enum class OpenFailure {
    /** The URI could not be read, or its bytes could not be copied into app storage. */
    NotReadable,

    /** The copy does not decode as an image. */
    NotAnImage,
}

/**
 * Starts a draft from an opened, taken, pasted or shared image. The editor then loads it like any other draft, so both
 * paths are one.
 */
@Inject
class ImageOpener(
    private val importer: SourceImporter,
    private val decoder: PhotoDecoder,
    private val drafts: DraftRepository,
    private val autosaver: Autosaver,
) {
    /**
     * Makes the draft [id] and returns null, or says why it could not. [takenHere] marks a photo that came from Take photo,
     * see [moe.nikableh.censorka.domain.draft.SourceInfo].
     */
    suspend fun open(
        id: DraftId,
        uri: String,
        takenHere: Boolean = false,
    ): OpenFailure? {
        val imported = importer.open(uri) ?: return OpenFailure.NotReadable
        if (!drafts.writeSource(id, imported.source)) return failed(id, OpenFailure.NotReadable)
        val size = decoder.readSize(drafts.files(id).sourcePath) ?: return failed(id, OpenFailure.NotAnImage)
        // Nothing of it has been exported yet
        val draft = Draft(imported.info.copy(takenHere = takenHere), History.start(Document(size)), hasUnexportedChanges = true)
        // Through the autosaver, so its failure flag starts this image from the result of this write
        autosaver.submit(id, draft)
        autosaver.flush()
        return if (autosaver.lastWriteFailed.value) failed(id, OpenFailure.NotReadable) else null
    }

    /** Leaves no copy of an image that did not open, since it may be the very image the user wants redacted. */
    private suspend fun failed(
        id: DraftId,
        reason: OpenFailure,
    ): OpenFailure {
        autosaver.discard(id)
        return reason
    }
}
