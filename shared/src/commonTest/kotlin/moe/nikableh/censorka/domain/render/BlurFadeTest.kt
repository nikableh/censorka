package moe.nikableh.censorka.domain.render

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A strong blur beside a weaker one it touches, which has to fade into it and not end in a line. */
class BlurFadeTest {
    private val source = widePatches()
    private val whole = PixelRect(0, 0, source.width, source.height)

    /** A disc over the middle of a stroke, as a region drawn over a brush stroke. */
    private val disc = mask(PixelRect(900, 300, 600, 600)) { x, y -> hypot(x - 1199.5f, y - 599.5f) <= 300f }
    private val stroke = mask(PixelRect(100, 530, 2300, 140))
    private val coverage = Coverage(listOf(Coverage.Member(disc, 125f), Coverage.Member(stroke, 29f)))

    @Test
    fun aStrongBlurEndsInNoLineOverAWeakerOne() {
        val pixels = blurred(coverage)
        // The disc's edge crosses the middle of the stroke at 900 and 1500
        for (edge in listOf(900, 1500)) {
            for (y in 560 until 640) {
                val steps = (edge - 12..edge + 12).map { x -> pixels.difference(x, y, pixels, x - 1) }
                assertTrue(steps.max() <= 3, "A step of ${steps.max()} levels at row $y by $edge")
            }
        }
    }

    @Test
    fun aWeakBlurKeepsItsOwnStrengthPastTheFade() {
        val (strong, weak) = coverage.blurTile(whole).shares
        for (y in 530 until 670) {
            assertEquals(1f, strong.amount(1000, y))
            // Two sigmas of 125 px from the disc, which is at 900 or further right in every row
            for (x in 100 until 900 - 250) {
                assertEquals(0f, strong.amount(x, y), "$x, $y")
                assertEquals(1f, weak.amount(x, y), "$x, $y")
            }
            val fade = (650 until 900).map { strong.amount(it, y) }
            assertEquals(fade.sorted(), fade, "The fade falls all the way in row $y")
        }
    }

    @Test
    fun aFadeChangesNothingOutsideTheLayers() {
        val pixels = blurred(coverage)
        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                if (!disc.covers(x, y) && !stroke.covers(x, y)) assertEquals(source[x, y], pixels[x, y], "$x, $y")
            }
        }
    }

    @Test
    fun theStrengthsOfAPixelAddUpToWhatIsCovered() {
        val third = mask(PixelRect(700, 200, 300, 800))
        val erased = mask(PixelRect(100, 530, 2300, 140)) { x, _ -> x !in 1600..1650 }
        val members = listOf(Coverage.Member(disc, 125f), Coverage.Member(third, 60f), Coverage.Member(stroke, 29f, left = erased))
        val shares = Coverage(members).blurTile(whole).shares
        for (y in 0 until source.height step 3) {
            for (x in 0 until source.width) {
                val covered = disc.covers(x, y) || third.covers(x, y) || erased.covers(x, y)
                val sum = shares.sumOf { it.amount(x, y).toDouble() }
                assertEquals(if (covered) 1.0 else 0.0, sum, 0.001, "$x, $y")
            }
        }
    }

    @Test
    fun aTileFadesAsTheWholeImageDoes() {
        val all = coverage.blurTile(whole).shares.first()
        for (tile in listOf(PixelRect(700, 540, 90, 40), PixelRect(1501, 600, 300, 70), PixelRect(640, 530, 700, 16))) {
            val share = coverage.blurTile(tile).shares.first()
            for (y in tile.top until tile.bottom) {
                for (x in tile.left until tile.right) assertEquals(all.amount(x, y), share.amount(x, y), "$x, $y in $tile")
            }
        }
    }

    private fun blurred(coverage: Coverage) = source.copy().also { blur(it, coverage) }

    private fun Mask.covers(
        x: Int,
        y: Int,
    ) = box.contains(x, y) && at(x, y) > 0

    private fun Pixels.difference(
        x: Int,
        y: Int,
        other: Pixels,
        otherX: Int,
    ): Int = (0..16 step 8).maxOf { abs((this[x, y] shr it and 0xFF) - (other[otherX, y] shr it and 0xFF)) }

    private fun mask(
        box: PixelRect,
        covers: (x: Int, y: Int) -> Boolean = { _, _ -> true },
    ) = Mask(
        box.left,
        box.top,
        box.width,
        box.height,
        ByteArray(box.width * box.height) { if (covers(box.left + it % box.width, box.top + it / box.width)) -1 else 0 },
    )
}
