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
}
