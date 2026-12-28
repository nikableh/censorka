package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a blur of a group holds at once, which has to follow the members' own boxes on a 50 MP photo. */
class BlurPlanTest {
    private val size = ImageSize(8660, 5773)

    @Test
    fun twoStrokesAcrossA50MpPhotoBlurInWindowsOfTheirOwnSize() {
        val across = LayerShape.Stroke.single(listOf(Point(0f, 2886f), Point(8660f, 2886f)), 100f, EndCaps.Flat)
        val down = LayerShape.Stroke.single(listOf(Point(4330f, 0f), Point(4330f, 5773f)), 100f, EndCaps.Flat)
        val boxes =
            listOf(across, down).map {
                it
                    .bounds()!!
                    .inflate(1f)
                    .covering()
                    .intersect(PixelRect.of(size))
            }
        val plan = blurPlan(boxes, blurReach(RedactionStrength.blurSigma(across, 1f)))

        // The box round both strokes is the whole photo, 670 MB in one window
        val peak = blurBytes(plan, boxes)
        assertTrue(peak < 32L * MEGABYTE, "It holds ${peak / MEGABYTE} MB")
    }

    @Test
    fun aWindowAsLargeAsTheBoxMakesTheBoxOneWindow() {
        val box = PixelRect(0, 0, 3000, 2000)

        assertEquals(listOf(listOf(BlurWindow(box, box))), blurPlan(listOf(box), reach = 1200))
    }

    private companion object {
        const val MEGABYTE = 1024L * 1024
    }
}
