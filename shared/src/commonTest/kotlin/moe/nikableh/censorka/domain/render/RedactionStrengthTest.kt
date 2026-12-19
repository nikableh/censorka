package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.math.max
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RedactionStrengthTest {
    private val strokes =
        listOf(1f, 4f, 12f, 24f, 64f, 200f).map {
            LayerShape.Stroke.single(listOf(Point(0f, 0f), Point(300f, 40f)), it, EndCaps.Round)
        }

    private val regions =
        listOf(4f to 4f, 20f to 100f, 300f to 40f, 64f to 64f, 1000f to 800f).map { (w, h) ->
            LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(500f, 500f), w, h))))
        }

    private val steps = (0..100).map { it / 100f }

    @Test
    fun strokesMeasureTheirWidthAndRegionsTheirShorterSideWithNoCap() {
        assertEquals(listOf(1f, 4f, 12f, 24f, 64f, 200f), strokes.map(RedactionStrength::referenceSize))
        assertEquals(listOf(4f, 20f, 40f, 64f, 800f), regions.map(RedactionStrength::referenceSize))
    }

    @Test
    fun zeroBarelySoftensAndOneReachesTheWholeReferenceSize() {
        for (shape in strokes + regions) {
            val reference = RedactionStrength.referenceSize(shape)
            assertEquals(max(reference / 50f, 0.5f), RedactionStrength.blurSigma(shape, 0f), 1e-4f, "Blur at 0 for R $reference")
            assertEquals(max(reference, 0.5f), RedactionStrength.blurSigma(shape, 1f), 1e-3f, "Blur at 1 for R $reference")
            assertEquals(max(reference / 16f, 2f), RedactionStrength.pixelateBlock(shape, 0f), 1e-4f, "Block at 0 for R $reference")
            assertEquals(max(reference, 2f), RedactionStrength.pixelateBlock(shape, 1f), 1e-3f, "Block at 1 for R $reference")
        }
    }

    @Test
    fun theSliderIsGeometric() {
        val stroke = strokes[5]
        assertEquals(200f / 50f * 50f.pow(0.5f), RedactionStrength.blurSigma(stroke, 0.5f), 1e-3f)
        assertEquals(200f / 16f * 4f, RedactionStrength.pixelateBlock(stroke, 0.5f), 1e-3f)
    }

    @Test
    fun eachStepUpIsStrongerOnceTheMinimumNoLongerHolds() {
        for (shape in strokes + regions) {
            val reference = RedactionStrength.referenceSize(shape)
            for ((below, above) in steps.zipWithNext()) {
                val sigmas = RedactionStrength.blurSigma(shape, below) to RedactionStrength.blurSigma(shape, above)
                val blocks = RedactionStrength.pixelateBlock(shape, below) to RedactionStrength.pixelateBlock(shape, above)
                assertTrue(sigmas.second >= sigmas.first, "Blur for R $reference from $below")
                assertTrue(blocks.second >= blocks.first, "Block for R $reference from $below")
                if (sigmas.second > RedactionStrength.MIN_BLUR_SIGMA) {
                    assertTrue(sigmas.second > sigmas.first, "Blur for R $reference from $below")
                }
                if (blocks.second > RedactionStrength.MIN_PIXELATE_BLOCK) {
                    assertTrue(blocks.second > blocks.first, "Block for R $reference from $below")
                }
            }
        }
    }

    @Test
    fun positionsOutsideTheSliderAreClamped() {
        val stroke = strokes[3]
        assertEquals(RedactionStrength.blurSigma(stroke, 0f), RedactionStrength.blurSigma(stroke, -1f))
        assertEquals(RedactionStrength.pixelateBlock(stroke, 1f), RedactionStrength.pixelateBlock(stroke, 2f))
        assertEquals(RedactionStrength.pixelateBlock(stroke, Strength.DEFAULT), RedactionStrength.pixelateBlock(stroke, Float.NaN))
    }
}
