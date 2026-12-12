package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.history.History
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutosaverTest {
    private val repository = FakeDraftRepository()

    private fun TestScope.autosaver() = Autosaver(repository, backgroundScope)

    private fun draft(name: String) =
        Draft(SourceInfo("image/png", displayName = name), History.start(Document(ImageSize(10, 10))), hasUnexportedChanges = true)

    @Test
    fun theLatestDraftWinsAndWritesNeverOverlap() =
        runTest {
            val autosaver = autosaver()
            val gate = CompletableDeferred<Unit>()
            repository.gates += gate
            autosaver.submit(draft("1"))
            runCurrent()
            assertEquals(1, repository.activeWrites)
            autosaver.submit(draft("2"))
            autosaver.submit(draft("3"))
            autosaver.submit(draft("4"))
            runCurrent()
            assertEquals(1, repository.activeWrites)
            gate.complete(Unit)
            runCurrent()
            assertEquals(listOf(draft("1"), draft("4")), repository.saved)
            assertEquals(1, repository.mostActiveWrites)
        }

    @Test
    fun flushWaitsForTheLatestSubmittedDraft() =
        runTest {
            val autosaver = autosaver()
            val first = CompletableDeferred<Unit>()
            val second = CompletableDeferred<Unit>()
            repository.gates += listOf(first, second)
            autosaver.submit(draft("1"))
            runCurrent()
            autosaver.submit(draft("2"))
            val flushed = async { autosaver.flush() }
            runCurrent()
            assertFalse(flushed.isCompleted)

            first.complete(Unit)
            runCurrent()
            assertEquals(listOf(draft("1")), repository.saved)
            assertFalse(flushed.isCompleted)

            second.complete(Unit)
            runCurrent()
            assertTrue(flushed.isCompleted)
            assertEquals(listOf(draft("1"), draft("2")), repository.saved)
        }

    @Test
    fun flushWithNothingSubmittedReturnsAtOnce() =
        runTest {
            autosaver().flush()
        }

    @Test
    fun aFailedWriteShowsUntilTheNextSuccess() =
        runTest {
            val autosaver = autosaver()
            repository.results += listOf(false, false, true)
            assertFalse(autosaver.lastWriteFailed.value)

            autosaver.submit(draft("1"))
            autosaver.flush()
            assertTrue(autosaver.lastWriteFailed.value)

            autosaver.submit(draft("2"))
            autosaver.flush()
            assertTrue(autosaver.lastWriteFailed.value)

            autosaver.submit(draft("3"))
            autosaver.flush()
            assertFalse(autosaver.lastWriteFailed.value)
            assertEquals(listOf(draft("3")), repository.saved)
        }

    @Test
    fun anEqualDraftSubmittedAgainIsWrittenAgain() =
        runTest {
            val autosaver = autosaver()
            repository.results += false
            autosaver.submit(draft("1"))
            autosaver.flush()
            autosaver.submit(draft("1"))
            autosaver.flush()
            assertEquals(listOf(draft("1")), repository.saved)
            assertFalse(autosaver.lastWriteFailed.value)
        }

    @Test
    fun loadPrefersTheDraftInMemoryOverAnOlderFileAfterAFailedWrite() =
        runTest {
            repository.save(draft("on disk"))
            val autosaver = autosaver()
            assertEquals(draft("on disk"), autosaver.load())

            repository.results += false
            autosaver.submit(draft("newer"))
            runCurrent()
            assertTrue(autosaver.lastWriteFailed.value)
            assertEquals(draft("newer"), autosaver.load())
        }

    @Test
    fun updateChangesTheDraftInMemoryAndWritesIt() =
        runTest {
            val autosaver = autosaver()
            assertNull(autosaver.update { it.copy(hasUnexportedChanges = false) }, "No draft, nothing to change")

            autosaver.submit(draft("1"))
            runCurrent()
            autosaver.update { it.copy(hasUnexportedChanges = false) }
            runCurrent()
            assertFalse(repository.saved.last().hasUnexportedChanges)
            val writes = repository.saved.size
            autosaver.update { it }
            runCurrent()
            assertEquals(writes, repository.saved.size, "An unchanged draft is not written again")
        }

    @Test
    fun discardDropsTheDraftInMemoryOnlyWhenTheDeleteWorked() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(draft("1"))
            repository.failDeletes = true
            assertFalse(autosaver.discard())
            assertEquals(draft("1"), autosaver.draft.value)

            repository.failDeletes = false
            assertTrue(autosaver.discard())
            assertNull(autosaver.draft.value)
            assertNull(autosaver.load())
        }

    @Test
    fun aChangeMadeWhileTheDeleteRunsIsNeverWritten() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(draft("1"))
            autosaver.flush()
            val gate = CompletableDeferred<Unit>()
            repository.discardGate = gate
            val discarded = async { autosaver.discard() }
            runCurrent()

            assertNull(autosaver.update { it.copy(hasUnexportedChanges = false) }, "An export finishing now changes nothing")
            gate.complete(Unit)
            assertTrue(discarded.await())
            runCurrent()
            assertEquals(listOf(draft("1")), repository.saved)
            assertNull(repository.load(), "No write brought the draft back")
        }

    @Test
    fun aWriteQueuedBeforeTheDiscardIsSkippedAndWrittenAgainWhenTheDeleteFails() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(draft("1"))
            assertTrue(autosaver.discard())
            runCurrent()
            assertTrue(repository.saved.isEmpty(), "The queued write ran after the discard began, so it was skipped")

            autosaver.submit(draft("2"))
            repository.failDeletes = true
            assertFalse(autosaver.discard())
            autosaver.flush()
            assertEquals(listOf(draft("2")), repository.saved, "The draft that stays is on disk again")
        }
}
