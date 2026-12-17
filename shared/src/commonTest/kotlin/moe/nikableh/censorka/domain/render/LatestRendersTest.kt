package moe.nikableh.censorka.domain.render

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A slider sends a value every 10 ms for 200 ms, and each render takes 30 ms. */
class LatestRendersTest {
    private val values: Flow<Int> =
        flow {
            repeat(COUNT) {
                emit(it)
                delay(STEP_MS)
            }
        }

    @Test
    fun renderedValuesLandWhileTheSliderStillMoves() =
        runTest {
            val shown = shown { true }
            assertTrue(shown.count { (time, _) -> time < COUNT * STEP_MS } >= 4, "$shown")
            assertEquals(COUNT - 1, shown.last().second)
        }

    @Test
    fun valuesThatWaitedAreSkippedSoRendersNeverQueueUp() =
        runTest {
            val shown = shown { true }
            assertTrue(shown.size < COUNT / 2, "$shown")
            assertEquals(shown.map { it.second }.sorted(), shown.map { it.second })
        }

    @Test
    fun aValueThatDoesNotFinishCancelsTheRunningRender() =
        runTest {
            assertEquals(listOf(COUNT - 1), shown { false }.map { it.second })
        }

    @Test
    fun onlyTheValuesThatFinishLetTheRenderBeforeThemLand() =
        runTest {
            // From value 10 on the sheet is closed, so nothing lands until the last value
            val shown = shown { it < 10 }
            assertTrue(shown.dropLast(1).all { (_, value) -> value < 10 }, "$shown")
            assertEquals(COUNT - 1, shown.last().second)
        }

    private suspend fun TestScope.shown(finishes: (Int) -> Boolean): List<Pair<Long, Int>> {
        val shown = mutableListOf<Pair<Long, Int>>()
        values
            .latestRenders(finishes) {
                delay(RENDER_MS)
                it
            }.collect { shown += currentTime to it }
        return shown
    }

    private companion object {
        const val COUNT = 20
        const val STEP_MS = 10L
        const val RENDER_MS = 30L
    }
}
