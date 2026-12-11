package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.flow.Flow
import moe.nikableh.censorka.domain.draft.Draft
import okio.Source

/** What the start screen offers about the autosaved draft. */
sealed interface DraftStatus {
    data object None : DraftStatus

    /** [layerCount] counts the layers at the current history step, hidden ones included. */
    data class Restorable(
        val layerCount: Int,
    ) : DraftStatus

    /**
     * The draft could not be restored. A draft that did not decode was moved aside and waits for a dismiss. A folder
     * that could not be read stays where it is, and the next read tries again.
     */
    data object Damaged : DraftStatus
}

interface DraftRepository {
    /** Reads the draft folder on collection and again after every change made through this repository. */
    val status: Flow<DraftStatus>

    /** Absolute path of the draft's copy of the source image. The file exists only while a draft does. */
    val sourcePath: String

    /** Null when there is no draft or it is damaged. */
    suspend fun load(): Draft?

    /** Copies the source image into the draft. Reads [source] to the end and closes it. Returns false when that failed. */
    suspend fun writeSource(source: Source): Boolean

    /** Returns false when the draft could not be written. The previous draft stays readable. */
    suspend fun save(draft: Draft): Boolean

    /** Deletes the draft and its source copy. Returns false when that failed. */
    suspend fun discard(): Boolean

    /** Deletes a damaged draft that was moved aside. Returns false when that failed. */
    suspend fun dismissDamaged(): Boolean
}
