package moe.nikableh.censorka.ui.export

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.Resize
import moe.nikableh.censorka.domain.export.pixels
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.SizeSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResizeEditTest {
    private val photo = ImageSize(3024, 4032)
    private val refused = Availability.Unavailable(UnavailableReason.PixelsOutOfRange)

    private fun dialog(choices: ExportChoices = ExportChoices()) = ResizeEdit.of(choices, photo, ExportFormat.Jpeg)

    private fun ResizeEdit.texts() = listOf(percent, sides.width, sides.height)

    @Test
    fun itOpensAtTheImagesOwnSize() {
        val dialog = dialog()
        assertEquals(listOf("100", "3024", "4032"), dialog.texts())
        assertTrue(dialog.keepsRatio)
        assertFalse(dialog.limited)
        assertEquals("500", dialog.kilobytes)
        assertEquals(photo, dialog.size)
        assertEquals(Availability.Available, dialog.confirm)
    }

    @Test
    fun eachFieldFillsTheOthersAndTheLastOneTypedIsKept() {
        val percent = dialog().percentTyped("50")
        assertEquals(listOf("50", "1512", "2016"), percent.texts())
        assertEquals(Resize.Percent(50), percent.resize)
        val width = percent.sideTyped(SizeSide.Width, "1000")
        assertEquals(listOf("33", "1000", "1333"), width.texts())
        assertEquals(Resize.Side(SizeSide.Width, 1000), width.resize)
        val height = width.sideTyped(SizeSide.Height, "2000")
        assertEquals(listOf("50", "1500", "2000"), height.texts())
        assertEquals(Resize.Side(SizeSide.Height, 2000), height.resize)
    }

    @Test
    fun withoutTheRatioBothSidesAreKept() {
        val free = dialog(ExportChoices(resize = Resize.Percent(50))).keepingRatio(false)
        assertEquals(listOf("", "1512", "2016"), free.texts())
        assertEquals(Resize.Percent(50), free.resize, "Nothing is stretched yet")
        val stretched = free.sideTyped(SizeSide.Height, "1000")
        assertEquals(Resize.Exact(ImageSize(1512, 1000)), stretched.resize)
        assertEquals(ImageSize(1512, 1000), stretched.size)

        val back = stretched.keepingRatio(true)
        assertEquals(listOf("25", "750", "1000"), back.texts(), "The height was typed last")
        assertEquals(Resize.Side(SizeSide.Height, 1000), back.resize)
        assertTrue(stretched.percentTyped("10").keepsRatio, "A percentage keeps the ratio")
    }

    @Test
    fun aStretchedSizeOpensAsItWasTyped() {
        val dialog = dialog(ExportChoices(resize = Resize.Exact(ImageSize(800, 800)), maxKilobytes = 250))
        assertEquals(listOf("", "800", "800"), dialog.texts())
        assertFalse(dialog.keepsRatio)
        assertTrue(dialog.limited)
        assertEquals("250", dialog.kilobytes)
    }

    @Test
    fun aNumberOutOfRangeIsRefusedInItsOwnField() {
        for (text in listOf("", "0", "203", "999")) {
            val dialog = dialog().percentTyped(text)
            assertTrue(dialog.percentRefused, text)
            assertTrue(dialog.sidesRefused.isEmpty(), text)
            assertEquals(refused, dialog.confirm, text)
            assertNull(dialog.size, text)
        }
        assertEquals(Availability.Available, dialog().percentTyped("202").confirm)
        val wide = dialog().sideTyped(SizeSide.Width, "6200")
        assertEquals(setOf(SizeSide.Width), wide.sidesRefused)
        assertEquals(refused, wide.confirm)
        val free = dialog().keepingRatio(false).sideTyped(SizeSide.Width, "12096")
        assertEquals(1..4133, free.sideRanges[SizeSide.Height])
        assertEquals(Availability.Available, free.confirm)
        assertEquals(refused, free.sideTyped(SizeSide.Height, "4134").confirm)
    }

    /** Rounding must not put a side one pixel past the range its own hint names. */
    @Test
    fun theLargestSizeOfAnyImageIsTakenAndOpensAgain() {
        val images =
            listOf(photo, ImageSize(4000, 3000), ImageSize(1080, 2400), ImageSize(8160, 6120), ImageSize(7, 3), ImageSize(500, 10_007))
        for (image in images) {
            for (format in ExportFormat.entries) {
                val open = ResizeEdit.of(ExportChoices(), image, format)
                val typed =
                    SizeSide.entries.map { open.sideTyped(it, "${open.sideRanges.getValue(it).last}") } +
                        open.percentTyped("${open.percents.last}")
                for (edit in typed + ResizeEdit.of(ExportChoices(resize = Resize.Percent(9_999)), image, format)) {
                    val case = "$image as $format, ${edit.resize}: ${edit.texts()} in ${edit.sideRanges}"
                    assertEquals(Availability.Available, edit.confirm, case)
                    val again = ResizeEdit.of(ExportChoices(resize = edit.resize), image, format)
                    assertEquals(edit.size, again.size, case)
                    assertEquals(Availability.Available, again.confirm, case)
                    assertTrue(assertNotNull(again.size).pixels <= maxOf(50_050_000, image.pixels), case)
                    assertEquals(Availability.Available, again.keepingRatio(false).confirm, case)
                }
            }
        }
    }

    @Test
    fun theFileLimitCountsOnlyWhileItIsOn() {
        val typed = dialog().limiting(true).kilobytesTyped("")
        assertTrue(typed.kilobytesRefused)
        assertEquals(refused, typed.confirm)
        val off = typed.limiting(false)
        assertEquals(Availability.Available, off.confirm)
        assertNull(off.maxKilobytes)
        assertEquals(300, typed.kilobytesTyped("300").maxKilobytes)
    }

    @Test
    fun originalSizeUndoesEverything() {
        val dialog = dialog(ExportChoices(resize = Resize.Exact(ImageSize(800, 800)), maxKilobytes = 250)).original()
        assertEquals(listOf("100", "3024", "4032"), dialog.texts())
        assertNull(dialog.resize)
        assertNull(dialog.maxKilobytes)
        assertTrue(dialog.keepsRatio)
    }
}
