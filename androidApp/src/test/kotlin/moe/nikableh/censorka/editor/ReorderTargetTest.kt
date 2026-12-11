package moe.nikableh.censorka.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTargetTest {
    @Test
    fun aRowPassesANeighbourAtHalfItsHeight() {
        val heights = listOf(56f, 56f, 56f)
        assertEquals(0, reorderTarget(0, 29f, heights, 4f))
        assertEquals(1, reorderTarget(0, 30f, heights, 4f))
        assertEquals(2, reorderTarget(0, 500f, heights, 4f))
        assertEquals(1, reorderTarget(2, -60f, heights, 4f))
    }

    @Test
    fun wrappedRowsCountWithTheirMeasuredHeight() {
        // The row below is 80 tall, so passing it takes 42 and the next fixed row another 30
        val heights = listOf(56f, 80f, 56f)
        assertEquals(0, reorderTarget(0, 41f, heights, 4f))
        assertEquals(1, reorderTarget(0, 42f, heights, 4f))
        assertEquals(1, reorderTarget(0, 113f, heights, 4f))
        assertEquals(2, reorderTarget(0, 114f, heights, 4f))
    }
}
