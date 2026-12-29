package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import kotlin.math.abs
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
        val sigma = RedactionStrength.blurSigma(across, 1f)
        val plan = blurPlan(boxes, blurReach(sigma))

        // The box round both strokes is the whole photo, 670 MB in one window
        val peak = blurBytes(plan, listOf(BlurStrength(sigma, boxes)))
        assertTrue(peak < 32L * MEGABYTE, "It holds ${peak / MEGABYTE} MB")
    }

    @Test
    fun whatABlurHoldsCountsThePixelsOneStrengthFadesInto() {
        val wide = List(3) { PixelRect(100 + it * 900, 0, 200, 1300) }
        val thin = List(6) { PixelRect(0, 100 + it * 200, 2600, 100) }
        val coverage = Coverage(wide.map { Coverage.Member(covering(it), 60f) } + thin.map { Coverage.Member(covering(it), 10f) })
        val plan = blurPlan(wide + thin, blurReach(60f))
        val rows =
            plan.map { row ->
                row.sumOf { (target) ->
                    coverage.blurTile(target).shares.sumOf { share ->
                        (0 until target.area).count {
                            share.amount(
                                target.left + (it % target.width).toInt(),
                                target.top + (it / target.width).toInt(),
                            ) >
                                0f
                        }
                    }
                }
            }
        // Twelve bytes for each pixel that waits to be written, see [blurBytes]
        val held = rows.zipWithNext(Int::plus).max() * 12L
        val estimate = blurBytes(plan, listOf(BlurStrength(60f, wide), BlurStrength(10f, thin)))
        assertTrue(estimate >= held + plan.flatten().maxOf { it.read.area } * 14, "It holds more than $estimate bytes")
    }

    @Test
    fun aWindowAsLargeAsTheBoxMakesTheBoxOneWindow() {
        val box = PixelRect(0, 0, 3000, 2000)

        assertEquals(listOf(listOf(BlurWindow(box, box))), blurPlan(listOf(box), reach = 1200))
    }

    @Test
    fun crossingStrokesShowNoLineBetweenWindows() {
        val along = PixelRect(20, 500, 2500, 160)
        val across = PixelRect(700, 0, 160, 1300)
        val coverage = Coverage(listOf(along, across).map { Coverage.Member(covering(it), 40f) })
        assertTrue(blurPlan(listOf(along, across), blurReach(40f)).flatten().size > 1)
        val pixels = widePatches().also { blur(it, coverage) }

        // The first window ends at 532 and does not reach the other stroke, which the second does
        val steps = (21 until across.left).associateWith { x -> (along.top until along.bottom).maxOf { pixels.step(x, it) } }
        assertTrue(steps.values.max() <= 3, "Steps of ${steps.filterValues { it > 3 }}")
    }

    private fun covering(box: PixelRect) = Mask(box.left, box.top, box.width, box.height, ByteArray(box.width * box.height) { -1 })

    /** The most a channel changes from the pixel before ([x], [y]) in its row. */
    private fun Pixels.step(
        x: Int,
        y: Int,
    ): Int = (0..16 step 8).maxOf { abs((this[x, y] shr it and 0xFF) - (this[x - 1, y] shr it and 0xFF)) }

    private companion object {
        const val MEGABYTE = 1024L * 1024
    }
}
