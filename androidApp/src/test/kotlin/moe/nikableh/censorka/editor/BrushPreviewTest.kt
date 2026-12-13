package moe.nikableh.censorka.editor

import moe.nikableh.censorka.domain.document.Brush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPreviewTest {
    @Test
    fun everyStepOfTheSizeSliderGrowsThePreview() {
        val widths = (0..20).map { brushPreviewWidth(Brush.widthScale.valueAt(it / 20f)) }
        assertTrue(widths.zipWithNext().all { (narrow, wide) -> wide > narrow })
        assertEquals(64f, widths.last(), 0.01f)
    }

    @Test
    fun aBrushThatFitsIsShownAtItsOwnWidth() {
        assertEquals(24f, brushPreviewWidth(24f), 0f)
    }
}
