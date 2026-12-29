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

    @Test
    fun theFadeFollowsTheDistanceToTheStrongLayer() {
        // Two sigmas wide, so 6 is measured pixel by pixel and the others between cells of 2 to 16 pixels, about a tenth of the fade
        for (sigma in listOf(6f, 9f, 20f, 70f, 130f)) {
            val strong = Coverage.Member(mask(PixelRect(1203, 607, 37, 41)), sigma)
            val share = Coverage(listOf(strong, Coverage.Member(mask(whole), 2f))).blurTile(whole).shares.first()
            for (y in 0 until source.height step 7) {
                for (x in 0 until source.width step 7) {
                    val across = maxOf(1203 - x, x - 1239, 0)
                    val down = maxOf(607 - y, y - 647, 0)
                    val away = minOf(1f, hypot(across.toFloat(), down.toFloat()) / (2 * sigma))
                    val expected = 1f - away * away * (3f - 2f * away)
                    assertEquals(expected, share.amount(x, y), if (sigma == 6f) 0.003f else 0.15f, "$sigma at $x, $y")
                }
            }
        }
    }

    @Test
    fun aFadeIsTheSameWhereverTheImageIsCut() {
        val all = coverage.blurTile(whole).shares.first()
        for ((left, top) in listOf(13 to 7, 91 to 301, 100 to 299)) {
            val moved =
                Coverage(
                    listOf(disc to 125f, stroke to 29f).map { (mask, sigma) ->
                        Coverage.Member(Mask(mask.left - left, mask.top - top, mask.width, mask.height, mask.coverage), sigma)
                    },
                )
            val cut = moved.blurTile(PixelRect(0, 0, source.width - left, source.height - top)).shares.first()
            for (y in 530 until 670) for (x in 500 until 1900) assertEquals(all.amount(x, y), cut.amount(x - left, y - top), "$x, $y")
        }
    }

    @Test
    fun aFadeStartsFromWhatAnEraseLeft() {
        val left = mask(PixelRect(900, 300, 600, 600)) { x, y -> x < 1100 && disc.covers(x, y) }
        val strong = Coverage.Member(disc, 40f, left = left)
        val share = Coverage(listOf(strong, Coverage.Member(stroke, 5f))).blurTile(whole).shares.first()
        assertEquals(1f, share.amount(1099, 600))
        assertTrue(share.amount(1140, 600) in 0.3f..0.7f, "Half way it shows ${share.amount(1140, 600)}")
        // Two sigmas from what is left, and under the part that was erased
        assertEquals(0f, share.amount(1185, 600))
        // Erased, and no weaker layer there
        assertEquals(0f, share.amount(1200, 400))
    }

    @Test
    fun aStrongLayerThatWasErasedWhollyFadesNowhere() {
        val gone = Coverage.Member(disc, 125f, left = mask(disc.box) { _, _ -> false })
        val shares = Coverage(listOf(gone, Coverage.Member(stroke, 29f))).blurTile(whole).shares
        for (x in 100 until 2400) assertEquals(1f, shares.sumOf { it.amount(x, 600).toDouble() }.toFloat())
        assertEquals(1f, shares.single { it.effect == 29f }.amount(1200, 600))
    }

    @Test
    fun aFadeCrossesNoGapInTheLayers() {
        val near = mask(PixelRect(1510, 530, 200, 140))
        val pixels = blurred(Coverage(listOf(Coverage.Member(disc, 125f), Coverage.Member(near, 20f))))
        for (y in 530 until 670) for (x in 1500 until 1510) assertEquals(source[x, y], pixels[x, y], "$x, $y")
    }

    @Test
    fun aSoftEdgeIsNeverCoveredMoreThanItsLayers() {
        val soft = Mask(100, 530, 2300, 140, ByteArray(2300 * 140) { (it % 2300 % 256).toByte() })
        val shares = Coverage(listOf(Coverage.Member(disc, 125f), Coverage.Member(soft, 29f))).blurTile(whole).shares
        for (y in 530 until 670 step 5) {
            for (x in 100 until 2400) {
                val covered = if (disc.covers(x, y)) 255 else soft.at(x, y)
                assertEquals(covered / 255f, shares.sumOf { it.amount(x, y).toDouble() }.toFloat(), 0.001f, "$x, $y")
            }
        }
    }

    @Test
    fun aFadeAtTheEdgeOfTheImageStaysInIt() {
        val corner = Coverage.Member(mask(PixelRect(0, 0, 90, 80)), 60f)
        val along = Coverage.Member(mask(PixelRect(0, 0, 2600, 50)), 4f)
        val down = Coverage.Member(mask(PixelRect(0, 0, 40, 1300)), 9f)
        for (budget in listOf(Long.MAX_VALUE, 0L)) {
            val pixels = source.copy().also { blur(it, Coverage(listOf(corner, along, down)), budget = budget) }
            for (x in 91 until 300) assertTrue(pixels.difference(x, 20, pixels, x - 1) <= 12, "A line at $x, 20")
            assertEquals(source[300, 300], pixels[300, 300])
        }
    }

    @Test
    fun aFadeTakesTheOpacityOfTheLayerItShowsIn() {
        val faint = Coverage.Member(stroke, 29f, opacity = 0.4f)
        val shares = Coverage(listOf(Coverage.Member(disc, 125f), faint)).blurTile(whole).shares
        for (x in 100 until 890) assertEquals(0.4f, shares.sumOf { it.amount(x, 600).toDouble() }.toFloat(), 0.003f, "$x")
    }

    @Test
    fun blocksOfTwoSizesDoNotFade() {
        val (large, small) = coverage.tile(whole).shares
        for (x in 100 until 2400) {
            val inside = disc.covers(x, 600)
            assertEquals(if (inside) 1f else 0f, large.amount(x, 600), "$x")
            assertEquals(if (inside) 0f else 1f, small.amount(x, 600), "$x")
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
