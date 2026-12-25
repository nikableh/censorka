package moe.nikableh.censorka.data.draft

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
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
        Draft(SourceInfo("image/$name"), History.start(Document(ImageSize(10, 10))), hasUnexportedChanges = true)

    @Test
    fun theLatestDraftWinsAndWritesNeverOverlap() =
        runTest {
            val autosaver = autosaver()
            val gate = CompletableDeferred<Unit>()
            repository.gates += gate
            autosaver.submit(DRAFT_ID, draft("1"))
            runCurrent()
            assertEquals(1, repository.activeWrites)
            autosaver.submit(DRAFT_ID, draft("2"))
            autosaver.submit(DRAFT_ID, draft("3"))
            autosaver.submit(DRAFT_ID, draft("4"))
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
            autosaver.submit(DRAFT_ID, draft("1"))
            runCurrent()
            autosaver.submit(DRAFT_ID, draft("2"))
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
    fun aDraftLeftAfterAnotherOpenedFollowsTheSameRule() =
        runTest {
            val autosaver = autosaver()
            val untouched = DraftId("untouched")
            val photo = DraftId("photo")
            autosaver.submit(untouched, draft("png"))
            autosaver.submit(photo, draft("png").run { copy(source = source.copy(takenHere = true)) })
            autosaver.submit(DRAFT_ID, draft("png"))
            runCurrent()

            assertTrue(autosaver.leave(untouched))
            assertTrue(autosaver.leave(photo))

            assertEquals(setOf(DRAFT_ID, photo), repository.listed.map { it.id }.toSet())
            assertEquals(draft("png"), autosaver.current(DRAFT_ID))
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

            autosaver.submit(DRAFT_ID, draft("1"))
            autosaver.flush()
            assertTrue(autosaver.lastWriteFailed.value)

            autosaver.submit(DRAFT_ID, draft("2"))
            autosaver.flush()
            assertTrue(autosaver.lastWriteFailed.value)

            autosaver.submit(DRAFT_ID, draft("3"))
            autosaver.flush()
            assertFalse(autosaver.lastWriteFailed.value)
            assertEquals(listOf(draft("3")), repository.saved)
        }

    @Test
    fun anEqualDraftSubmittedAgainIsWrittenAgain() =
        runTest {
            val autosaver = autosaver()
            repository.results += false
            autosaver.submit(DRAFT_ID, draft("1"))
            autosaver.flush()
            autosaver.submit(DRAFT_ID, draft("1"))
            autosaver.flush()
            assertEquals(listOf(draft("1")), repository.saved)
            assertFalse(autosaver.lastWriteFailed.value)
        }

    @Test
    fun loadPrefersTheDraftInMemoryOverAnOlderFileAfterAFailedWrite() =
        runTest {
            repository.save(draft("on disk"))
            val autosaver = autosaver()
            assertEquals(draft("on disk"), autosaver.load(DRAFT_ID))

            repository.results += false
            autosaver.submit(DRAFT_ID, draft("newer"))
            runCurrent()
            assertTrue(autosaver.lastWriteFailed.value)
            assertEquals(draft("newer"), autosaver.load(DRAFT_ID))
        }

    @Test
    fun updateChangesTheDraftInMemoryAndWritesIt() =
        runTest {
            val autosaver = autosaver()
            assertNull(autosaver.update(DRAFT_ID) { it.copy(hasUnexportedChanges = false) }, "No draft, nothing to change")

            autosaver.submit(DRAFT_ID, draft("1"))
            runCurrent()
            autosaver.update(DRAFT_ID) { it.copy(hasUnexportedChanges = false) }
            runCurrent()
            assertFalse(repository.saved.last().hasUnexportedChanges)
            val writes = repository.saved.size
            autosaver.update(DRAFT_ID) { it }
            runCurrent()
            assertEquals(writes, repository.saved.size, "An unchanged draft is not written again")
        }

    @Test
    fun discardDropsTheDraftInMemoryOnlyWhenTheDeleteWorked() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(DRAFT_ID, draft("1"))
            repository.failDeletes = true
            assertFalse(autosaver.discard(DRAFT_ID))
            assertEquals(draft("1"), autosaver.current(DRAFT_ID))

            repository.failDeletes = false
            assertTrue(autosaver.discard(DRAFT_ID))
            assertNull(autosaver.current(DRAFT_ID))
            assertNull(autosaver.load(DRAFT_ID))
        }

    @Test
    fun aChangeMadeWhileTheDeleteRunsIsNeverWritten() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(DRAFT_ID, draft("1"))
            autosaver.flush()
            val gate = CompletableDeferred<Unit>()
            repository.discardGate = gate
            val discarded = async { autosaver.discard(DRAFT_ID) }
            runCurrent()

            assertNull(autosaver.update(DRAFT_ID) { it.copy(hasUnexportedChanges = false) }, "An export finishing now changes nothing")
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
            autosaver.submit(DRAFT_ID, draft("1"))
            assertTrue(autosaver.discard(DRAFT_ID))
            runCurrent()
            assertTrue(repository.saved.isEmpty(), "The queued write ran after the discard began, so it was skipped")

            autosaver.submit(DRAFT_ID, draft("2"))
            repository.failDeletes = true
            assertFalse(autosaver.discard(DRAFT_ID))
            autosaver.flush()
            assertEquals(listOf(draft("2")), repository.saved, "The draft that stays is on disk again")
        }

    private val next = DraftId("next")

    @Test
    fun openingAnotherDraftWritesTheLastStepOfTheOneItReplaces() =
        runTest {
            val autosaver = autosaver()
            repository.save(next, draft("next"))
            repository.gates += CompletableDeferred<Unit>().also { gate -> backgroundScope.launch { gate.complete(Unit) } }
            autosaver.submit(DRAFT_ID, draft("1"))
            autosaver.update(DRAFT_ID) { it.copy(hasUnexportedChanges = false) }

            assertEquals(draft("next"), autosaver.load(next))
            assertEquals(draft("1").copy(hasUnexportedChanges = false), repository.load(DRAFT_ID))
            assertNull(autosaver.current(DRAFT_ID))
        }

    @Test
    fun aDraftWhoseLastWriteFailedIsTriedOnceMoreBeforeItLeavesMemory() =
        runTest {
            val autosaver = autosaver()
            repository.save(DRAFT_ID, draft("older"))
            autosaver.load(DRAFT_ID)
            repository.results += false
            autosaver.submit(DRAFT_ID, draft("latest"))
            autosaver.submit(next, draft("next"))
            autosaver.flush()
            assertEquals(draft("latest"), repository.load(DRAFT_ID))
            assertEquals(draft("next"), repository.load(next))
            assertFalse(autosaver.lastWriteFailed.value, "The failure was the other draft's")
        }

    @Test
    fun aDraftThatDoesNotReadLeavesTheOpenOneAsItWas() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(DRAFT_ID, draft("1"))
            assertNull(autosaver.load(next))
            assertEquals(draft("1"), autosaver.current(DRAFT_ID))
        }

    @Test
    fun aLateCallForADraftThatWasLeftNeverReachesTheOpenOne() =
        runTest {
            val autosaver = autosaver()
            autosaver.submit(DRAFT_ID, draft("1"))
            autosaver.submit(next, draft("next"))
            autosaver.flush()

            assertNull(autosaver.update(DRAFT_ID) { it.copy(hasUnexportedChanges = false) })
            autosaver.updateLeft(DRAFT_ID) { it.copy(hasUnexportedChanges = false) }
            assertFalse(repository.load(DRAFT_ID)!!.hasUnexportedChanges)
            assertEquals(draft("next"), autosaver.current(next))

            assertTrue(autosaver.discard(DRAFT_ID))
            assertNull(repository.load(DRAFT_ID))
            autosaver.updateLeft(DRAFT_ID) { it }
            assertNull(repository.load(DRAFT_ID), "A draft that is gone stays gone")
            assertEquals(draft("next"), repository.load(next))
            assertEquals(draft("next"), autosaver.current(next))
        }
}
