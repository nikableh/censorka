package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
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
    fun aMarkLargerThanTheImageMovesUpToStayWholeAboveTheSheet() {
        val shortImage = Rect(0f, 400f, 400f, 600f)
        assertEquals(Offset(200f, 450f), brushPreviewCentre(free, shortImage, markSize = 84f, margin = 16f))
        // 151 px and the margin reach 83.5 px each way, so the centre stops that far above the sheet
        assertEquals(Offset(200f, 416.5f), brushPreviewCentre(free, shortImage, markSize = 151f, margin = 16f))
    }

    @Test
    fun aMarkLargerThanTheFreeSpaceSitsInItsMiddle() {
        assertEquals(Offset(200f, 300f), brushPreviewCentre(free, Rect(0f, 400f, 400f, 600f), markSize = 500f, margin = 16f))
        assertEquals(Offset(200f, 300f), brushPreviewCentre(free, Rect(-500f, -500f, 900f, 1500f), markSize = 400f, margin = 16f))
    }

    @Test
    fun anImageBehindTheSheetHasThePreviewInTheFreeSpace() {
        assertEquals(Offset(200f, 300f), brushPreviewCentre(free, Rect(0f, 600f, 400f, 800f), markSize = 1f, margin = 16f))
    }

    @Test
    fun aSheetOverTheWholeImageAreaRaisesTheMarkOverTheTopBar() {
        // The status bar ends at 50, the top bar and zoom chip at 150, and the sheet starts at 130
        val strip = Rect(0f, 50f, 400f, 130f)
        val image = Rect(0f, 150f, 400f, 700f)
        // The mark and margin take 66 px, so the space starts at 64 and the mark ends 8 px above the sheet
        assertEquals(Offset(200f, 97f), brushPreviewCentre(strip, image, markSize = 50f, margin = 16f, chrome = 150f))
        assertEquals(Offset(200f, 90f), brushPreviewCentre(strip, image, markSize = 200f, margin = 16f, chrome = 150f))
        // With room below the chrome it stays on the image there
        assertEquals(Offset(200f, 325f), brushPreviewCentre(strip.copy(bottom = 500f), image, markSize = 50f, margin = 16f, chrome = 150f))
    }

    @Test
    fun aMarkOnTheImageShowsWhatLiesUnderIt() {
        val box = Rect(100f, 100f, 200f, 200f)
        assertEquals(box, brushSwatch(box, Rect(0f, 0f, 400f, 300f)))
    }

    @Test
    fun aMarkOffTheImageShowsTheNearestPartOfIt() {
        val image = Rect(0f, 0f, 400f, 300f)
        assertEquals(Rect(100f, 0f, 200f, 100f), brushSwatch(Rect(100f, -500f, 200f, -400f), image))
        assertEquals(Rect(300f, 200f, 400f, 300f), brushSwatch(Rect(350f, 250f, 450f, 350f), image))
    }

    @Test
    fun aMarkLargerThanTheImageSitsOnItsMiddleAlongThatSide() {
        assertEquals(Rect(-50f, 0f, 450f, 500f), brushSwatch(Rect(1000f, -800f, 1500f, -300f), Rect(0f, 0f, 400f, 1000f)))
    }

    @Test
    fun aMarkAsWideAsTheImageDoesNotTripOnRounding() {
        // These widths pass a width check but put left + reach one float step past right - reach
        val image = Rect(249.16f, 0f, 796.71f, 1000f)
        val swatch = brushSwatch(Rect(2000f, 100f, 2547.55f, 647.55f), image)
        assertEquals(image.center.x, swatch.center.x, 0.01f)
    }
}
