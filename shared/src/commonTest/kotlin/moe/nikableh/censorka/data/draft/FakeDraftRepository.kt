package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.domain.draft.Draft

class FakeDraftRepository : DraftRepository {
    /** Each save waits for the next gate in line, if there is one. */
    val gates = ArrayDeque<CompletableDeferred<Unit>>()

    /** Each save returns the next result in line, or true when none is left. */
    val results = ArrayDeque<Boolean>()

    val saved = mutableListOf<Draft>()
    var activeWrites = 0
        private set
    var mostActiveWrites = 0
        private set

    private val draft = MutableStateFlow<Draft?>(null)

    override val status: Flow<DraftStatus> = MutableStateFlow(DraftStatus.None)

    override suspend fun load(): Draft? = draft.value

    override suspend fun save(draft: Draft): Boolean {
        activeWrites++
        mostActiveWrites = maxOf(mostActiveWrites, activeWrites)
        try {
            gates.removeFirstOrNull()?.await()
            val result = results.removeFirstOrNull() ?: true
            if (result) {
                saved += draft
                this.draft.value = draft
            }
            return result
        } finally {
            activeWrites--
        }
    }

    override suspend fun discard(): Boolean {
        draft.value = null
        return true
    }

    override suspend fun dismissDamaged(): Boolean = true
}
