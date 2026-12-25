package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.flow.Flow
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import okio.Source

/** A kept draft, as the start screen lists it. */
sealed interface StoredDraft {
    val id: DraftId

    /** When the draft was last written, in milliseconds since 1970. */
    val savedAt: Long

    /** [document] is the one at the current history step. */
    data class Restorable(
        override val id: DraftId,
        override val savedAt: Long,
        val document: Document,
        val takenHere: Boolean,
    ) : StoredDraft

    /** The draft did not decode, or its files could not be read. It stays in its folder until a discard. */
    data class Damaged(
        override val id: DraftId,
        override val savedAt: Long,
    ) : StoredDraft
}

interface DraftRepository {
    /**
     * Every kept draft, the last written first. Reads the folders on collection, and follows every change made through
     * this repository.
     */
    val drafts: Flow<List<StoredDraft>>

    /** Where the files of [id] are, or will be. */
    fun files(id: DraftId): DraftFiles

    /** Null when there is no such draft or it is damaged. */
    suspend fun load(id: DraftId): Draft?

    /** Reads one draft again, since a read error may pass. Null when it is gone. */
    suspend fun reread(id: DraftId): StoredDraft?

    /**
     * Copies the source image into the folder of [id], which it makes. Reads [source] to the end and closes it. Returns
     * false when that failed. There is no draft until the first [save].
     */
    suspend fun writeSource(
        id: DraftId,
        source: Source,
    ): Boolean

    /**
     * Copies an added image into the draft. Reads [source] to the end and closes it. Returns false when that failed or
     * there is no draft to hold it. The file stays until the draft goes, since an undo can bring its layer back.
     */
    suspend fun writeImage(
        id: DraftId,
        image: ImageId,
        source: Source,
    ): Boolean

    /** Deletes the file of an added image that no layer took. */
    suspend fun deleteImage(
        id: DraftId,
        image: ImageId,
    )

    /** Returns false when the draft could not be written. The previous one stays readable. */
    suspend fun save(
        id: DraftId,
        draft: Draft,
    ): Boolean

    /** Deletes the draft with every file of it, damaged or not. Returns false when that failed. */
    suspend fun discard(id: DraftId): Boolean
}
