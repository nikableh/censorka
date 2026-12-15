package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class BrushSizePreviewTest {
    private val free = Rect(0f, 100f, 400f, 500f)

    @Test
    fun aZoomedImageHasThePreviewInTheMiddleOfTheFreeSpace() {
        assertEquals(Offset(200f, 300f), brushPreviewCentre(free, Rect(-500f, -500f, 900f, 1500f)))
    }

    @Test
    fun aShortImageKeepsThePreviewOnItself() {
        // Centred in the window, so only its upper 100 px stay above the sheet
        assertEquals(Offset(200f, 450f), brushPreviewCentre(free, Rect(0f, 400f, 400f, 600f)))
    }

    @Test
    fun anImageBehindTheSheetLeavesThePreviewInTheFreeSpace() {
        assertEquals(Offset(200f, 300f), brushPreviewCentre(free, Rect(0f, 600f, 400f, 800f)))
    }
}
