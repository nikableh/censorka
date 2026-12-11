package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.flow.Flow
import moe.nikableh.censorka.domain.draft.Draft

/** What the start screen offers about the autosaved draft. */
sealed interface DraftStatus {
    data object None : DraftStatus

    /** [layerCount] counts the layers at the current history step, hidden ones included. */
    data class Restorable(
        val layerCount: Int,
    ) : DraftStatus

    /** The draft could not be read. It was moved aside and waits for a dismiss. */
    data object Damaged : DraftStatus
}

interface DraftRepository {
    /** Reads the draft folder on collection and again after every change made through this repository. */
    val status: Flow<DraftStatus>

    /** Null when there is no draft or it is damaged. */
    suspend fun load(): Draft?

    /** Returns false when the draft could not be written. The previous draft stays readable. */
    suspend fun save(draft: Draft): Boolean

    /** Deletes the draft and its source copy. Returns false when that failed. */
    suspend fun discard(): Boolean

    /** Deletes a damaged draft that was moved aside. Returns false when that failed. */
    suspend fun dismissDamaged(): Boolean
}
