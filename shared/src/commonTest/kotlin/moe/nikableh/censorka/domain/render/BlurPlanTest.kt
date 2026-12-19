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

        // A window holds its union coverage, opacities and two float planes, and a row of targets waits for the row
        // below it at 8 bytes a covered pixel. The box round both strokes is the whole photo, 450 MB at 9 bytes a pixel.
        val window = plan.flatten().maxOf { it.read.area } * WINDOW_BYTES
        val rows = plan.map { row -> row.sumOf { window -> boxes.sumOf { it.intersect(window.target).area } } }
        val held = rows.zipWithNext(Long::plus).maxOrNull() ?: rows.single()
        val peak = window + held * HELD_BYTES
        assertTrue(peak < 24L * MEGABYTE, "A window takes ${window / MEGABYTE} MB and held rows ${held * HELD_BYTES / MEGABYTE} MB")
    }

    @Test
    fun aWindowAsLargeAsTheBoxMakesTheBoxOneWindow() {
        val box = PixelRect(0, 0, 3000, 2000)

        assertEquals(listOf(listOf(BlurWindow(box, box))), blurPlan(listOf(box), reach = 1200))
    }

    private companion object {
        const val WINDOW_BYTES = 10L
        const val HELD_BYTES = 8L
        const val MEGABYTE = 1024L * 1024
    }
}
