package moe.nikableh.censorka.data.image

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.id.IdGenerator

sealed interface AddResult {
    /** The draft has its own copy of the image, which measures [size]. */
    data class Added(
        val id: ImageId,
        val size: ImageSize,
    ) : AddResult

    data class Failed(
        val reason: OpenFailure,
    ) : AddResult
}

/** Copies an image into the open draft, for a layer to show. */
@Inject
class ImageAdder(
    private val importer: SourceImporter,
    private val decoder: PhotoDecoder,
    private val drafts: DraftRepository,
    private val ids: IdGenerator,
) {
    suspend fun add(
        draft: DraftId,
        uri: String,
    ): AddResult {
        val imported = importer.open(uri) ?: return AddResult.Failed(OpenFailure.NotReadable)
        val id = ImageId(ids.newId())
        var added: AddResult? = null
        try {
            added =
                if (drafts.writeImage(draft, id, imported.source)) {
                    decoder.readSize(drafts.files(draft).imagePath(id))?.let { AddResult.Added(id, it) }
                        ?: AddResult.Failed(OpenFailure.NotAnImage)
                } else {
                    AddResult.Failed(OpenFailure.NotReadable)
                }
            return added
        } finally {
            // Also when the editor closed meanwhile, since the draft can outlive it
            if (added !is AddResult.Added) withContext(NonCancellable) { drafts.deleteImage(draft, id) }
        }
    }

    /** Deletes the copy of an image that no layer took. */
    suspend fun drop(
        draft: DraftId,
        added: AddResult.Added,
    ) = withContext(NonCancellable) { drafts.deleteImage(draft, added.id) }
}
