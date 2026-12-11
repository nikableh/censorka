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
 * Writes drafts on the app scope, one at a time, latest first. A draft submitted during a write is written after it,
 * and any drafts submitted in between are skipped.
 */
@Inject
class Autosaver(
    private val repository: DraftRepository,
    private val scope: CoroutineScope,
) {
    private val submitted = MutableStateFlow<Submission?>(null)
    private val written = MutableStateFlow(0L)
    private val writerStarted = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)

    /** True after a write failed, until the next write succeeds. */
    val lastWriteFailed: StateFlow<Boolean> = failed.asStateFlow()

    fun submit(draft: Draft) {
        submitted.update { Submission((it?.number ?: 0) + 1, draft) }
        if (writerStarted.compareAndSet(expect = false, update = true)) {
            // A StateFlow collector that is still busy receives only the newest value next, which is the latest wins rule.
            scope.launch {
                submitted.filterNotNull().collect { submission ->
                    failed.value = !repository.save(submission.draft)
                    written.value = submission.number
                }
            }
        }
    }

    /** Waits until the latest submitted draft has been through a write, whether it succeeded or not. */
    suspend fun flush() {
        val latest = submitted.value?.number ?: return
        written.first { it >= latest }
    }

    // Not a data class: two submissions of an equal draft must still both reach the writer.
    private class Submission(
        val number: Long,
        val draft: Draft,
    )
}
