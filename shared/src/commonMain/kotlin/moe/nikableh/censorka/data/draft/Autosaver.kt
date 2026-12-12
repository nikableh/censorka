package moe.nikableh.censorka.data.draft

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.nikableh.censorka.domain.draft.Draft

/**
 * Holds the open image's draft in memory and writes it on the app scope, one write at a time, latest first. A draft
 * submitted during a write is written after it, and any drafts submitted in between are skipped.
 *
 * The editor and Export both read and change the draft through here, so a choice made on Export and an edit made in
 * the editor never write over each other, and Export saves what the editor shows even when an autosave failed.
 * Every delete of the draft goes through [discard], so the draft in memory never outlives the one on disk.
 */
@Inject
class Autosaver(
    private val repository: DraftRepository,
    private val scope: CoroutineScope,
) {
    private val current = MutableStateFlow<Draft?>(null)
    private val submitted = MutableStateFlow<Submission?>(null)
    private val written = MutableStateFlow(0L)
    private val writerStarted = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)
    private val discarding = MutableStateFlow(false)
    private val skippedWhileDiscarding = MutableStateFlow(false)

    /** The latest draft of the open image, written or not. Null before [load] or a submit, and after [discard]. */
    val draft: StateFlow<Draft?> = current.asStateFlow()

    /** True after a write failed, until the next write succeeds. */
    val lastWriteFailed: StateFlow<Boolean> = failed.asStateFlow()

    /** The draft in memory, or the one on disk after a process start. Null when there is none or it is damaged. */
    suspend fun load(): Draft? {
        current.value?.let { return it }
        val loaded = repository.load()
        // A submit that came in while reading is newer than the file
        current.update { it ?: loaded }
        return current.value
    }

    fun submit(draft: Draft) {
        current.value = draft
        enqueue()
    }

    // Takes the draft in memory at the moment of queueing, so two threads that submit at once never leave an older
    // draft queued after a newer one
    private fun enqueue() {
        submitted.update { Submission((it?.number ?: 0) + 1, current.value ?: return) }
        if (writerStarted.compareAndSet(expect = false, update = true)) {
            // A StateFlow collector that is still busy receives only the newest value next, which is the latest wins rule.
            scope.launch {
                submitted.filterNotNull().collect { submission ->
                    // A draft that is no longer the one in memory has a newer submission behind it, or belongs to an
                    // image being discarded, whose file this write would bring back after the delete
                    when {
                        discarding.value -> skippedWhileDiscarding.value = true
                        submission.draft === current.value -> failed.value = !repository.save(submission.draft)
                    }
                    written.value = submission.number
                }
            }
        }
    }

    /**
     * Changes the draft in memory and submits it, unless [change] leaves it equal. Returns the draft after the change,
     * or null when there is no draft.
     */
    fun update(change: (Draft) -> Draft): Draft? {
        while (true) {
            if (discarding.value) return null
            val draft = current.value ?: return null
            val changed = change(draft)
            if (changed == draft) return draft
            // Export finishes on the app scope while the editor records on the main thread, so a change made between
            // the read and the write is applied again rather than lost
            if (current.compareAndSet(draft, changed)) {
                enqueue()
                return changed
            }
        }
    }

    /** Waits until the latest submitted draft has been through a write, whether it succeeded or not. */
    suspend fun flush() {
        val latest = submitted.value?.number ?: return
        written.first { it >= latest }
    }

    /**
     * Waits for any write in flight, since it would bring the draft back, then deletes the draft and its source copy.
     * Changes made meanwhile, such as an export finishing on the app scope, are dropped and never written. Returns
     * false when the delete failed, and the draft in memory stays and is written again.
     */
    suspend fun discard(): Boolean {
        skippedWhileDiscarding.value = false
        discarding.value = true
        var deleted = false
        try {
            flush()
            deleted = repository.discard()
            if (deleted) current.value = null
        } finally {
            discarding.value = false
            // The skipped write may have been this draft's latest
            if (!deleted && skippedWhileDiscarding.value) enqueue()
        }
        return deleted
    }

    // Not a data class, so two submissions of an equal draft both reach the writer.
    private class Submission(
        val number: Long,
        val draft: Draft,
    )
}
