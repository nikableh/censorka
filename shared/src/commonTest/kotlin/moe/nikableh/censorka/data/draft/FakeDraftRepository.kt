package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.domain.draft.Draft

class FakeDraftRepository(
    initial: DraftStatus = DraftStatus.None,
) : DraftRepository {
    /** Each save waits for the next gate in line, if there is one. */
    val gates = ArrayDeque<CompletableDeferred<Unit>>()

    /** Each save returns the next result in line, or true when none is left. */
    val results = ArrayDeque<Boolean>()

    /** Makes discard and dismissDamaged fail. */
    var failDeletes = false

    val saved = mutableListOf<Draft>()
    var activeWrites = 0
        private set
    var mostActiveWrites = 0
        private set

    private val draft = MutableStateFlow<Draft?>(null)
    val state = MutableStateFlow(initial)

    override val status: Flow<DraftStatus> = state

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
                state.value = DraftStatus.Restorable(draft.history.document.layers.size)
            }
            return result
        } finally {
            activeWrites--
        }
    }

    override suspend fun discard(): Boolean {
        if (failDeletes) return false
        draft.value = null
        state.value = DraftStatus.None
        return true
    }

    override suspend fun dismissDamaged(): Boolean {
        if (failDeletes) return false
        if (state.value == DraftStatus.Damaged) state.value = DraftStatus.None
        return true
    }
}
