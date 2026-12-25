package moe.nikableh.censorka.data.draft

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId

/** The draft in memory. */
data class OpenDraft(
    val id: DraftId,
    val draft: Draft,
)

/**
 * Holds the open image's draft in memory and writes it on the app scope, one write at a time, latest first. A draft
 * submitted during a write is written after it, and any drafts submitted in between are skipped.
 *
 * The editor and Export both read and change the draft through here, so a choice made on Export and an edit made in
 * the editor never write over each other, and Export saves what the editor shows even when an autosave failed.
 * Every delete of a draft goes through [discard], so the draft in memory never outlives the one on disk.
 *
 * One draft is open at a time. Each call names its draft, so a late one from a screen that is closing never reaches the
 * image opened after it.
 */
@Inject
class Autosaver(
    private val repository: DraftRepository,
    private val scope: CoroutineScope,
) {
    private val state = MutableStateFlow(State(0, null))
    private val written = MutableStateFlow(0L)
    private val writerStarted = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)
    private val discarding = MutableStateFlow(false)
    private val skippedWhileDiscarding = MutableStateFlow(false)

    // Held while another draft takes the place of the open one, and while one goes
    private val switching = Mutex()

    /** The open draft at its latest, written or not. Null before [load] or [submit], and after [discard]. */
    val open: Flow<OpenDraft?> = state.map { it.open }.distinctUntilChanged()

    /** True after a write of the open draft failed, until the next one succeeds. */
    val lastWriteFailed: StateFlow<Boolean> = failed.asStateFlow()

    /** [id] at its latest, and null while it is not the open draft. */
    fun draft(id: DraftId): Flow<Draft?> = open.map { it.draftOf(id) }.distinctUntilChanged()

    /** What [draft] holds now. */
    fun current(id: DraftId): Draft? = state.value.open.draftOf(id)

    /**
     * Opens [id], from memory when it is the open draft and from its files otherwise. Null when there is no such draft or
     * it is damaged, and the open one then stays.
     */
    suspend fun load(id: DraftId): Draft? =
        switching.withLock {
            current(id) ?: repository.load(id)?.also { switchTo(OpenDraft(id, it), write = false) }
        }

    /** Opens [draft] as [id] when it is not the open one, and writes it. */
    suspend fun submit(
        id: DraftId,
        draft: Draft,
    ) = switching.withLock { switchTo(OpenDraft(id, draft), write = true) }

    /** Lets the draft that was open finish its writes first, since the writer looks only at the open one. */
    private suspend fun switchTo(
        next: OpenDraft,
        write: Boolean,
    ) {
        while (true) {
            val before = state.value
            val leaves = before.open != null && before.open.id != next.id
            if (leaves) {
                flush()
                // Nothing holds its last step after this, so a failed write gets one more try
                if (failed.value) repository.save(before.open.id, before.open.draft)
            }
            val after = State(if (write) before.number + 1 else before.number, next)
            // An export may have changed the leaving draft on the app scope meanwhile
            if (state.compareAndSet(before, after)) {
                if (before.open?.id != next.id) failed.value = false
                if (write) startWriter()
                return
            }
        }
    }

    // A StateFlow collector that is still busy receives only the newest value next, which is the latest wins rule
    private fun startWriter() {
        if (!writerStarted.compareAndSet(expect = false, update = true)) return
        scope.launch {
            state.collect { latest ->
                if (latest.number == written.value) return@collect
                val open = latest.open
                when {
                    // It would bring the file back after the delete
                    discarding.value -> skippedWhileDiscarding.value = true

                    open != null -> failed.value = !repository.save(open.id, open.draft)
                }
                written.value = latest.number
            }
        }
    }

    /**
     * Changes the open draft in memory and submits it, unless [change] leaves it equal. Returns the draft after the change,
     * or null when [id] is not open.
     */
    fun update(
        id: DraftId,
        change: (Draft) -> Draft,
    ): Draft? {
        while (true) {
            if (discarding.value) return null
            val before = state.value
            val draft = before.open.draftOf(id) ?: return null
            val changed = change(draft)
            if (changed == draft) return draft
            // Export finishes on the app scope while the editor records on the main thread, so a change made between
            // the read and the write is applied again rather than lost
            if (state.compareAndSet(before, State(before.number + 1, OpenDraft(id, changed)))) {
                startWriter()
                return changed
            }
        }
    }

    /**
     * [update] for an export that may finish after its image was left. A draft that is no longer open changes in its file,
     * and one that is gone stays gone.
     */
    suspend fun updateLeft(
        id: DraftId,
        change: (Draft) -> Draft,
    ) = switching.withLock {
        if (update(id, change) == null) repository.load(id)?.let { repository.save(id, change(it)) }
    }

    /** Waits until the open draft's latest change has been through a write, whether it succeeded or not. */
    suspend fun flush() {
        val latest = state.value.number
        written.first { it >= latest }
    }

    /**
     * The user is done with [id] for now. It stays on disk with its last step, or goes when [Draft.staysWhenLeft] says so.
     * Returns false when that delete failed. Another image may be open by now, since Android can clear a closed screen
     * seconds later.
     */
    suspend fun leave(id: DraftId): Boolean {
        flush()
        val left = current(id) ?: repository.load(id)
        return left?.staysWhenLeft != false || discard(id)
    }

    /**
     * Deletes the draft and every file of it. For the open one it waits for any write in flight first, since that would
     * bring the draft back. Changes made meanwhile, such as an export finishing on the app scope, are dropped and never
     * written. Returns false when the delete failed, and an open draft stays in memory and is written again.
     */
    suspend fun discard(id: DraftId): Boolean =
        switching.withLock {
            if (current(id) == null) return@withLock repository.discard(id)
            skippedWhileDiscarding.value = false
            discarding.value = true
            var deleted = false
            try {
                flush()
                deleted = repository.discard(id)
                if (deleted) state.update { State(it.number, null) }
            } finally {
                discarding.value = false
                // The skipped write may have been this draft's latest
                if (!deleted && skippedWhileDiscarding.value) state.update { State(it.number + 1, it.open) }
            }
            deleted
        }

    private fun OpenDraft?.draftOf(id: DraftId): Draft? = this?.takeIf { it.id == id }?.draft

    /**
     * [number] grows with every change to write, and [written] follows it. Not a data class, so a compareAndSet tells two
     * states of equal drafts apart.
     */
    private class State(
        val number: Long,
        val open: OpenDraft?,
    )
}
