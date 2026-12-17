package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrushSizePreviewTest {
    private val free = Rect(0f, 100f, 400f, 500f)

    @Test
    fun aZoomedImageHasThePreviewInTheMiddleOfTheFreeSpace() {
        assertEquals(Offset(200f, 300f), brushPreviewCentre(free, Rect(-500f, -500f, 900f, 1500f), markSize = 40f, margin = 16f))
    }

    @Test
    fun aShortImageKeepsThePreviewOnItself() {
        // Centred in the window, so only its upper 100 px stay above the sheet
        assertEquals(Offset(200f, 450f), brushPreviewCentre(free, Rect(0f, 400f, 400f, 600f), markSize = 40f, margin = 16f))
    }

    @Test
    fun aMarkThatDoesNotFitIsLeftOut() {
        val shortImage = Rect(0f, 400f, 400f, 600f)
        assertEquals(Offset(200f, 450f), brushPreviewCentre(free, shortImage, markSize = 83f, margin = 16f))
        assertNull(brushPreviewCentre(free, shortImage, markSize = 84f, margin = 16f))
        assertNull(brushPreviewCentre(free, Rect(-500f, -500f, 900f, 1500f), markSize = 400f, margin = 16f))
    }

    @Test
    fun anImageBehindTheSheetHasNoPreview() {
        assertNull(brushPreviewCentre(free, Rect(0f, 600f, 400f, 800f), markSize = 1f, margin = 16f))
    }
}
