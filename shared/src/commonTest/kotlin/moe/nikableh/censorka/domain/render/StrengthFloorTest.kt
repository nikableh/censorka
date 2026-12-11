package moe.nikableh.censorka.domain.render

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.TipShape
import moe.nikableh.censorka.domain.geometry.Point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrengthFloorTest {
    private val strokes =
        listOf(1f, 4f, 12f, 24f, 64f, 200f).map {
            LayerShape.Stroke(listOf(Point(0f, 0f), Point(300f, 40f)), it, TipShape.Round, EndCaps.Round)
        }

    private val regions =
        listOf(4f to 4f, 20f to 100f, 300f to 40f, 64f to 64f, 1000f to 800f).map { (w, h) ->
            LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(500f, 500f), w, h))))
        }

    private val positions = (0..20).map { it / 20f } + listOf(-1f, 2f, Float.NaN)

    @Test
    fun noSliderPositionGoesBelowTheFloor() {
        for (shape in strokes + regions) {
            val reference = StrengthFloor.referenceSize(shape)
            for (position in positions) {
                val block = StrengthFloor.pixelateBlock(shape, position)
                val sigma = StrengthFloor.blurSigma(shape, position)
                assertTrue(block >= reference && block >= 8f, "Block $block for R $reference at $position")
                assertTrue(sigma >= reference / 2f && sigma >= 6f, "Sigma $sigma for R $reference at $position")
            }
        }
    }

    @Test
    fun theSliderRunsFromTheFloorToFourTimesIt() {
        val stroke = strokes[3]
        assertEquals(24f, StrengthFloor.pixelateBlock(stroke, 0f))
        assertEquals(96f, StrengthFloor.pixelateBlock(stroke, 1f))
        assertEquals(48f, StrengthFloor.pixelateBlock(stroke, Strength.DEFAULT), 1e-4f)
        assertEquals(12f, StrengthFloor.blurSigma(stroke, 0f))
        assertEquals(48f, StrengthFloor.blurSigma(stroke, 1f))
    }

    @Test
    fun regionsMeasureTheirShorterSideCappedAt64AndStrokesTheirWidth() {
        assertEquals(listOf(4f, 20f, 40f, 64f, 64f), regions.map(StrengthFloor::referenceSize))
        assertEquals(200f, StrengthFloor.referenceSize(strokes.last()))
        assertEquals(8f, StrengthFloor.pixelateFloor(regions.first()))
        assertEquals(6f, StrengthFloor.blurFloor(regions.first()))
    }
}
